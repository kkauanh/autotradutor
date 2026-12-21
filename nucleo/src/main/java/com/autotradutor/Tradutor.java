package com.autotradutor;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static com.autotradutor.Motor.LOGGER;

/**
 * Tradutor offline: opus-mt-tc-big-en-pt em ONNX (encoder + decoder sem cache), com beam search de 4.
 * Mesmo algoritmo de ferramentas/experimento_glossario.py (nbest), que foi usado para medir o glossário.
 * Abre ~0,7 GB de RAM: feche (close) quando terminar.
 */
final class Tradutor implements Modelo {
	static final int BEAMS = 4;
	static final List<String> ARQUIVOS = List.of("tokenizer.json", "encoder.onnx", "decoder.onnx");

	private final OrtEnvironment env;
	private final OrtSession enc, dec;
	final Tokenizador tok;

	private Tradutor(Path pasta, int threads) throws IOException, OrtException {
		tok = new Tokenizador(pasta.resolve("tokenizer.json"));
		env = OrtEnvironment.getEnvironment();
		OrtSession.SessionOptions o = new OrtSession.SessionOptions();
		o.setIntraOpNumThreads(threads);
		o.setInterOpNumThreads(1);
		o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
		enc = env.createSession(pasta.resolve("encoder.onnx").toString(), o);
		dec = env.createSession(pasta.resolve("decoder.onnx").toString(), o);
	}

	/** Baixa o que faltar (uma vez só) e abre o modelo. */
	static Tradutor abrir(Path pasta, String url, int threads) throws IOException, InterruptedException, OrtException {
		baixarSeFaltar(pasta, url);
		return new Tradutor(pasta, threads);
	}

	static boolean modeloCompleto(Path pasta) {
		return ARQUIVOS.stream().allMatch(a -> Files.isRegularFile(pasta.resolve(a)));
	}

	private static void baixarSeFaltar(Path pasta, String url) throws IOException, InterruptedException {
		if (modeloCompleto(pasta)) return;
		Files.createDirectories(pasta);
		HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20))
				.followRedirects(HttpClient.Redirect.NORMAL).build();
		for (String a : ARQUIVOS) {
			Path destino = pasta.resolve(a);
			if (Files.isRegularFile(destino)) continue;
			LOGGER.info("Baixando o modelo de tradução: {} (só na primeira vez)...", a);
			Path parcial = pasta.resolve(a + ".part");
			HttpResponse<InputStream> r = http.send(HttpRequest.newBuilder(URI.create(url + a)).GET().build(),
					HttpResponse.BodyHandlers.ofInputStream());
			if (r.statusCode() != 200) {
				r.body().close();
				throw new IOException("download de " + a + " respondeu HTTP " + r.statusCode());
			}
			try (InputStream in = r.body()) {
				Files.copy(in, parcial, StandardCopyOption.REPLACE_EXISTING);
			}
			Files.move(parcial, destino, StandardCopyOption.REPLACE_EXISTING);
			LOGGER.info("{} baixado ({} MB).", a, Files.size(destino) / (1024 * 1024));
		}
	}

	private record Hipotese(int[] seq, double score) {}

	/**
	 * As candidatas do beam search, melhor primeiro, sem repetidas. Candidatas com &lt;unk&gt; (o modelo não
	 * conseguiu escrever alguma letra) ficam de fora. Lista vazia = não há tradução confiável.
	 */
	List<String> traduzir(String texto) throws OrtException {
		List<String> r = new ArrayList<>();
		for (Candidata c : candidatas(texto, BEAMS)) r.add(c.texto());
		return r;
	}

	/** Uma candidata e sua pontuação (média das log-probabilidades por token, como no beam do Python). */
	record Candidata(String texto, double score) {}

	/** Beam search com o tamanho dado (1 = guloso). Melhor primeiro, sem repetidas, sem &lt;unk&gt;. */
	List<Candidata> candidatas(String texto, int beamsN) throws OrtException {
		return candidatasLote(List.of(texto), beamsN, () -> false).get(0);
	}

	/** Candidatas de cada texto, como em traduzir(), mas vários textos numa chamada só do modelo. */
	@Override
	public List<List<String>> traduzirLote(List<String> textos, BooleanSupplier cancelar) throws OrtException {
		List<List<String>> r = new ArrayList<>();
		for (List<Candidata> cs : candidatasLote(textos, BEAMS, cancelar)) {
			List<String> l = new ArrayList<>();
			for (Candidata c : cs) l.add(c.texto());
			r.add(l);
		}
		return r;
	}

	/** O estado da busca de um texto do lote. */
	private final class Busca {
		final String texto;
		final int s, maxPassos;
		final int beamsN;
		List<Hipotese> beams = new ArrayList<>(List.of(new Hipotese(new int[]{tok.pad}, 0)));
		final List<Hipotese> prontas = new ArrayList<>();
		boolean terminou;

		Busca(String texto, int s, int beamsN) {
			this.texto = texto;
			this.s = s;
			this.beamsN = beamsN;
			this.maxPassos = Math.min(512, 2 * s + 10);
			this.terminou = s > 512;
		}

		/** Um passo, com as log-probabilidades dos beams deste texto (linhas desde 'inicio' em lp). */
		void avancar(float[][] lp, int inicio, int passo) {
			int pad = tok.pad, eos = tok.eos, n = beams.size();
			List<double[]> cand = new ArrayList<>(); // {score, indiceDoBeam, token}
			for (int i = 0; i < n; i++) {
				float[] l = lp[inicio + i];
				l[pad] = Float.NEGATIVE_INFINITY;
				double lse = logSomaExp(l);
				for (int tokId : topK(l, 2 * beamsN)) cand.add(new double[]{beams.get(i).score + (l[tokId] - lse), i, tokId});
			}
			cand.sort((a, b) -> Double.compare(b[0], a[0]));
			List<Hipotese> novos = new ArrayList<>();
			for (double[] c : cand) {
				int[] seq = beams.get((int) c[1]).seq;
				int tokId = (int) c[2];
				if (tokId == eos) {
					prontas.add(new Hipotese(Arrays.copyOfRange(seq, 1, seq.length), c[0] / seq.length));
				} else {
					int[] nova = Arrays.copyOf(seq, seq.length + 1);
					nova[seq.length] = tokId;
					novos.add(new Hipotese(nova, c[0]));
				}
				if (novos.size() == beamsN) break;
			}
			beams = novos;
			if (beams.isEmpty() || passo + 1 >= maxPassos) terminou = true;
			else if (prontas.size() >= beamsN) {
				double melhorPronta = prontas.stream().mapToDouble(Hipotese::score).max().orElseThrow();
				if (beams.get(0).score / beams.get(0).seq.length < melhorPronta) terminou = true;
			}
		}

		List<Candidata> resultado() {
			if (s > 512) return List.of(); // além do limite do modelo
			if (prontas.isEmpty()) {
				for (Hipotese b : beams) prontas.add(new Hipotese(Arrays.copyOfRange(b.seq, 1, b.seq.length), b.score / b.seq.length));
			}
			prontas.sort((a, b) -> Double.compare(b.score, a.score));
			LinkedHashSet<String> vistos = new LinkedHashSet<>();
			List<Candidata> saida = new ArrayList<>();
			for (Hipotese h : prontas) {
				if (Arrays.stream(h.seq).anyMatch(x -> x == tok.unk)) continue; // letra que o modelo não sabe escrever
				String c = tok.decodificar(h.seq);
				// O modelo gosta de pôr ponto final; só fica se o original também tinha.
				if (c.endsWith(".") && !texto.strip().endsWith(".") && !c.endsWith("..")) c = c.substring(0, c.length() - 1);
				if (!c.isBlank() && vistos.add(c)) saida.add(new Candidata(c, h.score));
			}
			return saida;
		}
	}

	/**
	 * Beam search de vários textos ao mesmo tempo. Cada texto tem a sua busca (mesmo resultado que sozinho),
	 * mas a cada passo os beams de todos vão numa única chamada do decoder: o modelo lê os pesos da memória
	 * uma vez para o lote inteiro. (Medido: neste modelo, sem KV-cache, o lote não acelera; o ganho do modo turbo
	 * vem de vários textos em paralelo. Fica como caminho único, igual ao individual.)
	 * @param cancelar conferido a cada passo da busca (dezenas de ms); se ficar true, lança Modelo.Cancelado.
	 */
	List<List<Candidata>> candidatasLote(List<String> textos, int beamsN, BooleanSupplier cancelar) throws OrtException {
		int g = textos.size();
		int[][] ids = new int[g][];
		List<Busca> buscas = new ArrayList<>();
		int smax = 1;
		for (int i = 0; i < g; i++) {
			ids[i] = tok.codificar(textos.get(i));
			buscas.add(new Busca(textos.get(i), ids[i].length, beamsN));
			if (ids[i].length <= 512) smax = Math.max(smax, ids[i].length);
		}
		// Encoder: todos de uma vez, completando os mais curtos com pad (a máscara 0 faz o modelo ignorar).
		long[] src = new long[g * smax], mask = new long[g * smax];
		Arrays.fill(src, tok.pad);
		for (int i = 0; i < g; i++) {
			if (buscas.get(i).terminou) continue;
			for (int j = 0; j < ids[i].length; j++) { src[i * smax + j] = ids[i][j]; mask[i * smax + j] = 1; }
		}
		float[] hidden;
		int d;
		try (OnnxTensor in = OnnxTensor.createTensor(env, LongBuffer.wrap(src), new long[]{g, smax});
		     OnnxTensor m = OnnxTensor.createTensor(env, LongBuffer.wrap(mask), new long[]{g, smax});
		     OrtSession.Result r = enc.run(Map.of("input_ids", in, "attention_mask", m))) {
			OnnxTensor h = (OnnxTensor) r.get(0);
			d = (int) h.getInfo().getShape()[2];
			FloatBuffer fb = h.getFloatBuffer();
			hidden = new float[fb.remaining()];
			fb.get(hidden);
		}

		for (int passo = 0; ; passo++) {
			if (cancelar.getAsBoolean()) throw new Modelo.Cancelado();
			List<Integer> ativos = new ArrayList<>();
			int n = 0;
			for (int i = 0; i < g; i++) if (!buscas.get(i).terminou) { ativos.add(i); n += buscas.get(i).beams.size(); }
			if (ativos.isEmpty()) break;
			int t = passo + 1; // todos começaram juntos: todos os beams têm o mesmo tamanho
			long[] dIds = new long[n * t];
			float[] hs = new float[n * smax * d];
			long[] ms = new long[n * smax];
			int linha = 0;
			for (int i : ativos) {
				for (Hipotese b : buscas.get(i).beams) {
					for (int j = 0; j < t; j++) dIds[linha * t + j] = b.seq[j];
					System.arraycopy(hidden, i * smax * d, hs, linha * smax * d, smax * d);
					System.arraycopy(mask, i * smax, ms, linha * smax, smax);
					linha++;
				}
			}
			float[][] lp;
			try (OnnxTensor a = OnnxTensor.createTensor(env, LongBuffer.wrap(dIds), new long[]{n, t});
			     OnnxTensor b = OnnxTensor.createTensor(env, FloatBuffer.wrap(hs), new long[]{n, smax, d});
			     OnnxTensor c = OnnxTensor.createTensor(env, LongBuffer.wrap(ms), new long[]{n, smax});
			     OrtSession.Result r = dec.run(Map.of("decoder_input_ids", a, "encoder_hidden_states", b, "encoder_attention_mask", c))) {
				lp = (float[][]) r.get(0).getValue();
			}
			int inicio = 0;
			for (int i : ativos) {
				Busca bu = buscas.get(i);
				int k = bu.beams.size();
				bu.avancar(lp, inicio, passo);
				inicio += k;
			}
		}
		List<List<Candidata>> out = new ArrayList<>();
		for (Busca b : buscas) out.add(b.resultado());
		return out;
	}

	private static double logSomaExp(float[] l) {
		double max = Double.NEGATIVE_INFINITY;
		for (float v : l) if (v > max) max = v;
		if (max == Double.NEGATIVE_INFINITY) return max;
		double soma = 0;
		for (float v : l) soma += Math.exp(v - max);
		return max + Math.log(soma);
	}

	/** Índices dos k maiores valores (ordem qualquer). */
	private static int[] topK(float[] l, int k) {
		int[] idx = new int[k];
		float[] val = new float[k];
		Arrays.fill(val, Float.NEGATIVE_INFINITY);
		Arrays.fill(idx, -1);
		for (int i = 0; i < l.length; i++) {
			float v = l[i];
			int menor = 0;
			for (int j = 1; j < k; j++) if (val[j] < val[menor]) menor = j;
			if (v > val[menor] || idx[menor] < 0) { val[menor] = v; idx[menor] = i; }
		}
		return Arrays.stream(idx).filter(i -> i >= 0).toArray();
	}

	@Override
	public void close() {
		try { enc.close(); } catch (OrtException ignored) {}
		try { dec.close(); } catch (OrtException ignored) {}
	}
}

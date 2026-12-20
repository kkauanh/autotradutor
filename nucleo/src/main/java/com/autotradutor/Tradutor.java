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

import static com.autotradutor.Motor.LOGGER;

/**
 * Tradutor offline: opus-mt-tc-big-en-pt em ONNX (encoder + decoder sem cache), com beam search de 4.
 * Mesmo algoritmo de ferramentas/experimento_glossario.py (nbest), que foi usado para medir o glossário.
 * Abre ~0,7 GB de RAM: feche (close) quando terminar.
 */
final class Tradutor implements AutoCloseable {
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
		int[] ids = tok.codificar(texto);
		int s = ids.length;
		if (s > 512) return List.of(); // além do limite do modelo
		long[] src = new long[s];
		long[] mask = new long[s];
		for (int i = 0; i < s; i++) { src[i] = ids[i]; mask[i] = 1; }

		float[] hidden; // [1, s, d]
		int d;
		try (OnnxTensor in = OnnxTensor.createTensor(env, LongBuffer.wrap(src), new long[]{1, s});
		     OnnxTensor m = OnnxTensor.createTensor(env, LongBuffer.wrap(mask), new long[]{1, s});
		     OrtSession.Result r = enc.run(Map.of("input_ids", in, "attention_mask", m))) {
			OnnxTensor h = (OnnxTensor) r.get(0);
			long[] forma = h.getInfo().getShape();
			d = (int) forma[2];
			FloatBuffer fb = h.getFloatBuffer();
			hidden = new float[fb.remaining()];
			fb.get(hidden);
		}

		int pad = tok.pad, eos = tok.eos;
		List<Hipotese> beams = new ArrayList<>(List.of(new Hipotese(new int[]{pad}, 0)));
		List<Hipotese> prontas = new ArrayList<>();
		int maxPassos = Math.min(512, 2 * s + 10);
		for (int passo = 0; passo < maxPassos; passo++) {
			int n = beams.size(), t = beams.get(0).seq.length;
			float[][] lp = decodificar(beams, n, t, s, d, hidden, mask);
			List<double[]> cand = new ArrayList<>(); // {score, indiceDoBeam, token}
			for (int i = 0; i < n; i++) {
				float[] l = lp[i];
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
			if (beams.isEmpty()) break;
			if (prontas.size() >= beamsN) {
				double melhorPronta = prontas.stream().mapToDouble(Hipotese::score).max().orElseThrow();
				if (beams.get(0).score / beams.get(0).seq.length < melhorPronta) break;
			}
		}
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

	/** Uma passada do decoder para todos os beams: log-probabilidades do próximo token, [n][vocab]. */
	private float[][] decodificar(List<Hipotese> beams, int n, int t, int s, int d, float[] hidden, long[] mask) throws OrtException {
		long[] dIds = new long[n * t];
		for (int i = 0; i < n; i++) for (int j = 0; j < t; j++) dIds[i * t + j] = beams.get(i).seq[j];
		float[] hs = new float[n * s * d];
		long[] ms = new long[n * s];
		for (int i = 0; i < n; i++) {
			System.arraycopy(hidden, 0, hs, i * s * d, s * d);
			System.arraycopy(mask, 0, ms, i * s, s);
		}
		try (OnnxTensor a = OnnxTensor.createTensor(env, LongBuffer.wrap(dIds), new long[]{n, t});
		     OnnxTensor b = OnnxTensor.createTensor(env, FloatBuffer.wrap(hs), new long[]{n, s, d});
		     OnnxTensor c = OnnxTensor.createTensor(env, LongBuffer.wrap(ms), new long[]{n, s});
		     OrtSession.Result r = dec.run(Map.of("decoder_input_ids", a, "encoder_hidden_states", b, "encoder_attention_mask", c))) {
			return (float[][]) r.get(0).getValue();
		}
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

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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import static com.autotradutor.Motor.LOGGER;

/**
 * Tradutor offline: opus-mt-tc-big-en-pt em ONNX, com beam search de 4.
 * Mesmo algoritmo de ferramentas/experimento_glossario.py (nbest), que foi usado para medir o glossário.
 * Dois jeitos de rodar o decoder, com a mesma busca:
 * - modo rápido (KV-cache): cruzado.onnx (memória da frase em inglês, uma vez por texto) + decoder-kv.onnx
 *   (só a palavra nova de cada beam + o cache de cada beam); ferramentas/exportar_modelo_kv.py.
 * - modo normal: decoder.onnx recalcula a frase inteira a cada palavra (o original; fica como reserva).
 * Abre ~0,7 GB de RAM: feche (close) quando terminar.
 */
final class Tradutor implements Modelo {
	static final int BEAMS = 4;
	/** Sempre necessários. */
	static final List<String> BASE = List.of("tokenizer.json", "encoder.onnx");
	/** Modo rápido (KV-cache). */
	static final List<String> ARQUIVOS_KV = List.of("cruzado.onnx", "decoder-kv.onnx");
	/** Modo normal (o original): reserva quando o modo rápido não está disponível. */
	static final String DECODER_NORMAL = "decoder.onnx";
	/** Modo rápido: textos por chamada do decoder. Com cache, cada passo custa quase só a leitura dos pesos,
	 *  então juntar textos sai quase de graça (medido em ferramentas: 4,6 ms por linha sozinho, 1,6 ms com 8 textos). */
	static final int TEXTOS_POR_CHAMADA_RAPIDO = 8;
	/** URLs em que o modo rápido já foi tentado nesta sessão do jogo (não insiste a cada recarga). */
	private static final Set<String> TENTOU_KV = ConcurrentHashMap.newKeySet();

	private final OrtEnvironment env;
	private final OrtSession enc;
	/** Modo normal: decoder sem cache. null no modo rápido. */
	private final OrtSession dec;
	/** Modo rápido: atenção cruzada e decoder com cache. null no modo normal. */
	private final OrtSession cruz, decKv;
	/** Modo rápido: nomes das entradas/saídas de cache, na ordem k0, v0, k1, v1... */
	private final List<String> nomesCruz = new ArrayList<>(), nomesPassado = new ArrayList<>(), nomesNovo = new ArrayList<>();
	final Tokenizador tok;

	private Tradutor(Path pasta, int threads, boolean rapido) throws IOException, OrtException {
		tok = new Tokenizador(pasta.resolve("tokenizer.json"));
		env = OrtEnvironment.getEnvironment();
		OrtSession.SessionOptions o = new OrtSession.SessionOptions();
		o.setIntraOpNumThreads(threads);
		o.setInterOpNumThreads(1);
		o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
		enc = env.createSession(pasta.resolve("encoder.onnx").toString(), o);
		if (rapido) {
			dec = null;
			cruz = env.createSession(pasta.resolve("cruzado.onnx").toString(), o);
			decKv = env.createSession(pasta.resolve("decoder-kv.onnx").toString(), o);
			int camadas = (int) decKv.getInputNames().stream().filter(n -> n.startsWith("passado_")).count() / 2;
			for (int i = 0; i < camadas; i++) {
				for (String kv : List.of("k", "v")) {
					nomesCruz.add("cruzado_" + kv + i);
					nomesPassado.add("passado_" + kv + i);
					nomesNovo.add("novo_" + kv + i);
				}
			}
		} else {
			cruz = decKv = null;
			dec = env.createSession(pasta.resolve(DECODER_NORMAL).toString(), o);
		}
	}

	/** Baixa o que faltar (uma vez só) e abre o modelo, no modo rápido se possível. */
	static Tradutor abrir(Path pasta, String url, int threads) throws IOException, InterruptedException, OrtException {
		return abrir(pasta, url, threads, true);
	}

	/**
	 * Baixa o que faltar e abre o modelo.
	 * @param rapido true = usar o KV-cache se os arquivos existirem ou puderem ser baixados; se não der
	 *               (ainda não publicados, sem internet), usa o modo normal sem erro.
	 */
	static Tradutor abrir(Path pasta, String url, int threads, boolean rapido) throws IOException, InterruptedException, OrtException {
		for (String a : BASE) baixarSeFaltar(pasta, url, a);
		boolean kv = rapido && temRapido(pasta);
		if (rapido && !kv && TENTOU_KV.add(url)) {
			try {
				for (String a : ARQUIVOS_KV) baixarSeFaltar(pasta, url, a);
				kv = true;
			} catch (IOException e) {
				LOGGER.info("Modo rápido do tradutor (KV-cache) indisponível por enquanto ({}); usando o modo normal.", e.getMessage());
			}
		}
		if (!kv) baixarSeFaltar(pasta, url, DECODER_NORMAL);
		Tradutor t = new Tradutor(pasta, threads, kv);
		LOGGER.info("Tradutor aberto no modo {}.", kv ? "rápido (KV-cache)" : "normal");
		return t;
	}

	/** Há arquivos para traduzir (em algum dos dois modos)? */
	static boolean modeloCompleto(Path pasta) {
		return BASE.stream().allMatch(a -> Files.isRegularFile(pasta.resolve(a)))
				&& (temRapido(pasta) || Files.isRegularFile(pasta.resolve(DECODER_NORMAL)));
	}

	static boolean temRapido(Path pasta) {
		return ARQUIVOS_KV.stream().allMatch(a -> Files.isRegularFile(pasta.resolve(a)));
	}

	@Override
	public int textosPorChamada() {
		return rapido() ? TEXTOS_POR_CHAMADA_RAPIDO : 1;
	}

	/** true = modo rápido (KV-cache). */
	boolean rapido() {
		return decKv != null;
	}

	private static void baixarSeFaltar(Path pasta, String url, String a) throws IOException, InterruptedException {
		Path destino = pasta.resolve(a);
		if (Files.isRegularFile(destino)) return;
		Files.createDirectories(pasta);
		HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20))
				.followRedirects(HttpClient.Redirect.NORMAL).build();
		LOGGER.info("Baixando o modelo de tradução: {} (só na primeira vez)...", a);
		Path parcial = pasta.resolve(a + ".part");
		HttpResponse<InputStream> r;
		try {
			r = http.send(HttpRequest.newBuilder(URI.create(url + a)).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
		} catch (IllegalArgumentException e) {
			throw new IOException("URL inválida: " + url + a, e);
		}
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
		/** De qual beam do passo anterior veio cada beam atual (para reordenar o KV-cache). */
		int[] pais = {0};
		/** Modo rápido: primeira linha deste texto na última chamada do decoder. */
		int linha0;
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
			int[] novosPais = new int[beamsN];
			for (double[] c : cand) {
				int[] seq = beams.get((int) c[1]).seq;
				int tokId = (int) c[2];
				if (tokId == eos) {
					prontas.add(new Hipotese(Arrays.copyOfRange(seq, 1, seq.length), c[0] / seq.length));
				} else {
					int[] nova = Arrays.copyOf(seq, seq.length + 1);
					nova[seq.length] = tokId;
					novosPais[novos.size()] = (int) c[1];
					novos.add(new Hipotese(nova, c[0]));
				}
				if (novos.size() == beamsN) break;
			}
			beams = novos;
			pais = Arrays.copyOf(novosPais, novos.size());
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

		if (rapido()) decodificarComCache(buscas, hidden, mask, g, smax, d, cancelar);
		else decodificarSemCache(buscas, hidden, mask, g, smax, d, cancelar);
		List<List<Candidata>> out = new ArrayList<>();
		for (Busca b : buscas) out.add(b.resultado());
		return out;
	}

	/** Modo normal: a cada passo, cada beam manda a frase inteira já gerada. */
	private void decodificarSemCache(List<Busca> buscas, float[] hidden, long[] mask, int g, int smax, int d,
	                                 BooleanSupplier cancelar) throws OrtException {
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
	}

	/**
	 * Modo rápido (KV-cache): mesma busca, mas cada beam manda só a última palavra; o decoder devolve o cache
	 * de autoatenção com uma posição a mais. Quando o beam search escolhe, cada beam novo herda o cache do
	 * beam de onde veio (pais). A memória da frase em inglês (atenção cruzada) é calculada uma vez por texto.
	 */
	private void decodificarComCache(List<Busca> buscas, float[] hidden, long[] mask, int g, int smax, int d,
	                                 BooleanSupplier cancelar) throws OrtException {
		int nc = nomesCruz.size();
		float[][] cz = new float[nc][];
		long[] formaCz;
		try (OnnxTensor h = OnnxTensor.createTensor(env, FloatBuffer.wrap(hidden), new long[]{g, smax, d});
		     OrtSession.Result r = cruz.run(Map.of("encoder_hidden_states", h))) {
			formaCz = ((OnnxTensor) r.get(nomesCruz.get(0)).orElseThrow()).getInfo().getShape();
			for (int c = 0; c < nc; c++) cz[c] = copiar((OnnxTensor) r.get(nomesCruz.get(c)).orElseThrow());
		}
		int cab = (int) formaCz[1], dc = (int) formaCz[3];
		int blocoCz = cab * smax * dc; // um texto, numa camada
		float[][] passado = null; // saída do passo anterior: [nAnterior, cab, t, dc]
		OnnxTensor[] cruzT = null;
		long[] msT = null;
		String composicao = null; // textos ativos e quantos beams cada: se não muda, a atenção cruzada é reaproveitada
		try {
			for (int passo = 0; ; passo++) {
				if (cancelar.getAsBoolean()) throw new Modelo.Cancelado();
				List<Integer> ativos = new ArrayList<>();
				int n = 0;
				StringBuilder comp = new StringBuilder();
				for (int i = 0; i < g; i++) {
					Busca bu = buscas.get(i);
					if (bu.terminou) continue;
					ativos.add(i);
					n += bu.beams.size();
					comp.append(i).append(':').append(bu.beams.size()).append(',');
				}
				if (ativos.isEmpty()) break;
				int t = passo; // posições já no cache
				int bloco = cab * t * dc;
				long[] ids = new long[n];
				float[][] pas = new float[nc][n * bloco];
				int linha = 0;
				for (int i : ativos) {
					Busca bu = buscas.get(i);
					for (int j = 0; j < bu.beams.size(); j++) {
						int[] seq = bu.beams.get(j).seq;
						ids[linha] = seq[seq.length - 1];
						if (t > 0) {
							int origem = bu.linha0 + bu.pais[j];
							for (int c = 0; c < nc; c++) System.arraycopy(passado[c], origem * bloco, pas[c], linha * bloco, bloco);
						}
						linha++;
					}
				}
				if (!comp.toString().equals(composicao)) {
					composicao = comp.toString();
					fechar(cruzT);
					cruzT = new OnnxTensor[nc];
					msT = new long[n * smax];
					for (int c = 0; c < nc; c++) {
						float[] x = new float[n * blocoCz];
						int l = 0;
						for (int i : ativos) {
							for (int j = 0; j < buscas.get(i).beams.size(); j++, l++) {
								System.arraycopy(cz[c], i * blocoCz, x, l * blocoCz, blocoCz);
								if (c == 0) System.arraycopy(mask, i * smax, msT, l * smax, smax);
							}
						}
						cruzT[c] = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), new long[]{n, cab, smax, dc});
					}
				}
				linha = 0;
				for (int i : ativos) { buscas.get(i).linha0 = linha; linha += buscas.get(i).beams.size(); }

				float[][] lp;
				OnnxTensor[] pasT = new OnnxTensor[nc];
				try (OnnxTensor a = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), new long[]{n, 1});
				     OnnxTensor m = OnnxTensor.createTensor(env, LongBuffer.wrap(msT), new long[]{n, smax})) {
					Map<String, OnnxTensor> entrada = new HashMap<>();
					entrada.put("input_ids", a);
					entrada.put("encoder_attention_mask", m);
					for (int c = 0; c < nc; c++) {
						entrada.put(nomesCruz.get(c), cruzT[c]);
						pasT[c] = OnnxTensor.createTensor(env, FloatBuffer.wrap(pas[c]), new long[]{n, cab, t, dc});
						entrada.put(nomesPassado.get(c), pasT[c]);
					}
					try (OrtSession.Result r = decKv.run(entrada)) {
						lp = (float[][]) r.get("logprobs").orElseThrow().getValue();
						passado = new float[nc][];
						for (int c = 0; c < nc; c++) passado[c] = copiar((OnnxTensor) r.get(nomesNovo.get(c)).orElseThrow());
					}
				} finally {
					fechar(pasT);
				}
				int inicio = 0;
				for (int i : ativos) {
					Busca bu = buscas.get(i);
					int k = bu.beams.size();
					bu.avancar(lp, inicio, passo);
					inicio += k;
				}
			}
		} finally {
			fechar(cruzT);
		}
	}

	private static float[] copiar(OnnxTensor t) {
		FloatBuffer fb = t.getFloatBuffer();
		float[] x = new float[fb.remaining()];
		fb.get(x);
		return x;
	}

	private static void fechar(OnnxTensor[] ts) {
		if (ts == null) return;
		for (OnnxTensor t : ts) if (t != null) t.close();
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
		for (OrtSession s : new OrtSession[]{enc, dec, cruz, decKv}) {
			if (s == null) continue;
			try { s.close(); } catch (OrtException ignored) {}
		}
	}
}

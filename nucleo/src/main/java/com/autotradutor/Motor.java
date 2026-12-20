package com.autotradutor;

import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * O motor, igual em todas as versões do jogo. A "cola" de cada versão (Idioma) entrega os textos de idioma
 * carregados; o motor decide de onde vem cada tradução (Plano), injeta na hora o que já sabe e traduz o resto
 * em segundo plano, em lotes, injetando conforme fica pronto.
 */
public final class Motor {
	public static final String MOD_ID = "autotradutor";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	/** A cada quantos textos traduzidos injeta no jogo e mostra o progresso no log. */
	static final int LOTE = 25;
	/** Intervalo mínimo entre gravações do cache durante a tradução. */
	static final long SALVAR_A_CADA_MS = 30_000;

	/** O que o motor precisa do jogo. */
	public interface Jogo {
		/** Acrescenta traduções (chave -> texto) ao idioma carregado. Chamado só na thread do jogo. */
		void injetar(Map<String, String> traduzidas);

		void naThreadDoJogo(Runnable r);
	}

	private final Path pasta;
	private final Config config;
	private final Cache cache;
	private final Jogo jogo;
	private final Revisao revisao;
	/** Cada processar() ganha um número; o trabalho em segundo plano de um número antigo para sozinho. */
	private final AtomicInteger geracao = new AtomicInteger();
	private final ExecutorService fila = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "AutoTradutor");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});

	private Vanilla vanilla;
	private Glossario glossario;
	private int hashReferencia;

	private Motor(Path pasta, Config config, Jogo jogo) {
		this.pasta = pasta;
		this.config = config;
		this.jogo = jogo;
		this.cache = new Cache(pasta.resolve("cache-" + config.idiomaDestino + ".json"));
		this.revisao = new Revisao(pasta, config, cache, jogo);
	}

	/** Lê a config e prepara o motor. null = mod desligado na config. */
	public static Motor criar(Path pasta, Jogo jogo) {
		Config config = Config.carregar(pasta.resolve("config.json"));
		if (!config.ativo) {
			LOGGER.info("AutoTradutor desligado na config (\"ativo\": false).");
			return null;
		}
		Motor m = new Motor(pasta, config, jogo);
		LOGGER.info("AutoTradutor carregado! Idioma: {} | Modelo: {} | Cache: {} traduções", config.idiomaDestino, config.modeloUrl, m.cache.tamanho());
		return m;
	}

	public boolean indicadorLigado() {
		return config.indicador;
	}

	public String cantoIndicador() {
		return config.cantoIndicador;
	}

	/** O idioma deixou de ser pt_br: para a tradução em segundo plano e a revisão, e esconde o indicador. */
	public void parar() {
		geracao.incrementAndGet();
		revisao.parar();
		Progresso.parar();
	}

	/**
	 * Chamado na thread do jogo depois de cada carga de idiomas, só quando o idioma é pt_br.
	 *
	 * @param en        en_us de tudo (jogo + mods): chave -> texto
	 * @param pt        pt_br que já existe (do jogo, dos mods e dos pacotes de recursos)
	 * @param vanillaEn en_us só do Minecraft (referência para a tradução oficial e o glossário)
	 * @param vanillaPt pt_br só do Minecraft
	 */
	public void processar(Map<String, String> en, Map<String, String> pt, Map<String, String> vanillaEn, Map<String, String> vanillaPt) {
		int g = geracao.incrementAndGet();
		revisao.parar();
		int h = vanillaEn.hashCode() * 31 + vanillaPt.hashCode();
		if (vanilla == null || h != hashReferencia) {
			vanilla = new Vanilla(vanillaEn, vanillaPt);
			glossario = new Glossario(vanillaEn, vanillaPt);
			hashReferencia = h;
			LOGGER.info("Glossário do Minecraft: {}", glossario.resumo());
		}
		Vanilla v = vanilla;
		Glossario gl = glossario;

		Map<String, String> ov = Plano.carregarOverrides(pasta.resolve("overrides.json"));
		Plano plano = Plano.montar(en, pt, ov, ingles -> {
			String oficial = v.traduzir(ingles);
			return oficial != null ? oficial : gl.compor(ingles);
		}, cache::get);
		LOGGER.info("Idiomas: {} chaves en_us | {} do overrides.json | {} da tradução oficial do Minecraft/moldes ({} textos de referência) | {} do cache | {} textos novos a traduzir",
				en.size(), plano.porOverride(), plano.porVanilla(), v.tamanho(), plano.porCache(), plano.pendentes().size());
		if (!plano.traduzidas().isEmpty()) jogo.injetar(plano.traduzidas());

		// Para traducoes-automaticas.json e para a revisão: o que veio do modelo, com as chaves de cada texto.
		Map<String, String> automaticas = new ConcurrentHashMap<>(plano.doModelo());
		Map<String, List<String>> chavesPorTexto = new ConcurrentHashMap<>();
		en.forEach((chave, ingles) -> {
			if (plano.doModelo().containsKey(ingles) && plano.doModelo().get(ingles).equals(plano.traduzidas().get(chave))) {
				chavesPorTexto.computeIfAbsent(ingles, k -> new ArrayList<>()).add(chave);
			}
		});

		if (plano.pendentes().isEmpty()) {
			Progresso.parar();
			fila.submit(() -> terminar(g, automaticas, chavesPorTexto, gl));
			return;
		}
		fila.submit(() -> {
			if (geracao.get() != g) return;
			traduzirPendentes(g, plano.pendentes(), gl, automaticas, chavesPorTexto);
			terminar(g, automaticas, chavesPorTexto, gl);
		});
	}

	private void traduzirPendentes(int g, Map<String, List<String>> pendentes, Glossario gl,
	                               Map<String, String> automaticas, Map<String, List<String>> chavesPorTexto) {
		int total = pendentes.size();
		Progresso.iniciar(total);
		// Curtos primeiro: muitos nomes aparecem logo, e o progresso anda rápido no começo.
		List<String> textos = new ArrayList<>(pendentes.keySet());
		textos.sort(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder()));
		try (Tradutor t = Tradutor.abrir(pasta.resolve("modelo"), config.modeloUrl, config.threadsEfetivas())) {
			long inicio = System.nanoTime(), ultimoSalvo = System.currentTimeMillis();
			int feitos = 0, mantidos = 0;
			Map<String, String> lote = new HashMap<>();
			Progresso.avancar(0);
			for (String ingles : textos) {
				if (geracao.get() != g) { // idioma recarregado: o trabalho novo assume daqui
					cache.salvar();
					return;
				}
				String traducao = traduzirUm(t, gl, ingles);
				cache.put(ingles, traducao == null ? "" : traducao);
				if (traducao == null) {
					mantidos++;
				} else {
					automaticas.put(ingles, traducao);
					chavesPorTexto.put(ingles, pendentes.get(ingles));
					for (String chave : pendentes.get(ingles)) lote.put(chave, traducao);
				}
				feitos++;
				Progresso.avancar(feitos);
				if (feitos % LOTE == 0 || feitos == total) {
					Map<String, String> pronto = lote;
					lote = new HashMap<>();
					jogo.naThreadDoJogo(() -> {
						if (geracao.get() == g && !pronto.isEmpty()) jogo.injetar(pronto);
					});
					if (System.currentTimeMillis() - ultimoSalvo > SALVAR_A_CADA_MS || feitos == total) {
						cache.salvar();
						ultimoSalvo = System.currentTimeMillis();
					}
					double porSeg = feitos / Math.max(1e-9, (System.nanoTime() - inicio) / 1e9);
					LOGGER.info("Progresso: {}/{} textos ({} mantidos em inglês), {} por segundo, faltam ~{} min", feitos, total, mantidos,
							String.format(Locale.forLanguageTag("pt-BR"), "%.1f", porSeg), (long) ((total - feitos) / porSeg / 60));
				}
			}
			Progresso.concluir(System.currentTimeMillis());
		} catch (Exception e) {
			Progresso.parar();
			cache.salvar();
			LOGGER.error("O tradutor falhou ({}). Os textos que faltam ficam em inglês; tento de novo na próxima recarga de idioma (F3+T).", e.toString());
		}
	}

	/** Um texto: protege marcadores, gera candidatas, recoloca marcadores e aplica o glossário. null = fica em inglês. */
	static String traduzirUm(Tradutor t, Glossario gl, String ingles) throws ai.onnxruntime.OrtException {
		if (!QUEBRAS.matcher(ingles).find()) return traduzirParagrafo(t, gl, ingles);
		// Vários parágrafos: um de cada vez (o modelo é treinado em frases e se perde em textos longos).
		// As quebras de linha ficam exatamente como no original. Se um parágrafo falhar, o texto todo fica em inglês.
		StringBuilder sb = new StringBuilder();
		java.util.regex.Matcher m = QUEBRAS.matcher(ingles);
		int fim = 0;
		while (true) {
			boolean achou = m.find();
			String parte = ingles.substring(fim, achou ? m.start() : ingles.length());
			if (!Marcadores.temLetras(parte)) {
				sb.append(parte);
			} else {
				String antes = parte.substring(0, parte.length() - parte.stripLeading().length());
				String depois = parte.substring(parte.stripTrailing().length());
				String r = traduzirParagrafo(t, gl, parte.strip());
				if (r == null) return null;
				sb.append(antes).append(r).append(depois);
			}
			if (!achou) break;
			sb.append(m.group());
			fim = m.end();
		}
		return sb.toString();
	}

	private static final java.util.regex.Pattern QUEBRAS = java.util.regex.Pattern.compile("\\R+");

	private static String traduzirParagrafo(Tradutor t, Glossario gl, String ingles) throws ai.onnxruntime.OrtException {
		Marcadores.Protegido p = Marcadores.proteger(ingles);
		List<String> boas = new ArrayList<>();
		for (String c : t.traduzir(p.texto())) {
			String r = Marcadores.restaurar(c, p);
			if (r != null) boas.add(r);
		}
		return boas.isEmpty() ? null : gl.aplicar(ingles, boas);
	}

	/** Grava a lista para consulta e, se ligada, começa a revisão online. */
	private void terminar(int g, Map<String, String> automaticas, Map<String, List<String>> chavesPorTexto, Glossario gl) {
		if (geracao.get() != g) return;
		gravarAutomaticas(automaticas, chavesPorTexto);
		if (config.revisaoOnline) revisao.iniciar(new HashMap<>(automaticas), new HashMap<>(chavesPorTexto), gl);
	}

	/** traducoes-automaticas.json: chave -> {en, pt}, para o usuário achar a chave e corrigir no overrides.json. */
	private void gravarAutomaticas(Map<String, String> automaticas, Map<String, List<String>> chavesPorTexto) {
		Map<String, JsonObject> porChave = new TreeMap<>();
		chavesPorTexto.forEach((ingles, chaves) -> {
			String traducao = automaticas.get(ingles);
			if (traducao == null) return;
			for (String chave : chaves) {
				JsonObject o = new JsonObject();
				o.addProperty("en", ingles);
				o.addProperty("pt", traducao);
				porChave.put(chave, o);
			}
		});
		try {
			Files.createDirectories(pasta);
			Files.writeString(pasta.resolve("traducoes-automaticas.json"), Config.GSON.toJson(porChave));
		} catch (IOException e) {
			LOGGER.error("Não consegui gravar traducoes-automaticas.json: {}", e.getMessage());
		}
	}
}

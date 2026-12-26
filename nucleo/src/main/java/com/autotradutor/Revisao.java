// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

import static com.autotradutor.Motor.LOGGER;

/**
 * Revisão online opcional (desligada por padrão): segunda opinião do MyMemory para o que o modelo traduziu.
 * Marca divergências em revisao-divergencias.json; só troca sozinha no caso bem seguro (ver casoSeguro).
 * Uma consulta a cada 2 s, em segundo plano. Sem internet ou sem cota: para em silêncio.
 * O selo do que já foi conferido fica em revisao-online.json (texto em inglês -> resultado).
 */
final class Revisao {
	static final long INTERVALO_MS = 2000;
	static final String CONCORDOU = "concordou", DIVERGENTE = "divergente: revise", TROCADA = "trocada automaticamente",
			SEM_OPINIAO = "sem opinião";

	private final Path pasta;
	private final Config config;
	private final Cache cache;
	private final Motor.Jogo jogo;
	private final MyMemory api = new MyMemory();
	private final AtomicInteger geracao = new AtomicInteger();

	Revisao(Path pasta, Config config, Cache cache, Motor.Jogo jogo) {
		this.pasta = pasta;
		this.config = config;
		this.cache = cache;
		this.jogo = jogo;
	}

	void parar() {
		geracao.incrementAndGet();
	}

	/** @param doModelo inglês -> nossa tradução; @param chaves inglês -> chaves que usam esse texto. */
	void iniciar(Map<String, String> doModelo, Map<String, List<String>> chaves, Glossario gl) {
		int g = geracao.incrementAndGet();
		Thread t = new Thread(() -> rodar(g, doModelo, chaves, gl), "AutoTradutor-revisao");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		t.start();
	}

	private void rodar(int g, Map<String, String> doModelo, Map<String, List<String>> chaves, Glossario gl) {
		Map<String, String> selos = lerMapa(pasta.resolve("revisao-online.json"), new TypeToken<TreeMap<String, String>>() {});
		Map<String, Object> divergencias = lerMapa(pasta.resolve("revisao-divergencias.json"), new TypeToken<TreeMap<String, Object>>() {});
		List<String> fila = new ArrayList<>();
		for (String ingles : new TreeMap<>(doModelo).keySet()) if (!selos.containsKey(ingles)) fila.add(ingles);
		if (fila.isEmpty()) return;
		LOGGER.info("Revisão online: {} textos para conferir com o MyMemory (1 a cada {} s).", fila.size(), INTERVALO_MS / 1000);

		int conferidos = 0, marcados = 0, trocados = 0;
		try {
			for (String ingles : fila) {
				if (geracao.get() != g) break;
				String nossa = doModelo.get(ingles);
				MyMemory.Resposta r = api.consultar(ingles, config.emailMyMemory);
				Resultado res = avaliar(ingles, nossa, r, gl);
				selos.put(ingles, res.estado);
				if (!res.estado.equals(CONCORDOU) && !res.estado.equals(SEM_OPINIAO)) {
					JsonObject o = new JsonObject();
					o.addProperty("estado", res.estado);
					o.addProperty("nossa", nossa);
					o.addProperty("mymemory", res.mymemory);
					o.add("chaves", Config.GSON.toJsonTree(chaves.getOrDefault(ingles, List.of())));
					divergencias.put(ingles, o);
					marcados++;
				}
				if (res.estado.equals(TROCADA)) {
					trocados++;
					cache.put(ingles, res.mymemory);
					Map<String, String> inj = new LinkedHashMap<>();
					for (String chave : chaves.getOrDefault(ingles, List.of())) inj.put(chave, res.mymemory);
					jogo.naThreadDoJogo(() -> jogo.injetar(inj));
				}
				if (++conferidos % 10 == 0) gravar(selos, divergencias);
				Thread.sleep(INTERVALO_MS);
			}
		} catch (MyMemory.SemCota e) {
			LOGGER.info("Revisão online pausada: cota do MyMemory esgotada por hoje ({}). Continua numa próxima vez.", e.getMessage());
		} catch (IOException | RuntimeException e) {
			LOGGER.info("Revisão online pausada (sem internet ou serviço fora: {}). Continua numa próxima vez.", e.getMessage());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		gravar(selos, divergencias);
		if (trocados > 0) cache.salvar();
		LOGGER.info("Revisão online: {} conferidos, {} marcados em revisao-divergencias.json ({} trocados automaticamente).", conferidos, marcados, trocados);
	}

	record Resultado(String estado, String mymemory) {}

	/** A decisão, separada da rede para poder ser testada. */
	static Resultado avaliar(String ingles, String nossa, MyMemory.Resposta r, Glossario gl) {
		String topo = r.topo();
		String seguro = casoSeguro(ingles, nossa, r, gl);
		if (seguro != null) return new Resultado(TROCADA, seguro);
		if (normal(topo).equals(normal(nossa))) return new Resultado(CONCORDOU, topo);
		if (normal(topo).equals(normal(ingles)) || topo.isBlank()) return new Resultado(SEM_OPINIAO, topo);
		return new Resultado(DIVERGENTE, topo);
	}

	/**
	 * Troca sozinha só se: nossa tradução ficou idêntica ao inglês (o modelo não traduziu), a memória humana e a
	 * tradução automática do MyMemory dizem a mesma coisa, os marcadores estão intactos e os termos oficiais do
	 * Minecraft foram respeitados. Devolve a nova tradução, ou null.
	 */
	static String casoSeguro(String ingles, String nossa, MyMemory.Resposta r, Glossario gl) {
		if (!normal(nossa).equals(normal(ingles))) return null;
		String humana = null, automatica = null;
		for (MyMemory.Match m : r.matches()) {
			if (m.automatica()) { if (automatica == null) automatica = m.traducao(); }
			else if (humana == null) humana = m.traducao();
		}
		if (humana == null || automatica == null || !normal(humana).equals(normal(automatica))) return null;
		if (normal(humana).equals(normal(ingles))) return null;
		if (!Marcadores.mesmosMarcadores(ingles, humana) || !gl.respeitaTermos(ingles, humana)) return null;
		return humana;
	}

	/** Para comparar: minúsculas, espaços simples, sem pontuação no fim. */
	static String normal(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip().replaceAll("[.!?;:]+$", "");
	}

	private void gravar(Map<String, String> selos, Map<String, Object> divergencias) {
		try {
			Files.createDirectories(pasta);
			Files.writeString(pasta.resolve("revisao-online.json"), Config.GSON.toJson(selos));
			Files.writeString(pasta.resolve("revisao-divergencias.json"), Config.GSON.toJson(divergencias));
		} catch (IOException e) {
			LOGGER.error("Não consegui gravar os arquivos da revisão online: {}", e.getMessage());
		}
	}

	private static <T extends Map<String, ?>> T lerMapa(Path arquivo, TypeToken<T> tipo) {
		try {
			if (Files.exists(arquivo)) {
				T m = Config.GSON.fromJson(JsonParser.parseString(Files.readString(arquivo)), tipo.getType());
				if (m != null) return m;
			}
		} catch (IOException | JsonParseException | IllegalStateException e) {
			LOGGER.error("{} com erro ({}); começando uma lista nova.", arquivo.getFileName(), e.getMessage());
		}
		return Config.GSON.fromJson("{}", tipo.getType());
	}
}

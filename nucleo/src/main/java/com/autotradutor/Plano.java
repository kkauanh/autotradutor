// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static com.autotradutor.Motor.LOGGER;

/**
 * Decide, para cada chave de idioma, de onde vem o texto em português.
 * Prioridade: overrides.json > pt_br do próprio mod > tradução oficial do Minecraft > cache > modelo (pendentes).
 */
/** @param doModelo texto em inglês -> tradução que veio do modelo (via cache); é o que a revisão online confere. */
record Plano(Map<String, String> traduzidas, Map<String, List<String>> pendentes, Map<String, String> doModelo,
             int porOverride, int porVanilla, int porCache) {

	/**
	 * @param ov    overrides.json. A entrada pode ser uma CHAVE (vale sempre, até por cima do pt_br do mod)
	 *              ou um TEXTO em inglês (vale para todas as chaves com esse texto que não têm pt_br).
	 * @param vanilla texto em inglês -> tradução oficial do Minecraft, ou null
	 * @param cache texto em inglês -> tradução guardada; "" = rejeitada antes (fica em inglês); null = nunca vista
	 */
	static Plano montar(Map<String, String> en, Map<String, String> pt, Map<String, String> ov,
	                    Function<String, String> vanilla, Function<String, String> cache) {
		Map<String, String> traduzidas = new HashMap<>();
		Map<String, List<String>> pendentes = new HashMap<>();
		Map<String, String> doModelo = new HashMap<>();
		int porOverride = 0, porVanilla = 0, porCache = 0;
		for (Map.Entry<String, String> e : en.entrySet()) {
			String chave = e.getKey(), ingles = e.getValue();
			String o = ov.get(chave);
			if (o == null && !pt.containsKey(chave)) o = ov.get(ingles);
			if (o != null) {
				traduzidas.put(chave, o);
				porOverride++;
				continue;
			}
			if (pt.containsKey(chave) || !Marcadores.temLetras(ingles)) continue; // já traduzida, ou sem letras
			String v = vanilla.apply(ingles);
			if (v != null) {
				traduzidas.put(chave, v);
				porVanilla++;
				continue;
			}
			String c = cache.apply(ingles);
			if (c == null) {
				pendentes.computeIfAbsent(ingles, k -> new ArrayList<>()).add(chave);
			} else if (!c.isEmpty()) {
				traduzidas.put(chave, c);
				doModelo.put(ingles, c);
				porCache++;
			}
		}
		return new Plano(traduzidas, pendentes, doModelo, porOverride, porVanilla, porCache);
	}

	static final String EXEMPLO = """
			{
			  "_como_usar": "Corrija traduções aqui. Use a CHAVE (ex.: tag.item.c.tools.wrench) ou o TEXTO em inglês (ex.: Wrenches). Veja as chaves em traducoes-automaticas.json. Aperte F3+T no jogo para aplicar.",
			  "Wrenches": "Chaves Inglesas"
			}
			""";

	/** Lê overrides.json; cria um exemplo se não existir. Arquivo com erro: avisa e ignora, sem sobrescrever. */
	static Map<String, String> carregarOverrides(Path arquivo) {
		try {
			if (Files.notExists(arquivo)) {
				Files.createDirectories(arquivo.getParent());
				Files.writeString(arquivo, EXEMPLO);
			}
			Map<String, String> m = Config.GSON.fromJson(Files.readString(arquivo), new TypeToken<LinkedHashMap<String, String>>() {}.getType());
			return m == null ? Map.of() : m;
		} catch (IOException | JsonParseException e) {
			LOGGER.error("overrides.json com erro ({}). Correções manuais ignoradas até consertar; o arquivo não foi alterado.", e.getMessage());
			return Map.of();
		}
	}
}

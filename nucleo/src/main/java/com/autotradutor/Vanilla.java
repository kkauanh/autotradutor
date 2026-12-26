// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Tradução oficial do Minecraft como referência: se o texto de um mod é igual a um texto do jogo,
 * usa a tradução oficial. Aceita também diferença de maiúsculas e plural simples, só quando é seguro.
 */
final class Vanilla {
	private final Map<String, String> exato = new HashMap<>();
	private final Map<String, String> minusculo = new HashMap<>();
	/** Só nomes de itens/blocos/criaturas/biomas: com certeza substantivos, seguros para o plural. */
	private final Map<String, String> nomes = new HashMap<>();
	private static final java.util.regex.Pattern CHAVE_DE_NOME = java.util.regex.Pattern.compile("(item|block|entity|biome)\\.minecraft\\.[a-z0-9_]+");

	/** @param en/pt os arquivos en_us e pt_br do Minecraft (chave -> texto). */
	Vanilla(Map<String, String> en, Map<String, String> pt) {
		Map<String, Map<String, Integer>> votos = new HashMap<>(), votosMin = new HashMap<>(), votosNomes = new HashMap<>();
		en.forEach((k, ingles) -> {
			String p = pt.get(k);
			if (p == null || p.isBlank()) return;
			votos.computeIfAbsent(ingles, x -> new HashMap<>()).merge(p, 1, Integer::sum);
			votosMin.computeIfAbsent(ingles.toLowerCase(Locale.ROOT), x -> new HashMap<>()).merge(p, 1, Integer::sum);
			if (CHAVE_DE_NOME.matcher(k).matches()) {
				votosNomes.computeIfAbsent(ingles.toLowerCase(Locale.ROOT), x -> new HashMap<>()).merge(p, 1, Integer::sum);
			}
		});
		votos.forEach((ingles, v) -> { String p = vencedor(v); if (p != null) exato.put(ingles, p); });
		votosMin.forEach((ingles, v) -> { String p = vencedor(v); if (p != null) minusculo.put(ingles, p); });
		votosNomes.forEach((ingles, v) -> { String p = vencedor(v); if (p != null) nomes.put(ingles, p); });
	}

	/** A tradução mais usada pelo jogo; empate = ambíguo (null, deixa para o modelo). */
	private static String vencedor(Map<String, Integer> v) {
		String melhor = null;
		int max = 0;
		boolean empate = false;
		for (Map.Entry<String, Integer> e : v.entrySet()) {
			if (e.getValue() > max) { melhor = e.getKey(); max = e.getValue(); empate = false; }
			else if (e.getValue() == max) empate = true;
		}
		return empate ? null : melhor;
	}

	int tamanho() {
		return exato.size();
	}

	/** Tradução oficial para este texto, ou null se não houver uma segura. */
	String traduzir(String ingles) {
		String p = exato.get(ingles);
		if (p != null) return p;
		String min = ingles.toLowerCase(Locale.ROOT);
		p = minusculo.get(min);
		if (p != null) return p;
		for (String singular : singulares(min)) {
			p = nomes.get(singular);
			if (p != null) return pluralizar(p); // null se o plural em português não for seguro
		}
		return null;
	}

	/** Candidatos a singular em inglês, só para plurais regulares da última palavra. */
	static java.util.List<String> singulares(String t) {
		java.util.List<String> c = new java.util.ArrayList<>();
		if (t.endsWith("ies") && t.length() > 4) c.add(t.substring(0, t.length() - 3) + "y");
		if (t.endsWith("es") && t.matches(".*(s|x|z|ch|sh)es")) c.add(t.substring(0, t.length() - 2));
		if (t.endsWith("s") && !t.endsWith("ss") && t.length() > 3) c.add(t.substring(0, t.length() - 1));
		return c;
	}

	private static final Set<String> LIGACOES = Set.of("de", "da", "do", "das", "dos");

	/**
	 * Plural em português só nos casos seguros: uma palavra, ou "Substantivo de X" (só o substantivo muda:
	 * "Vara de Pescar" -> "Varas de Pescar"). Adjetivos ("Cobre Encerado") e hífens ficam para o modelo.
	 */
	static String pluralizar(String pt) {
		if (pt.contains("-") || pt.contains("%")) return null;
		String[] w = pt.split(" ");
		if (w.length > 1 && !LIGACOES.contains(w[1].toLowerCase(Locale.ROOT))) return null;
		String p = pluralPalavra(w[0]);
		if (p == null) return null;
		w[0] = p;
		return String.join(" ", w);
	}

	static String pluralPalavra(String s) {
		if (s.length() < 2 || !s.codePoints().allMatch(Character::isLetter)) return null;
		boolean caixaAlta = s.equals(s.toUpperCase(Locale.ROOT));
		String low = s.toLowerCase(Locale.ROOT);
		String r;
		if (low.endsWith("ão") || low.endsWith("õe")) return null;          // mão/pão/limão: irregular
		else if (low.matches(".*[aeiouáéíóúâêôã]")) r = s + "s";          // pedra -> pedras, maçã -> maçãs
		else if (low.endsWith("m")) r = s.substring(0, s.length() - 1) + "ns"; // item -> itens
		else if (low.matches(".*(or|z)")) r = s + "es";                     // minerador -> mineradores, luz -> luzes (-ar/-er/-ir: verbo? modelo)
		else if (low.endsWith("al")) r = s.substring(0, s.length() - 1) + "is"; // metal -> metais
		else if (low.endsWith("ol")) r = s.substring(0, s.length() - 2) + "óis"; // farol -> faróis
		else return null;                                                  // -el, -il, -s, -x...: na dúvida, modelo
		return caixaAlta ? r.toUpperCase(Locale.ROOT) : r;
	}
}

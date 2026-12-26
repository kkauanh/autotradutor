// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Glossário montado da tradução oficial do Minecraft. Técnicas escolhidas por medição (Fatia 7B,
 * 20% do vanilla como prova): termos certos 63,6% -> 84,4%, nomes iguais à Mojang 39 -> 85 de 385.
 * <ul>
 *   <li>T4 moldes: "X Stairs" -> "Escadas de X" quando X é um nome conhecido (sem modelo).</li>
 *   <li>T2 escolher: entre as candidatas do modelo, a que usa mais termos oficiais.</li>
 *   <li>T3 corrigir: termo que ficou em inglês vira o oficial; desiste se ficar em ordem inglesa.</li>
 * </ul>
 */
final class Glossario {
	private static final Pattern NOME = Pattern.compile("(item|block|entity|biome)\\.minecraft\\.[a-z0-9_]+");
	private static final Pattern PAL_EN = Pattern.compile("[A-Za-z']+");
	private static final Pattern PAL_PT = Pattern.compile("[\\p{L}\\p{N}_']+");
	private static final Set<String> STOP_EN = Set.of("of", "the", "and", "on", "a", "an", "with", "o'", "in", "to", "for", "or");
	private static final Set<String> STOP_PT = Set.of("de", "da", "do", "das", "dos", "e", "com", "em", "a", "o", "as", "os", "na", "no", "para", "um", "uma");
	private static final int MAX_PALAVRAS_NOME = 6;

	/** Nome completo em inglês (minúsculo) -> nome oficial. Ex.: "minecart" -> "Carrinho de Mina". */
	private final Map<String, String> nomes = new HashMap<>();
	/** Palavra em inglês -> raiz em português. Ex.: "waxed" -> "encerad". */
	private final Map<String, String> palavras = new HashMap<>();
	/** Raiz -> forma mais comum. Ex.: "encerad" -> "encerado". */
	private final Map<String, String> formaPrincipal = new HashMap<>();
	/** Última palavra -> molde. Ex.: "stairs" -> "Escadas de {}". */
	private final Map<String, String> moldes = new HashMap<>();

	/** @param en/pt os arquivos en_us e pt_br do Minecraft (chave -> texto). */
	Glossario(Map<String, String> en, Map<String, String> pt) {
		Map<String, Map<String, Integer>> votos = new HashMap<>();
		Set<String> ehNome = new HashSet<>();
		en.forEach((k, ingles) -> {
			String p = pt.get(k);
			if (p == null || p.isBlank() || ingles.contains("%") || ingles.contains("§")) return;
			votos.computeIfAbsent(ingles, x -> new HashMap<>()).merge(p, 1, Integer::sum);
			if (NOME.matcher(k).matches()) ehNome.add(ingles);
		});
		Map<String, String> pares = new HashMap<>();
		votos.forEach((ingles, v) -> {
			String p = vencedor(v);
			if (p != null) pares.put(ingles, p);
		});

		List<String> listaNomes = new ArrayList<>();
		for (String t : ehNome) {
			if (pares.containsKey(t) && t.split(" ").length <= MAX_PALAVRAS_NOME) {
				listaNomes.add(t);
				nomes.put(t.toLowerCase(Locale.ROOT), pares.get(t));
			}
		}

		// Palavras soltas: ligação um-para-um pela força de associação (Dice) entre palavras dos nomes.
		Map<String, Integer> cEn = new HashMap<>(), cPt = new HashMap<>(), cPar = new HashMap<>();
		Map<String, Map<String, Integer>> formas = new HashMap<>();
		for (String t : listaNomes) {
			Set<String> we = new HashSet<>();
			for (String w : palavrasEn(t)) if (!STOP_EN.contains(w)) we.add(w);
			Set<String> wp = new HashSet<>();
			for (String w : palavrasPt(pares.get(t))) {
				if (STOP_PT.contains(w)) continue;
				wp.add(raiz(w));
				formas.computeIfAbsent(raiz(w), x -> new HashMap<>()).merge(w, 1, Integer::sum);
			}
			we.forEach(a -> cEn.merge(a, 1, Integer::sum));
			wp.forEach(b -> cPt.merge(b, 1, Integer::sum));
			for (String a : we) for (String b : wp) cPar.merge(a + "\u0000" + b, 1, Integer::sum);
		}
		record Ligacao(double dice, int c, String a, String b) {}
		List<Ligacao> ligacoes = new ArrayList<>();
		cPar.forEach((ab, c) -> {
			String a = ab.substring(0, ab.indexOf('\u0000')), b = ab.substring(ab.indexOf('\u0000') + 1);
			if (cEn.get(a) >= 3) ligacoes.add(new Ligacao(2.0 * c / (cEn.get(a) + cPt.get(b)), c, a, b));
		});
		ligacoes.sort(Comparator.comparingDouble(Ligacao::dice).thenComparingInt(Ligacao::c).reversed()
				.thenComparing(Ligacao::a).thenComparing(Ligacao::b));
		Set<String> usados = new HashSet<>();
		for (Ligacao l : ligacoes) {
			if (l.dice() < 0.6) break;
			if (palavras.containsKey(l.a()) || usados.contains(l.b())) continue;
			palavras.put(l.a(), l.b());
			usados.add(l.b());
		}
		formas.forEach((r, f) -> formaPrincipal.put(r, f.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey()));

		// Moldes: "Polished Deepslate Stairs" = "Escadas de " + "Ardosiabissal Polida" -> "Escadas de {}".
		Map<String, Map<String, Integer>> mc = new HashMap<>();
		for (String t : listaNomes) {
			String[] w = t.split(" ");
			if (w.length < 2) continue;
			String a = String.join(" ", java.util.Arrays.copyOf(w, w.length - 1)).toLowerCase(Locale.ROOT);
			String pa = nomes.get(a), p = pares.get(t);
			if (pa == null) continue;
			int i = p.toLowerCase(Locale.ROOT).indexOf(pa.toLowerCase(Locale.ROOT));
			if (i < 0) continue;
			mc.computeIfAbsent(w[w.length - 1].toLowerCase(Locale.ROOT), x -> new HashMap<>())
					.merge(p.substring(0, i) + "{}" + p.substring(i + pa.length()), 1, Integer::sum);
		}
		mc.forEach((h, c) -> {
			Map.Entry<String, Integer> top = c.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
			int total = c.values().stream().mapToInt(Integer::intValue).sum();
			if (top.getValue() >= 3 && top.getValue() >= 0.8 * total) moldes.put(h, top.getKey());
		});
	}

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

	String resumo() {
		return nomes.size() + " nomes, " + palavras.size() + " palavras, " + moldes.size() + " moldes";
	}

	static List<String> palavrasEn(String t) {
		List<String> l = new ArrayList<>();
		Matcher m = PAL_EN.matcher(t);
		while (m.find()) l.add(m.group().toLowerCase(Locale.ROOT));
		return l;
	}

	static List<String> palavrasPt(String t) {
		List<String> l = new ArrayList<>();
		Matcher m = PAL_PT.matcher(t);
		while (m.find()) l.add(m.group().toLowerCase(Locale.ROOT));
		return l;
	}

	/** Junta gênero e número: descascado/descascada/descascados -> descascad. */
	static String raiz(String w) {
		w = w.toLowerCase(Locale.ROOT);
		if (w.endsWith("s") && w.length() > 3) w = w.substring(0, w.length() - 1);
		if ((w.endsWith("a") || w.endsWith("o")) && w.length() > 3) w = w.substring(0, w.length() - 1);
		return w;
	}

	/** T4: nome montado pelo molde, sem modelo. null se não houver molde ou o começo não for um nome conhecido. */
	String compor(String ingles) {
		String[] w = ingles.strip().split("\\s+");
		if (w.length < 2 || w.length > MAX_PALAVRAS_NOME) return null;
		String molde = moldes.get(w[w.length - 1].toLowerCase(Locale.ROOT));
		String a = nomes.get(String.join(" ", java.util.Arrays.copyOf(w, w.length - 1)).toLowerCase(Locale.ROOT));
		return molde != null && a != null ? molde.replace("{}", a) : null;
	}

	/** T2 + T3: escolhe a candidata e corrige termos que ficaram em inglês. */
	String aplicar(String ingles, List<String> candidatas) {
		String escolhida = escolher(ingles, candidatas);
		String corrigida = corrigir(ingles, escolhida);
		return corrigida != null ? corrigida : escolhida;
	}

	private List<String> esperados(String ingles) {
		List<String> r = new ArrayList<>();
		for (String w : new java.util.LinkedHashSet<>(palavrasEn(ingles))) {
			String b = palavras.get(w);
			if (b != null) r.add(w);
		}
		return r;
	}

	private boolean temTermo(String saida, String raizPt) {
		for (String w : palavrasPt(saida)) if (raiz(w).equals(raizPt)) return true;
		return false;
	}

	/** A tradução usa todos os termos oficiais que o texto em inglês pede? */
	boolean respeitaTermos(String ingles, String traducao) {
		for (String a : esperados(ingles)) if (!temTermo(traducao, palavras.get(a))) return false;
		return true;
	}

	/** T2: a candidata que mais usa termos oficiais; empate fica com a preferida do modelo (a primeira). */
	String escolher(String ingles, List<String> candidatas) {
		List<String> esp = esperados(ingles);
		String melhor = candidatas.get(0);
		int max = -1;
		for (String c : candidatas) {
			int n = 0;
			for (String a : esp) if (temTermo(c, palavras.get(a))) n++;
			if (n > max) { max = n; melhor = c; }
		}
		return melhor;
	}

	/**
	 * T3: termo do glossário que ficou em inglês na tradução vira o oficial (nomes completos primeiro).
	 * Devolve null (não mexe) se um termo trocado ficaria colado em outra palavra vinda do inglês:
	 * isso é sinal de frase em ordem inglesa ("Obsessor Gerador Ovo").
	 */
	String corrigir(String ingles, String saida) {
		List<String> trocas = new ArrayList<>();
		String s = saida;
		// Nomes completos: todas as sequências de até 6 palavras do original, das mais longas para as mais curtas.
		List<String> w = palavrasEn(ingles);
		for (int n = Math.min(MAX_PALAVRAS_NOME, w.size()); n >= 1; n--) {
			for (int i = 0; i + n <= w.size(); i++) {
				String frase = String.join(" ", w.subList(i, i + n));
				String pt = nomes.get(frase);
				if (pt != null) s = trocar(s, frase, pt, trocas);
			}
		}
		for (String a : esperados(ingles)) {
			String b = palavras.get(a);
			if (!temTermo(s, b)) s = trocar(s, a, formaPrincipal.get(b), trocas);
		}
		if (trocas.isEmpty()) return saida;

		Set<String> inglesSrc = new HashSet<>(w);
		List<String> toks = new ArrayList<>();
		Matcher m = Pattern.compile("\u0000\\d+\u0000|\\S+").matcher(s);
		while (m.find()) toks.add(m.group());
		for (int i = 0; i < toks.size(); i++) {
			if (!toks.get(i).startsWith("\u0000")) continue;
			for (int j : new int[]{i - 1, i + 1}) {
				if (j < 0 || j >= toks.size()) continue;
				String viz = toks.get(j).replaceAll("[^\\p{L}\\p{N}_\u0000]", "").toLowerCase(Locale.ROOT);
				if (toks.get(j).startsWith("\u0000") || (inglesSrc.contains(viz) && !STOP_PT.contains(viz))) return null;
			}
		}
		for (int i = 0; i < trocas.size(); i++) s = s.replace("\u0000" + i + "\u0000", trocas.get(i));
		return s;
	}

	/** Troca o termo em inglês (se estiver na saída) por um marcador; guarda o português copiando a caixa da 1ª letra. */
	private static String trocar(String s, String termoEn, String pt, List<String> trocas) {
		Pattern p = Pattern.compile("\\b" + String.join("\\s+", java.util.Arrays.stream(termoEn.split(" ")).map(Pattern::quote).toList()) + "\\b",
				Pattern.CASE_INSENSITIVE);
		Matcher m = p.matcher(s);
		if (!m.find()) return s;
		String primeira = pt.substring(0, 1);
		primeira = Character.isUpperCase(m.group().charAt(0)) ? primeira.toUpperCase(Locale.ROOT) : primeira.toLowerCase(Locale.ROOT);
		trocas.add(primeira + pt.substring(1));
		return m.replaceAll(Matcher.quoteReplacement("\u0000" + (trocas.size() - 1) + "\u0000"));
	}
}

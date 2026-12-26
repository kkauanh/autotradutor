// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Proteção dos marcadores de formato (%s, %1$s, %d, %%), códigos de cor/estilo (§a, §l...), quebras de linha e,
 * para as missões do FTB Quests (e mods que usam o mesmo estilo): códigos de cor com & (&7, &e...), o "&" escapado
 * (\&), trechos entre chaves ({image:...}, {@pagebreak}, {damage}) e links.
 * Antes de traduzir, cada marcador vira um token neutro; depois, o token volta a ser o marcador original.
 * Se a tradução perder, repetir ou inventar um token, restaurar() devolve null (melhor ficar em inglês).
 */
final class Marcadores {
	/**
	 * O mesmo formato que o Minecraft reconhece em textos traduzíveis, mais § e quebra de linha.
	 * "X0" que já venha no texto do mod também é protegido (senão se confundiria com os nossos tokens).
	 * Links: o endereço inteiro, até o próximo espaço.
	 * Chaves: qualquer trecho {...} numa linha só, sem chaves dentro ({0}, {damage}, {image:...}, {@pagebreak}).
	 * &: só com o código em minúscula (&7, &e, &r), que é como as missões usam; "Friends&Foes" e "Rock & Roll" são
	 * texto. "\&" é o "&" de verdade do FTB Quests.
	 */
	static final Pattern MARCADOR = Pattern.compile("https?://\\S+|%(?:\\d+\\$)?[A-Za-z%]|§[0-9a-fk-orA-FK-OR]|&[0-9a-fk-or]|\\\\&"
			+ "|\\R|\\{[^{}\\r\\n]*}|(?<![\\p{L}\\p{N}])X\\d+(?![\\p{L}\\p{N}])");
	private static final Pattern LETRA = Pattern.compile("\\p{L}");

	/** @param cola para cada marcador: {grudado no que vem antes, grudado no que vem depois} no original. */
	record Protegido(String texto, List<String> marcas, List<boolean[]> cola) {}

	static String token(int i) {
		return "X" + i; // medido no original: preservou 86 de 86 marcadores ("{0}" se saiu pior)
	}

	private static Pattern tokenRegex() {
		// Sem exigir separação antes: o modelo às vezes gruda o token na palavra ("umX0").
		return Pattern.compile("X\\s?(\\d+)(?![\\p{N}])");
	}

	/** Tem alguma letra fora dos marcadores? ("%s: %s" não tem nada a traduzir.) */
	static boolean temLetras(String s) {
		return LETRA.matcher(MARCADOR.matcher(s).replaceAll(" ")).find();
	}

	static Protegido proteger(String s) {
		List<String> marcas = new ArrayList<>();
		List<boolean[]> cola = new ArrayList<>();
		StringBuilder sb = new StringBuilder();
		Matcher m = MARCADOR.matcher(s);
		int fim = 0;
		while (m.find()) {
			sb.append(s, fim, m.start());
			boolean antes = m.start() > 0 && !Character.isWhitespace(s.charAt(m.start() - 1));
			boolean depois = m.end() < s.length() && !Character.isWhitespace(s.charAt(m.end()));
			boolean quebra = m.group().matches("\\R");
			// Token separado por espaços para o tokenizador não grudá-lo numa palavra.
			if (antes && !quebra) sb.append(' ');
			sb.append(token(marcas.size()));
			if (depois && !quebra) sb.append(' ');
			if (quebra) sb.append(' ');
			marcas.add(m.group());
			cola.add(new boolean[]{antes || quebra, depois || quebra});
			fim = m.end();
		}
		sb.append(s.substring(fim));
		return new Protegido(sb.toString(), marcas, cola);
	}

	/** Recoloca os marcadores. null se algum token sumiu, repetiu ou não existe. */
	static String restaurar(String traducao, Protegido p) {
		if (p.marcas().isEmpty()) return tokenRegex().matcher(traducao).find() ? null : traducao;
		int n = p.marcas().size();
		int[] vistos = new int[n];
		Matcher m = tokenRegex().matcher(traducao);
		StringBuilder sb = new StringBuilder();
		int fim = 0;
		while (m.find()) {
			int i;
			try {
				i = Integer.parseInt(m.group(1));
			} catch (NumberFormatException e) {
				return null;
			}
			if (i >= n || vistos[i]++ > 0) return null;
			String antes = traducao.substring(fim, m.start());
			if (p.cola().get(i)[0]) antes = antes.stripTrailing();
			sb.append(antes).append(p.marcas().get(i));
			fim = m.end();
			if (p.cola().get(i)[1]) {
				while (fim < traducao.length() && traducao.charAt(fim) == ' ') fim++;
			}
		}
		for (int v : vistos) if (v != 1) return null;
		sb.append(traducao.substring(fim));
		return sb.toString();
	}

	/** Mesmos marcadores (com repetição), em qualquer ordem? Usado pela revisão online. */
	static boolean mesmosMarcadores(String a, String b) {
		return lista(a).equals(lista(b));
	}

	private static List<String> lista(String s) {
		List<String> l = new ArrayList<>();
		Matcher m = MARCADOR.matcher(s);
		while (m.find()) l.add(m.group().matches("\\R") ? "\n" : m.group());
		l.sort(null);
		return l;
	}
}

// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import java.util.regex.Pattern;

/**
 * Regras para os textos das missões do FTB Quests (título, subtítulo e cada linha da descrição).
 * Os marcadores próprios das missões (&7, \&, {image:...}, {@pagebreak}, links) ficam no Marcadores, que é o mesmo
 * sistema X0/X1 dos textos dos mods.
 */
public final class Missoes {
	/** Linha que é um texto do Minecraft em JSON: ["", {"text": ...}] ou {"text": ..., "clickEvent": ...}. */
	private static final Pattern JSON = Pattern.compile("(?s)^[\\[{].*[\\]}]$");
	private static final Pattern CAMPO_DE_TEXTO = Pattern.compile("\"(?:text|translate|keybind|score|selector|nbt)\"\\s*:");

	private Missoes() {}

	/** Linha inteira em JSON: nesta versão fica em inglês (traduzir só os "text" de dentro fica para depois). */
	public static boolean linhaJson(String s) {
		String t = s.strip();
		return JSON.matcher(t).matches() && CAMPO_DE_TEXTO.matcher(t).find();
	}

	/** Vale mandar para o tradutor? (Linhas só de marcadores, como {@pagebreak} ou {image:...}, ficam como estão.) */
	public static boolean traduzivel(String s) {
		return s != null && !linhaJson(s) && Marcadores.temLetras(s);
	}

	/** Os mesmos marcadores (&7, %s, {image:...}...) nos dois textos? (Para os testes da cola.) */
	public static boolean mesmosMarcadores(String a, String b) {
		return Marcadores.mesmosMarcadores(a, b);
	}
}

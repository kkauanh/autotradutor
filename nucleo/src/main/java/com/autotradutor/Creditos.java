// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

/**
 * Crédito do autor, crédito do modelo e links de apoio, num lugar só (iguais em todas as versões do mod).
 * O crédito do autor precisa ficar visível na tela do AutoTradutor: é o termo adicional da licença (NOTICE.md).
 */
public final class Creditos {
	public static final String AUTOR = "Kauan (kkauanh)";
	public static final String CREDITO = "AutoTradutor, por " + AUTOR;
	public static final String MODELO = "Modelo OPUS-MT (Helsinki-NLP), CC-BY 4.0";
	public static final String SITE = "https://github.com/kkauanh/autotradutor";
	public static final String KOFI = "https://ko-fi.com/kkauanh";
	/** Chave Pix aleatória do autor (pública: é para receber doações). */
	public static final String PIX = "50f3d58e-ee35-4d1a-ba60-c8587b1726a5";

	/** A linha de crédito que aparece uma vez no log do jogo, ao iniciar. */
	public static String linhaDoLog() {
		return CREDITO + " · modelo OPUS-MT (Helsinki-NLP, CC-BY-4.0) · apoie: " + KOFI;
	}

	private Creditos() {
	}
}

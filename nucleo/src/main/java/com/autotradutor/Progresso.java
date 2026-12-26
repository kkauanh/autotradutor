// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

/**
 * Progresso da tradução em segundo plano, para o indicador na tela.
 * A thread do tradutor escreve; a thread do jogo lê. Um único objeto imutável trocado de uma vez (volatile).
 */
final class Progresso {
	/** Por quanto tempo "Tradução concluída" fica na tela. */
	static final long MOSTRAR_CONCLUSAO_MS = 5000;

	private record Estado(int total, int feitos, long concluidoEm) {}

	private static volatile Estado estado = null;

	/** Antes de baixar/abrir o modelo: mostra "preparando". */
	static void iniciar(int total) {
		estado = new Estado(total, -1, 0);
	}

	static void avancar(int feitos) {
		Estado e = estado;
		if (e != null) estado = new Estado(e.total, feitos, 0);
	}

	static void concluir(long agora) {
		Estado e = estado;
		if (e != null) estado = new Estado(e.total, e.total, agora);
	}

	/** Erro ou trabalho cancelado: some na hora. */
	static void parar() {
		estado = null;
	}

	/** Texto do indicador, ou null quando não há nada a mostrar. */
	static String texto(long agora) {
		Estado e = estado;
		if (e == null) return null;
		if (e.concluidoEm > 0) return agora - e.concluidoEm < MOSTRAR_CONCLUSAO_MS ? "AutoTradutor: tradução concluída" : null;
		if (e.feitos < 0) return "AutoTradutor: preparando o tradutor...";
		return "AutoTradutor: traduzindo " + e.feitos + "/" + e.total + " (" + e.feitos * 100 / Math.max(1, e.total) + "%)";
	}

	/** De 0 a 1, para a barrinha. */
	static double fracao() {
		Estado e = estado;
		if (e == null || e.feitos < 0) return 0;
		return Math.min(1, (double) e.feitos / Math.max(1, e.total));
	}
}

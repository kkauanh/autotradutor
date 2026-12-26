// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import java.util.List;
import java.util.function.BooleanSupplier;

/** O modelo de tradução visto pelo motor (o Tradutor de verdade, ou um falso nos testes). Pode ser usado por várias threads ao mesmo tempo. */
interface Modelo extends AutoCloseable {
	/**
	 * As candidatas de cada texto (já protegido pelos Marcadores), melhor primeiro.
	 * @param cancelar conferido com frequência; se ficar true, desiste e lança Cancelado (o texto volta para a fila).
	 */
	List<List<String>> traduzirLote(List<String> textos, BooleanSupplier cancelar) throws Exception;

	/** Quantos textos o motor deve mandar por chamada (1 = um por vez). */
	default int textosPorChamada() {
		return 1;
	}

	@Override
	void close();

	/** A tradução foi interrompida no meio (troca de velocidade ou idioma recarregado). */
	final class Cancelado extends RuntimeException {
		Cancelado() {
			super("tradução cancelada", null, false, false);
		}
	}
}

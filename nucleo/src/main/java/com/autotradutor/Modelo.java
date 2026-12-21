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

	@Override
	void close();

	/** A tradução foi interrompida no meio (troca de velocidade ou idioma recarregado). */
	final class Cancelado extends RuntimeException {
		Cancelado() {
			super("tradução cancelada", null, false, false);
		}
	}
}

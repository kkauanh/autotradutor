// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProgressoTest {
	@org.junit.jupiter.api.BeforeEach
	@AfterEach
	void limpar() {
		Progresso.parar();
	}

	@Test
	void ciclo() {
		assertNull(Progresso.texto(0));
		Progresso.iniciar(264);
		assertEquals("AutoTradutor: preparando o tradutor...", Progresso.texto(0));
		assertEquals(0, Progresso.fracao());
		Progresso.avancar(150);
		assertEquals("AutoTradutor: traduzindo 150/264 (56%)", Progresso.texto(0));
		assertEquals(150.0 / 264, Progresso.fracao(), 1e-9);
		Progresso.concluir(1000);
		assertEquals("AutoTradutor: tradução concluída", Progresso.texto(1000 + Progresso.MOSTRAR_CONCLUSAO_MS - 1));
		assertNull(Progresso.texto(1000 + Progresso.MOSTRAR_CONCLUSAO_MS));
	}

	@Test
	void pararSomeNaHora() {
		Progresso.iniciar(10);
		Progresso.avancar(3);
		Progresso.parar();
		assertNull(Progresso.texto(0));
		Progresso.avancar(4); // depois de parar, avançar não ressuscita
		assertNull(Progresso.texto(0));
	}
}

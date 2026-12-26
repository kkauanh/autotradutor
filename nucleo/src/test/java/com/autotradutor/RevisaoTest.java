// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RevisaoTest {
	final Glossario gl = new Glossario(GlossarioTest.EN, GlossarioTest.PT);

	static MyMemory.Resposta resp(String topo, MyMemory.Match... m) {
		return new MyMemory.Resposta(topo, List.of(m));
	}

	static MyMemory.Match humana(String t) {
		return new MyMemory.Match(t, "Usuario");
	}

	static MyMemory.Match mt(String t) {
		return new MyMemory.Match(t, "MT!");
	}

	@Test
	void concordaDivergeOuSemOpiniao() {
		assertEquals(Revisao.CONCORDOU, Revisao.avaliar("Open the door", "Abra a porta", resp("abra a porta."), gl).estado());
		Revisao.Resultado r = Revisao.avaliar("Carved Pumpkins", "Pumpkins esculpidos", resp("Abóboras esculpidas"), gl);
		assertEquals(Revisao.DIVERGENTE, r.estado());
		assertEquals("Abóboras esculpidas", r.mymemory());
		assertEquals(Revisao.SEM_OPINIAO, Revisao.avaliar("Wrench", "Chave", resp("Wrench"), gl).estado());
	}

	@Test
	void trocaSoNoCasoSeguro() {
		// Modelo copiou o inglês + memória humana e MT concordam + marcadores + termos: troca.
		assertEquals(Revisao.TROCADA, Revisao.avaliar("Hello %s", "Hello %s",
				resp("Olá %s", humana("Olá %s"), mt("olá %s")), gl).estado());
		// Não copiou o inglês: só marca.
		assertEquals(Revisao.DIVERGENTE, Revisao.avaliar("Hello %s", "Oi %s",
				resp("Olá %s", humana("Olá %s"), mt("Olá %s")), gl).estado());
		// Só uma fonte: marca.
		assertNull(Revisao.casoSeguro("Hello %s", "Hello %s", resp("Olá %s", mt("Olá %s")), gl));
		// Fontes discordam.
		assertNull(Revisao.casoSeguro("Hello %s", "Hello %s", resp("Olá %s", humana("Oi %s"), mt("Olá %s")), gl));
		// Perdeu marcador.
		assertNull(Revisao.casoSeguro("Hello %s", "Hello %s", resp("Olá", humana("Olá"), mt("Olá")), gl));
		// Termo oficial desrespeitado (Copper -> Cobre).
		assertNull(Revisao.casoSeguro("Copper Gear", "Copper Gear", resp("Engrenagem de Cobra", humana("Engrenagem de Cobra"), mt("Engrenagem de Cobra")), gl));
		assertEquals("Engrenagem de Cobre", Revisao.casoSeguro("Copper Gear", "Copper Gear",
				resp("Engrenagem de Cobre", humana("Engrenagem de Cobre"), mt("Engrenagem de Cobre")), gl));
	}

	@Test
	void desescaparEntidadesDoMyMemory() {
		assertEquals("It's \"ok\" & <b>", MyMemory.desescapar(" It&#39;s &quot;ok&quot; &amp; &lt;b&gt; "));
	}
}

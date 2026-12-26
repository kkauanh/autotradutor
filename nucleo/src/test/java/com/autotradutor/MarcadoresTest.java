// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Marcadores das missões do FTB Quests (&7, \&, {...}, links), sem precisar do modelo. */
class MarcadoresTest {
	@Test
	void codigosDeCorComE() {
		Marcadores.Protegido p = Marcadores.proteger("&7Many artifacts &ecan&r be used");
		assertEquals(List.of("&7", "&e", "&r"), p.marcas());
		assertEquals("X0 Many artifacts X1 can X2 be used", p.texto());
		assertEquals("&7Muitos artefatos &epodem&r ser usados", Marcadores.restaurar("X0 Muitos artefatos X1 podem X2 ser usados", p));
		assertNull(Marcadores.restaurar("Muitos artefatos X1 podem X2 ser usados", p), "perdeu o &7: fica em inglês");
	}

	@Test
	void eComercialEscapadoDoFtb() {
		Marcadores.Protegido p = Marcadores.proteger("&6Combat \\& Gear");
		assertEquals(List.of("&6", "\\&"), p.marcas());
		assertEquals("&6Combate \\& Equipamento", Marcadores.restaurar("X0 Combate X1 Equipamento", p));
	}

	@Test
	void eComercialDeVerdadeNaoEMarcador() {
		for (String s : List.of("Rock & Roll", "Friends&Foes", "Salt & Pepper")) {
			assertTrue(Marcadores.proteger(s).marcas().isEmpty(), s);
		}
	}

	@Test
	void chaves() {
		Marcadores.Protegido p = Marcadores.proteger("Deal {damage} damage to {target} ({0} times)");
		assertEquals(List.of("{damage}", "{target}", "{0}"), p.marcas());
		assertEquals("Causa {damage} de dano em {target} ({0} vezes)", Marcadores.restaurar("Causa X0 de dano em X1 ( X2 vezes)", p));
		assertFalse(Marcadores.temLetras("{@pagebreak}"));
		assertFalse(Marcadores.temLetras("{image:ftbquests:textures/quests/boss.png width:100 height:50 align:center}"));
		assertFalse(Marcadores.temLetras("&7{image:examplemod:textures/a.png}&r"));
	}

	@Test
	void links() {
		Marcadores.Protegido p = Marcadores.proteger("See https://wiki.example.com/Page_1?x=2 for more");
		assertEquals(List.of("https://wiki.example.com/Page_1?x=2"), p.marcas());
		assertEquals("Veja https://wiki.example.com/Page_1?x=2 para mais", Marcadores.restaurar("Veja X0 para mais", p));
	}

	@Test
	void mesmosMarcadoresComOsNovos() {
		assertTrue(Marcadores.mesmosMarcadores("&7Kill {boss}&r", "&7Mate {boss}&r"));
		assertFalse(Marcadores.mesmosMarcadores("&7Kill {boss}&r", "&7Mate o chefe&r"));
	}

	@Test
	void linhasJsonDasMissoes() {
		assertTrue(Missoes.linhaJson("[\"\", {\"text\":\"Click here\",\"clickEvent\":{\"action\":\"open_url\",\"value\":\"https://x.com\"}}]"));
		assertTrue(Missoes.linhaJson(" {\"text\": \"Hi\", \"color\": \"gold\"} "));
		assertFalse(Missoes.linhaJson("[Optional] Kill the boss"));
		assertFalse(Missoes.linhaJson("[Optional]"));
		assertFalse(Missoes.linhaJson("{image:ftbquests:textures/a.png}"));
		assertFalse(Missoes.traduzivel("[\"\", {\"text\":\"Click here\"}]"));
		assertFalse(Missoes.traduzivel("{@pagebreak}"));
		assertFalse(Missoes.traduzivel(""));
		assertTrue(Missoes.traduzivel("&7Defeat the &eWither&r"));
	}
}

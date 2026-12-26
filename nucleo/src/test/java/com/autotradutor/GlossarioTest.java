// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GlossarioTest {
	static final Map<String, String> EN = new HashMap<>(), PT = new HashMap<>();

	static void par(String chave, String en, String pt) {
		EN.put(chave, en);
		PT.put(chave, pt);
	}

	static {
		// Traduções oficiais reais do Minecraft.
		par("block.minecraft.stone", "Stone", "Pedra");
		par("block.minecraft.cobblestone", "Cobblestone", "Pedregulho");
		par("block.minecraft.granite", "Granite", "Granito");
		par("block.minecraft.polished_granite", "Polished Granite", "Granito Polido");
		par("block.minecraft.stone_stairs", "Stone Stairs", "Escadas de Pedra");
		par("block.minecraft.cobblestone_stairs", "Cobblestone Stairs", "Escadas de Pedregulho");
		par("block.minecraft.granite_stairs", "Granite Stairs", "Escadas de Granito");
		par("block.minecraft.copper_block", "Block of Copper", "Bloco de Cobre");
		par("block.minecraft.copper_bars", "Copper Bars", "Barras de Cobre");
		par("block.minecraft.copper_door", "Copper Door", "Porta de Cobre");
		par("block.minecraft.cut_copper", "Cut Copper", "Cobre Cortado");
		par("item.minecraft.minecart", "Minecart", "Carrinho de Mina");
		par("gui.ok", "Done", "Concluído"); // não é nome: fica fora do glossário de nomes
	}

	final Glossario g = new Glossario(EN, PT);

	@Test
	void t4Moldes() {
		assertEquals("Escadas de Granito Polido", g.compor("Polished Granite Stairs"));
		assertNull(g.compor("Polished Andesite Stairs")); // começo desconhecido
		assertNull(g.compor("Granite Lamp"));             // sem molde para "Lamp"
		assertNull(g.compor("Granite"));                  // uma palavra só
	}

	@Test
	void t2EscolheACandidataComTermoOficial() {
		assertEquals("Porta de Cobre reforçada", g.escolher("Reinforced Copper Door",
				List.of("Porta de Copper reforçada", "Porta de Cobre reforçada")));
		// Sem termos do glossário: fica a preferida do modelo.
		assertEquals("Olá", g.escolher("Hello", List.of("Olá", "Oi")));
	}

	@Test
	void t3TrocaTermoQueFicouEmInglesCopiandoACaixa() {
		assertEquals("Coloque o Cobre aqui", g.corrigir("Place the Copper here", "Coloque o Copper aqui"));
		assertEquals("Monte no carrinho de Mina agora", g.corrigir("Ride the minecart now", "Monte no minecart agora"));
		assertEquals("Monte no Carrinho de Mina agora", g.corrigir("Ride the Minecart now", "Monte no Minecart agora"));
		// Nada a trocar: devolve igual.
		assertEquals("Tudo certo", g.corrigir("All good", "Tudo certo"));
	}

	@Test
	void t3TravaOrdemInglesa() {
		// "Copper" colado em "Golem" (palavra vinda do inglês): seria "Cobre Golem Estátua". Não mexe.
		assertNull(g.corrigir("Copper Golem Statue", "Copper Golem Estátua"));
		// aplicar() cai para a candidata escolhida sem correção.
		assertEquals("Copper Golem Estátua", g.aplicar("Copper Golem Statue", List.of("Copper Golem Estátua")));
	}

	@Test
	void cacheAntigoViraBackupESeraRefeito(@TempDir Path dir) throws Exception {
		Path arq = dir.resolve("cache-pt.json");
		Files.writeString(arq, "{\"versao\": 1, \"traducoes\": {\"abc\": \"velho\"}}");
		Cache c = new Cache(arq);
		assertEquals(0, c.tamanho());
		assertTrue(Files.exists(dir.resolve("cache-pt.json.v1")));
		assertFalse(Files.exists(dir.resolve("cache-pt.json.corrompido")));
	}
}

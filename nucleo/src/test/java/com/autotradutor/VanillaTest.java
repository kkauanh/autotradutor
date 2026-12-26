// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class VanillaTest {
	// Pares no formato dos arquivos do Minecraft (chave -> texto), com traduções oficiais reais.
	static final Map<String, String> EN = Map.ofEntries(
			Map.entry("item.minecraft.mushroom_stew", "Mushroom Stew"),
			Map.entry("item.minecraft.fishing_rod", "Fishing Rod"),
			Map.entry("item.minecraft.bone", "Bone"),
			Map.entry("item.minecraft.torch", "Torch"),
			Map.entry("block.minecraft.gold_ore", "Gold Ore"),
			Map.entry("block.minecraft.waxed_copper_block", "Waxed Copper"),
			Map.entry("block.minecraft.lightning_rod", "Lightning Rod"),
			Map.entry("gui.use", "Use"),
			Map.entry("a.chain", "Chain"), Map.entry("b.chain", "Chain"),
			Map.entry("p1", "Previous Page"), Map.entry("p2", "Previous Page"), Map.entry("p3", "Previous Page"));
	static final Map<String, String> PT = Map.ofEntries(
			Map.entry("item.minecraft.mushroom_stew", "Ensopado de Cogumelos"),
			Map.entry("item.minecraft.fishing_rod", "Vara de Pescar"),
			Map.entry("item.minecraft.bone", "Osso"),
			Map.entry("item.minecraft.torch", "Tocha"),
			Map.entry("block.minecraft.gold_ore", "Minério de Ouro"),
			Map.entry("block.minecraft.waxed_copper_block", "Cobre Encerado"),
			Map.entry("block.minecraft.lightning_rod", "Para-Raios"),
			Map.entry("gui.use", "Usar"),
			Map.entry("a.chain", "Corrente"), Map.entry("b.chain", "Em cadeia"),
			Map.entry("p1", "Voltar"), Map.entry("p2", "Anterior"), Map.entry("p3", "Anterior"));

	final Vanilla v = new Vanilla(EN, PT);

	@Test
	void exatoEMaiusculas() {
		assertEquals("Ensopado de Cogumelos", v.traduzir("Mushroom Stew"));
		assertEquals("Ensopado de Cogumelos", v.traduzir("mushroom stew"));
		assertEquals("Anterior", v.traduzir("Previous Page")); // mais frequente vence
		assertNull(v.traduzir("Chain"));                       // empate: ambíguo, vai para o modelo
		assertNull(v.traduzir("Something else"));
	}

	@Test
	void pluralSeguro() {
		assertEquals("Varas de Pescar", v.traduzir("Fishing Rods"));
		assertEquals("Ossos", v.traduzir("Bones"));
		assertEquals("Tochas", v.traduzir("Torches"));
		assertEquals("Minérios de Ouro", v.traduzir("Gold Ores"));
	}

	@Test
	void pluralNaDuvidaFicaParaOModelo() {
		assertNull(v.traduzir("Waxed Coppers"));   // adjetivo: "Cobres Encerados" exigiria concordância
		assertNull(v.traduzir("Lightning Rods"));  // hífen
		assertNull(v.traduzir("Uses"));            // "Use" não é nome de item: "Usares" estaria errado
	}

	@Test
	void pluralDePalavras() {
		assertEquals("Itens", Vanilla.pluralPalavra("Item"));
		assertEquals("Metais", Vanilla.pluralPalavra("Metal"));
		assertEquals("Faróis", Vanilla.pluralPalavra("Farol"));
		assertEquals("Mineradores", Vanilla.pluralPalavra("Minerador"));
		assertEquals("MAÇÃS", Vanilla.pluralPalavra("MAÇÃ"));
		assertNull(Vanilla.pluralPalavra("Limão"));
		assertNull(Vanilla.pluralPalavra("Papel"));
		assertNull(Vanilla.pluralPalavra("Lápis"));
		assertNull(Vanilla.pluralPalavra("Pescar"));
	}
}

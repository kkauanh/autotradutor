// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlanoTest {
	static final Map<String, String> EN = Map.of(
			"mod.a", "Wrenches", "mod.b", "Wrenches", "mod.c", "Fishing Rod", "mod.d", "Hello %s",
			"mod.e", "Already Done", "mod.f", "%s: %s", "mod.g", "Rejected", "mod.h", "Override Me");
	static final Map<String, String> PT = Map.of("mod.e", "Já Feito", "mod.h", "Tradução do Mod");
	static final Map<String, String> VANILLA = Map.of("Fishing Rod", "Vara de Pescar");
	static final Map<String, String> CACHE = Map.of("Hello %s", "Olá %s", "Rejected", "");

	@Test
	void prioridades() {
		Map<String, String> ov = Map.of("Wrenches", "Chaves Inglesas", "mod.h", "Por Chave");
		Plano p = Plano.montar(EN, PT, ov, VANILLA::get, CACHE::get);
		assertEquals("Chaves Inglesas", p.traduzidas().get("mod.a")); // override por texto vale para as duas chaves
		assertEquals("Chaves Inglesas", p.traduzidas().get("mod.b"));
		assertEquals("Por Chave", p.traduzidas().get("mod.h"));        // override por chave passa por cima do pt_br do mod
		assertEquals("Vara de Pescar", p.traduzidas().get("mod.c"));
		assertEquals("Olá %s", p.traduzidas().get("mod.d"));
		assertFalse(p.traduzidas().containsKey("mod.e"));               // já tem pt_br: não mexe
		assertFalse(p.traduzidas().containsKey("mod.f"));               // sem letras
		assertFalse(p.traduzidas().containsKey("mod.g"));               // rejeitada antes: fica em inglês
		assertEquals(3, p.porOverride());
		assertEquals(1, p.porVanilla());
		assertEquals(1, p.porCache());
		assertEquals(Map.of("Hello %s", "Olá %s"), p.doModelo());
		assertTrue(p.pendentes().isEmpty());
	}

	@Test
	void overridePorTextoNaoPassaPorCimaDoPtDoMod() {
		Plano p = Plano.montar(EN, PT, Map.of("Already Done", "Outro"), VANILLA::get, CACHE::get);
		assertFalse(p.traduzidas().containsKey("mod.e"));
	}

	@Test
	void pendentesAgrupamChavesPeloTexto() {
		Plano p = Plano.montar(EN, PT, Map.of(), x -> null, x -> null);
		assertEquals(List.of("mod.a", "mod.b"), p.pendentes().get("Wrenches").stream().sorted().toList());
		assertEquals(4, p.pendentes().size()); // Wrenches, Fishing Rod, Hello %s, Rejected ("Override Me" tem pt_br do mod)
	}

	@Test
	void overridesCriaExemploEToleraErro(@TempDir Path dir) throws Exception {
		Path arq = dir.resolve("overrides.json");
		assertEquals("Chaves Inglesas", Plano.carregarOverrides(arq).get("Wrenches"));
		assertTrue(Files.exists(arq));
		Files.writeString(arq, "{quebrado");
		assertEquals(Map.of(), Plano.carregarOverrides(arq));
		assertEquals("{quebrado", Files.readString(arq));
	}
}

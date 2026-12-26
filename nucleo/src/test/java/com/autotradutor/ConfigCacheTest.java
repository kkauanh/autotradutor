// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ConfigCacheTest {
	@TempDir
	Path dir;

	@Test
	void configCriaPadraoEPreencheCamposFaltando() throws Exception {
		Path arq = dir.resolve("sub/config.json");
		assertTrue(Config.carregar(arq).ativo);
		assertTrue(Files.exists(arq));

		Files.writeString(arq, "{\"ativo\": false}");
		Config c = Config.carregar(arq);
		assertFalse(c.ativo);
		assertEquals("pt", c.idiomaDestino);

		Files.writeString(arq, "{lixo");
		assertEquals("pt", Config.carregar(arq).idiomaDestino);
		assertEquals("{lixo", Files.readString(arq)); // config ruim não é sobrescrita
	}

	@Test
	void cacheGravaELeDeVolta() {
		Path arq = dir.resolve("cache-pt.json");
		Cache c = new Cache(arq);
		c.put("Hello %s §aWorld", "Olá %s §aMundo");
		c.salvar();

		Cache lido = new Cache(arq);
		assertEquals(1, lido.tamanho());
		assertEquals("Olá %s §aMundo", lido.get("Hello %s §aWorld"));
		assertNull(lido.get("Nunca visto"));
	}

	@Test
	void cacheCorrompidoViraBackupEComecaVazio() throws Exception {
		Path arq = dir.resolve("cache-pt.json");
		Files.writeString(arq, "{lixo");
		Cache c = new Cache(arq);
		assertEquals(0, c.tamanho());
		assertEquals("{lixo", Files.readString(dir.resolve("cache-pt.json.corrompido")));

		c.put("a", "b");
		c.salvar();
		assertEquals("b", new Cache(arq).get("a"));
	}
}

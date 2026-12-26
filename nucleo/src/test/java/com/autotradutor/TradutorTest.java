// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Marcadores (sem modelo) e o tradutor de verdade. Os testes com o modelo só rodam se ele estiver no disco:
 * -Dautotradutor.modelo=PASTA, ou a cópia de fabric-1.20.1/run-jar/config/autotradutor/modelo.
 */
class TradutorTest {
	static Tradutor tradutor;
	static final Glossario GLOSSARIO = new Glossario(GlossarioTest.EN, GlossarioTest.PT);

	@BeforeAll
	static void abrir() throws Exception {
		Path p = Path.of(System.getProperty("autotradutor.modelo", "../fabric-1.20.1/run-jar/config/autotradutor/modelo"));
		if (Tradutor.modeloCompleto(p)) tradutor = Tradutor.abrir(p, "http://nao-baixar/", 4);
	}

	@AfterAll
	static void fechar() {
		if (tradutor != null) tradutor.close();
	}

	// ---------- Marcadores (sem modelo) ----------

	@Test
	void protegeERestaura() {
		Marcadores.Protegido p = Marcadores.proteger("Hello %s, you have %1$d §aemeralds§r!");
		assertEquals(List.of("%s", "%1$d", "§a", "§r"), p.marcas());
		assertFalse(p.texto().contains("%") || p.texto().contains("§"));
		// Ordem trocada é permitida; espaços que o token ganhou em volta do § colado são tirados.
		assertEquals("Olá %s, você tem %1$d §aesmeraldas§r!", Marcadores.restaurar("Olá X0, você tem X1 X2 esmeraldas X3!", p));
	}

	@Test
	void marcadorPerdidoRepetidoOuInventadoDevolveNull() {
		Marcadores.Protegido p = Marcadores.proteger("Speed: %s");
		assertNull(Marcadores.restaurar("Velocidade:", p));
		assertNull(Marcadores.restaurar("Velocidade: X0 X0", p));
		assertNull(Marcadores.restaurar("Velocidade: X0 X1", p));
		assertNull(Marcadores.restaurar("Olá X0", Marcadores.proteger("Hello")));
		assertEquals("Velocidade: %s", Marcadores.restaurar("Velocidade: X0", p));
	}

	@Test
	void textoQueJaTemXnOuChavesNaoColide() {
		Marcadores.Protegido p = Marcadores.proteger("Mark X1 and {0} on %s");
		assertEquals(List.of("X1", "{0}", "%s"), p.marcas());
		assertEquals("Marque X1 e {0} em %s", Marcadores.restaurar("Marque X0 e X1 em X2", p));
	}

	@Test
	void quebraDeLinhaEPorcentagem() {
		Marcadores.Protegido p = Marcadores.proteger("Line one\nLine two at 50%%");
		assertEquals("Linha um\nLinha dois a 50%%", Marcadores.restaurar("Linha um X0 Linha dois a 50 X1", p));
		assertEquals("Linha um\nLinha dois a 50%%", Marcadores.restaurar("Linha um X0 Linha dois a 50X1", p));
	}

	@Test
	void temLetras() {
		assertTrue(Marcadores.temLetras("Speed: %s"));
		assertFalse(Marcadores.temLetras("%s: %s"));
		assertFalse(Marcadores.temLetras("§a%d§r / 64"));
		assertTrue(Marcadores.mesmosMarcadores("%s de %s §a", "§a %s of %s"));
		assertFalse(Marcadores.mesmosMarcadores("%s de %s", "%s"));
	}

	// ---------- Tradutor de verdade ----------

	/** O tokenizador em Java dá os mesmos ids que o original (SentencePiece + vocab.json do Helsinki-NLP). */
	@Test
	void paridadeComOTokenizadorOriginal() throws Exception {
		assumeTrue(tradutor != null, "modelo não está no disco");
		String json = new String(TradutorTest.class.getResourceAsStream("/paridade-tokenizador.json").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
		int casos = 0;
		for (com.google.gson.JsonElement e : com.google.gson.JsonParser.parseString(json).getAsJsonArray()) {
			com.google.gson.JsonObject o = e.getAsJsonObject();
			int[] esperado = Config.GSON.fromJson(o.get("ids"), int[].class);
			assertArrayEquals(esperado, tradutor.tok.codificar(o.get("texto").getAsString()), o.get("texto").getAsString());
			casos++;
		}
		assertTrue(casos >= 20);
	}

	/**
	 * O beam de 4 encontra a resposta da busca gulosa entre as candidatas (com a normalização por tamanho ele pode
	 * preferir outra, e a mesma frase pode vir por tokens diferentes com pontuação um pouco diferente).
	 */
	@Test
	void beamNuncaPiorQueGuloso() throws Exception {
		assumeTrue(tradutor != null, "modelo não está no disco");
		for (String f : List.of("Hello world", "Open the door", "Range: X0 blocks", "Uses left: X0", "The quick brown fox jumps over the lazy dog.")) {
			List<Tradutor.Candidata> beam = tradutor.candidatas(f, Tradutor.BEAMS), guloso = tradutor.candidatas(f, 1);
			System.out.println(f + " | beam: " + beam + " | guloso: " + guloso);
			assertTrue(beam.stream().anyMatch(b -> b.texto().equals(guloso.get(0).texto())), f);
		}
	}

	@Test
	void traduzFrasesSimples() throws Exception {
		assumeTrue(tradutor != null, "modelo não está no disco");
		// (Curiosidade do modelo: para "Hello world" ele prefere copiar o inglês; a revisão online cobre esse caso.)
		List<String> c = tradutor.traduzir("Open the door");
		assertEquals("Abra a porta", c.get(0));
		// Sem ponto final no original: sem ponto na tradução.
		assertFalse(tradutor.traduzir("Open the door").get(0).endsWith("."));
	}

	/** Mede quantos marcadores sobrevivem em frases típicas de mods. */
	@Test
	void marcadoresSobrevivemAoModelo() throws Exception {
		assumeTrue(tradutor != null, "modelo não está no disco");
		List<String> frases = List.of(
				"Hello %s", "Speed: %s", "%s has been destroyed", "Energy: %s / %s FE", "§aEnabled", "§cDisabled§r",
				"Press %s to open the menu", "%1$s gave %2$s to %3$s", "Consumes %s mB of water per tick",
				"§7Shift-click to §eview§7 details", "Requires level %d", "Crafted by %s at %s",
				"Mining speed increased by %s%%", "Line one\nLine two", "Charge: §b%s§r / §b%s", "Hold %s for more info",
				"Range: %s blocks", "%s is too far away", "§lWarning:§r this will delete %s items",
				"Teleport to %s?", "Stored: %d items", "Click to toggle %s", "Amount: %s", "%s seconds remaining",
				"Upgrade %s to level %s", "§6Legendary", "Fuel: %s%%", "Found %s in %s", "Uses left: %d",
				"Damage: +%s");
		int total = 0, ok = 0, frasesOk = 0;
		for (String f : frases) {
			Marcadores.Protegido p = Marcadores.proteger(f);
			String r = Motor.traduzirUm(tradutor, GLOSSARIO, f);
			total += p.marcas().size();
			if (r != null) {
				ok += p.marcas().size();
				frasesOk++;
				assertTrue(Marcadores.mesmosMarcadores(f, r), f + " -> " + r);
			}
			System.out.println(f.replace("\n", "\\n") + "  ->  " + (r == null ? "(fica em inglês) " + tradutor.traduzir(p.texto()) : r.replace("\n", "\\n")));
		}
		System.out.printf("Marcadores preservados: %d de %d; frases traduzidas: %d de %d%n", ok, total, frasesOk, frases.size());
		assertTrue(frasesOk >= frases.size() * 0.9, "muitas frases ficaram em inglês: " + frasesOk);
	}

	/** Texto com vários parágrafos: traduz um de cada vez e mantém as quebras de linha exatamente como estavam. */
	@Test
	void variosParagrafos() throws Exception {
		assumeTrue(tradutor != null, "modelo não está no disco");
		String r = Motor.traduzirUm(tradutor, GLOSSARIO, "Open the door.\n\nClose the window.\n%s");
		System.out.println("parágrafos -> " + r.replace("\n", "\\n"));
		assertNotNull(r);
		String[] partes = r.split("\n", -1);
		assertEquals(4, partes.length);
		assertEquals("", partes[1]);
		assertEquals("%s", partes[3]);
		assertTrue(partes[0].toLowerCase().contains("porta"), partes[0]);
		assertTrue(partes[2].toLowerCase().contains("janela"), partes[2]);
	}

	/** Traduzir em lote dá o mesmo resultado que um texto por vez (o lote só junta as chamadas do modelo). */
	@Test
	void loteIgualAoIndividual() throws Exception {
		assumeTrue(tradutor != null, "modelo não está no disco");
		List<String> frases = List.of("Hello %s", "Speed: %s", "§aEnabled", "Press %s to open the menu", "Range: %s blocks",
				"Consumes %s mB of water per tick", "Line one\nLine two", "Open the door", "Upgrade %s to level %s",
				"The quick brown fox jumps over the lazy dog.", "Fuel: %s%%", "Copper Door", "§6Legendary");
		List<String> lote = Motor.traduzirLote(tradutor, GLOSSARIO, frases);
		int iguais = 0;
		for (int i = 0; i < frases.size(); i++) {
			String sozinho = Motor.traduzirUm(tradutor, GLOSSARIO, frases.get(i));
			if (java.util.Objects.equals(sozinho, lote.get(i))) iguais++;
			else System.out.println("DIFERENTE: " + frases.get(i) + " | sozinho: " + sozinho + " | lote: " + lote.get(i));
		}
		System.out.println("lote igual ao individual: " + iguais + " de " + frases.size());
		assertTrue(iguais >= frases.size() - 1, iguais + " de " + frases.size());
	}

	// ---------- Modo rápido (KV-cache) ----------

	static Path pastaModelo() {
		return Path.of(System.getProperty("autotradutor.modelo", "../fabric-1.20.1/run-jar/config/autotradutor/modelo"));
	}

	/** Com cruzado.onnx e decoder-kv.onnx na pasta, abre no modo rápido. */
	@Test
	void abreNoModoRapidoQuandoTemOsArquivos() {
		assumeTrue(tradutor != null && Tradutor.temRapido(pastaModelo()), "modelo rápido não está no disco");
		assertTrue(tradutor.rapido());
		assertEquals(Tradutor.TEXTOS_POR_CHAMADA_RAPIDO, tradutor.textosPorChamada());
	}

	/** Sem os arquivos novos e sem conseguir baixar (jar novo + Hugging Face antigo, ou sem internet): modo normal, sem erro. */
	@Test
	void semArquivosRapidosUsaOModoNormal(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception {
		Path p = pastaModelo();
		assumeTrue(Files.isRegularFile(p.resolve(Tradutor.DECODER_NORMAL)), "modelo normal não está no disco");
		for (String a : List.of("tokenizer.json", "encoder.onnx", Tradutor.DECODER_NORMAL)) {
			Files.createSymbolicLink(dir.resolve(a), p.toAbsolutePath().resolve(a));
		}
		try (Tradutor t = Tradutor.abrir(dir, "http://nao-baixar.invalid/", 2)) {
			assertFalse(t.rapido());
			assertEquals(1, t.textosPorChamada());
			assertFalse(Motor.traduzirUm(t, GLOSSARIO, "Open the door").isBlank());
		}
		assertFalse(Files.exists(dir.resolve("decoder-kv.onnx")) || Files.exists(dir.resolve("decoder-kv.onnx.part")));
	}

	/**
	 * Rápido x normal nas frases dos testes. Não exige 100%: o int8 calcula a escala de cada multiplicação pelo
	 * tamanho da entrada, que muda com o cache (a prova completa, com a lista, é gradlew :nucleo:paridadeKV).
	 * Serve para pegar defeito na busca com cache: um erro de reordenação do cache derruba quase tudo.
	 */
	@Test
	void rapidoConcordaComNormal() throws Exception {
		assumeTrue(tradutor != null && tradutor.rapido(), "modelo rápido não está no disco");
		List<String> frases = List.of("Hello %s", "Speed: %s", "§aEnabled", "Press %s to open the menu", "Range: %s blocks",
				"Consumes %s mB of water per tick", "Line one\nLine two", "Open the door", "Upgrade %s to level %s",
				"The quick brown fox jumps over the lazy dog.", "Fuel: %s%%", "Copper Door", "§6Legendary",
				"Right-click a block while sneaking to link the two machines together.",
				"This item can be placed in the offhand to light up the area around the player.");
		int iguais = 0;
		try (Tradutor normal = Tradutor.abrir(pastaModelo(), "http://nao-baixar/", 4, false)) {
			for (String f : frases) {
				String a = Motor.traduzirUm(normal, GLOSSARIO, f), b = Motor.traduzirUm(tradutor, GLOSSARIO, f);
				if (java.util.Objects.equals(a, b)) iguais++;
				else System.out.println("DIFERENTE: " + f + " | normal: " + a + " | rápido: " + b);
			}
		}
		System.out.println("rápido igual ao normal: " + iguais + " de " + frases.size());
		assertTrue(iguais >= frases.size() - 3, iguais + " de " + frases.size());
	}

	@Test
	void glossarioCorrigeTermoDoJogo() throws Exception {
		assumeTrue(tradutor != null, "modelo não está no disco");
		String r = Motor.traduzirUm(tradutor, GLOSSARIO, "Copper Door");
		System.out.println("Copper Door -> " + r);
		assertTrue(GLOSSARIO.respeitaTermos("Copper Door", r), r);
	}

	@Test
	void cacheGuardaRejeitadaComoVazio(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception {
		Cache c = new Cache(dir.resolve("cache-pt.json"));
		c.put("Ê", "");
		c.salvar();
		assertEquals("", new Cache(dir.resolve("cache-pt.json")).get("Ê"));
		assertTrue(Files.readString(dir.resolve("cache-pt.json")).contains("\"versao\": 2"));
		assertFalse(Files.readString(dir.resolve("cache-pt.json")).contains("Ê")); // chave é o hash, não o texto
		assertEquals(Map.of(), Map.of());
	}
}

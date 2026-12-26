// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** O motor com um modelo falso: velocidades, cancelamento, nenhum texto perdido ou repetido. */
class MotorTest {
	@TempDir
	Path dir;

	/** Modelo falso: "traduz" pondo "PT:" na frente; cada texto leva 'passos' passos de 'msPorPasso' ms. */
	static final class Falso implements Modelo {
		final int passos, msPorPasso;
		final Map<String, AtomicInteger> vezes = new ConcurrentHashMap<>();
		final AtomicInteger aoMesmoTempo = new AtomicInteger(), maxAoMesmoTempo = new AtomicInteger();
		final Set<String> cancelados = ConcurrentHashMap.newKeySet();
		/** Textos por chamada que o motor deve mandar (o Tradutor no modo rápido manda vários). */
		int porChamada = 1;
		final AtomicInteger maxPorChamada = new AtomicInteger();

		@Override
		public int textosPorChamada() {
			return porChamada;
		}

		Falso(int passos, int msPorPasso) {
			this.passos = passos;
			this.msPorPasso = msPorPasso;
		}

		@Override
		public List<List<String>> traduzirLote(List<String> textos, java.util.function.BooleanSupplier cancelar) throws Exception {
			maxAoMesmoTempo.accumulateAndGet(aoMesmoTempo.incrementAndGet(), Math::max);
			maxPorChamada.accumulateAndGet(textos.size(), Math::max);
			try {
				for (int i = 0; i < passos; i++) {
					if (cancelar.getAsBoolean()) {
						cancelados.addAll(textos);
						throw new Cancelado();
					}
					Thread.sleep(msPorPasso);
				}
				List<List<String>> r = new ArrayList<>();
				for (String t : textos) {
					vezes.computeIfAbsent(t, k -> new AtomicInteger()).incrementAndGet();
					r.add(List.of("PT: " + t));
				}
				return r;
			} finally {
				aoMesmoTempo.decrementAndGet();
			}
		}

		@Override
		public void close() {}
	}

	static final class JogoFalso implements Motor.Jogo {
		final Map<String, String> injetado = new ConcurrentHashMap<>();

		@Override
		public void injetar(Map<String, String> t) {
			injetado.putAll(t);
		}

		@Override
		public void naThreadDoJogo(Runnable r) {
			r.run();
		}
	}

	Config config(int paralelo) {
		Config c = new Config();
		c.threads = 1;
		c.turboParalelo = paralelo;
		return c;
	}

	static Map<String, String> textos(int n) {
		Map<String, String> en = new HashMap<>();
		for (int i = 0; i < n; i++) en.put("mod.chave" + i, "Texto numero " + i);
		return en;
	}

	@Test
	void normalTraduzTudoUmPorVez() throws Exception {
		Falso f = new Falso(2, 2);
		JogoFalso jogo = new JogoFalso();
		Motor m = Motor.paraTeste(dir, config(4), jogo, th -> f);
		m.processar(textos(60), Map.of(), Map.of(), Map.of());
		m.esperarTerminar(10_000);
		assertEquals(60, jogo.injetado.size());
		assertEquals("PT: Texto numero 7", jogo.injetado.get("mod.chave7"));
		assertEquals(1, f.maxAoMesmoTempo.get()); // segundo plano: um texto por vez
		f.vezes.values().forEach(v -> assertEquals(1, v.get()));
		assertFalse(m.status().traduzindo());
	}

	@Test
	void turboRodaVariosAoMesmoTempoEVoltaSozinhoAoNormal() throws Exception {
		Falso f = new Falso(5, 4);
		JogoFalso jogo = new JogoFalso();
		Motor m = Motor.paraTeste(dir, config(4), jogo, th -> f);
		m.processar(textos(120), Map.of(), Map.of(), Map.of());
		esperar(() -> m.status().traduzindo() && !m.status().preparando());
		assertTrue(m.ligarTurbo());
		assertTrue(m.status().turbo());
		m.esperarTerminar(20_000);
		assertEquals(120, jogo.injetado.size());
		assertEquals(4, f.maxAoMesmoTempo.get());
		f.vezes.values().forEach(v -> assertEquals(1, v.get()));
		assertFalse(m.turboLigado()); // terminou: voltou ao normal sozinho
	}

	@Test
	void cancelarTurboRespondeNaHoraSemPerderTextos() throws Exception {
		Falso f = new Falso(40, 10); // cada texto leva ~400 ms: cancelar não pode esperar ele acabar
		JogoFalso jogo = new JogoFalso();
		Motor m = Motor.paraTeste(dir, config(4), jogo, th -> f);
		m.processar(textos(30), Map.of(), Map.of(), Map.of());
		esperar(() -> m.status().traduzindo() && !m.status().preparando());
		m.ligarTurbo();
		esperar(() -> f.aoMesmoTempo.get() == 4);
		Thread.sleep(100);
		m.normal();
		esperar(() -> f.aoMesmoTempo.get() <= 1);
		long ms = m.ultimaParadaMs();
		System.out.println("cancelamento do turbo: " + ms + " ms");
		assertTrue(ms >= 0 && ms < 200, "demorou " + ms + " ms");
		assertFalse(f.cancelados.isEmpty());
		m.esperarTerminar(30_000);
		assertEquals(30, jogo.injetado.size());
		f.vezes.values().forEach(v -> assertEquals(1, v.get())); // os cancelados foram refeitos uma vez só
		assertEquals(30, f.vezes.size());
	}

	@Test
	void variosTextosPorChamadaSemPerderNemRepetir() throws Exception {
		Falso f = new Falso(20, 5);
		f.porChamada = 5;
		JogoFalso jogo = new JogoFalso();
		Motor m = Motor.paraTeste(dir, config(3), jogo, th -> f);
		m.processar(textos(63), Map.of(), Map.of(), Map.of()); // 63 não é múltiplo de 5: sobra um lote menor
		esperar(() -> m.status().traduzindo() && !m.status().preparando());
		m.ligarTurbo();
		esperar(() -> f.aoMesmoTempo.get() == 3);
		m.normal(); // cancela os extras no meio: os lotes deles voltam para a fila
		esperar(() -> !f.cancelados.isEmpty());
		m.ligarTurbo();
		m.esperarTerminar(30_000);
		assertEquals(63, jogo.injetado.size());
		assertEquals("PT: Texto numero 62", jogo.injetado.get("mod.chave62"));
		assertEquals(5, f.maxPorChamada.get());
		assertEquals(63, f.vezes.size());
		f.vezes.values().forEach(v -> assertEquals(1, v.get()));
	}

	@Test
	void turboSemNadaParaTraduzir() {
		Motor m = Motor.paraTeste(dir, config(4), new JogoFalso(), th -> new Falso(1, 1));
		assertFalse(m.ligarTurbo());
		assertFalse(m.status().traduzindo());
	}

	@Test
	void recarregarIdiomaNoMeioDoTurboNaoDuplica() throws Exception {
		Falso f = new Falso(10, 5);
		JogoFalso jogo = new JogoFalso();
		Motor m = Motor.paraTeste(dir, config(4), jogo, th -> f);
		Map<String, String> en = textos(80);
		m.processar(en, Map.of(), Map.of(), Map.of());
		esperar(() -> m.status().traduzindo() && !m.status().preparando());
		m.ligarTurbo();
		Thread.sleep(150);
		m.processar(en, Map.of(), Map.of(), Map.of()); // F3+T: o que já foi feito vem do cache
		m.esperarTerminar(30_000);
		assertEquals(80, jogo.injetado.size());
		f.vezes.values().forEach(v -> assertEquals(1, v.get()));
	}

	@Test
	void textosDoStatus() {
		Motor.Status st = new Motor.Status(true, false, true, 1234, 32927, 8.24, 3900, 4);
		assertEquals("1.234 / 32.927 textos (3%)", st.linhaProgresso());
		assertEquals("8,2 textos/s · faltam ~1 h 05 min", st.linhaVelocidade());
		assertEquals("FORÇA TOTAL (4 textos ao mesmo tempo)", st.linhaModo());
		assertEquals("1 min", Motor.Status.tempo(30));
		assertEquals("45 min", Motor.Status.tempo(45 * 60));
		assertTrue(new Motor.Status(false, false, false, 0, 0, 0, -1, 4).resumo().startsWith("nada para traduzir"));
	}

	// ---- Missões do FTB Quests (textos sem chave) ----

	static final List<String> MISSOES = List.of("Kill the Wither", "&7Go to the &cNether&r", "{@pagebreak}",
			"[\"\", {\"text\":\"Click here\"}]", "Block of Diamond", "Find the Ancient Library");

	@Test
	void missoesPassamPeloMesmoCaminhoSemIrParaOIdioma() throws Exception {
		Falso f = new Falso(1, 1);
		JogoFalso jogo = new JogoFalso();
		Motor m = Motor.paraTeste(dir, config(4), jogo, th -> f);
		AtomicInteger avisos = new AtomicInteger();
		m.aoTraduzirMissoes(avisos::incrementAndGet);
		java.nio.file.Files.writeString(dir.resolve("overrides.json"), "{\"Find the Ancient Library\": \"Encontre a Biblioteca Antiga\"}");
		m.processar(textos(10), Map.of(), Map.of("block.minecraft.diamond_block", "Block of Diamond"),
				Map.of("block.minecraft.diamond_block", "Bloco de Diamante"));
		m.esperarTerminar(10_000);
		m.missoes(MISSOES);
		m.esperarTerminar(10_000);
		assertEquals("PT: Kill the Wither", m.traducaoMissao("Kill the Wither"));
		assertEquals("PT: &7Go to the &cNether&r", m.traducaoMissao("&7Go to the &cNether&r")); // marcadores de volta
		assertEquals("Bloco de Diamante", m.traducaoMissao("Block of Diamond"));            // tradução oficial
		assertEquals("Encontre a Biblioteca Antiga", m.traducaoMissao("Find the Ancient Library")); // overrides.json
		assertNull(m.traducaoMissao("{@pagebreak}"));                                      // só marcador
		assertNull(m.traducaoMissao("[\"\", {\"text\":\"Click here\"}]"));                  // JSON: fica em inglês
		assertEquals(2, f.vezes.size() - 10, "só as 2 missões novas foram ao modelo");
		assertTrue(avisos.get() >= 1);
		assertTrue(jogo.injetado.keySet().stream().noneMatch(k -> k.startsWith(Motor.PREFIXO_MISSAO)), "missão vazou para o idioma");
		assertEquals(10, jogo.injetado.size());
		// Segunda vez com as mesmas missões (entrar no mundo de novo): nada é refeito.
		m.missoes(MISSOES);
		m.esperarTerminar(10_000);
		f.vezes.values().forEach(v -> assertEquals(1, v.get()));
	}

	@Test
	void missoesAntesDoPtBrEsperamEVoltamAoInglesForaDele() throws Exception {
		Falso f = new Falso(1, 1);
		Motor m = Motor.paraTeste(dir, config(4), new JogoFalso(), th -> f);
		m.missoes(List.of("Kill the Wither"));            // chegou antes da carga de idioma
		Thread.sleep(100);
		assertTrue(f.vezes.isEmpty());
		assertNull(m.traducaoMissao("Kill the Wither"));
		m.processar(textos(3), Map.of(), Map.of(), Map.of());
		m.esperarTerminar(10_000);
		assertEquals("PT: Kill the Wither", m.traducaoMissao("Kill the Wither"));
		AtomicInteger avisos = new AtomicInteger();
		m.aoTraduzirMissoes(avisos::incrementAndGet);
		m.parar();                                         // trocou o idioma para outro
		assertNull(m.traducaoMissao("Kill the Wither"));
		assertEquals(1, avisos.get(), "o livro precisa redesenhar em inglês");
	}

	@Test
	void missoesNoMeioDaTraducaoDosModsNaoPerdemNemRepetem() throws Exception {
		Falso f = new Falso(10, 3);
		JogoFalso jogo = new JogoFalso();
		Motor m = Motor.paraTeste(dir, config(4), jogo, th -> f);
		m.processar(textos(80), Map.of(), Map.of(), Map.of());
		esperar(() -> m.status().traduzindo() && !m.status().preparando());
		m.ligarTurbo();
		Thread.sleep(100);
		List<String> ms = new ArrayList<>();
		for (int i = 0; i < 20; i++) ms.add("&eQuest number " + i);
		m.missoes(ms);                                     // entrou no mundo no meio da tradução dos mods
		m.esperarTerminar(30_000);
		assertEquals(80, jogo.injetado.size());
		for (String t : ms) assertEquals("PT: " + t, m.traducaoMissao(t));
		assertEquals(100, f.vezes.size());
		f.vezes.values().forEach(v -> assertEquals(1, v.get()));
	}

	@Test
	void statusJaDizTraduzindoAntesDoTrabalhoComecar() throws Exception {
		Falso f = new Falso(2, 2);
		Motor m = Motor.paraTeste(dir, config(4), new JogoFalso(), th -> { Thread.sleep(300); return f; });
		m.processar(textos(5), Map.of(), Map.of(), Map.of());
		assertTrue(m.status().traduzindo(), "logo depois de agendar já é 'traduzindo'");
		assertEquals(5, m.status().total());
		m.esperarTerminar(10_000);
		assertFalse(m.status().traduzindo());
	}

	interface Condicao {
		boolean ok();
	}

	static void esperar(Condicao c) throws InterruptedException {
		long fim = System.currentTimeMillis() + 10_000;
		while (!c.ok()) {
			if (System.currentTimeMillis() > fim) fail("tempo esgotado esperando a condição");
			Thread.sleep(5);
		}
	}
}

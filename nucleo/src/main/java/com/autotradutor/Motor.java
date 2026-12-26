// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * O motor, igual em todas as versões do jogo. A "cola" de cada versão (Idioma) entrega os textos de idioma
 * carregados; o motor decide de onde vem cada tradução (Plano), injeta na hora o que já sabe e traduz o resto
 * em segundo plano, em lotes, injetando conforme fica pronto.
 */
public final class Motor {
	public static final String MOD_ID = "autotradutor";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	/** A cada quantos textos traduzidos injeta no jogo e mostra o progresso no log. */
	static final int LOTE = 25;
	/** Intervalo mínimo entre gravações do cache durante a tradução. */
	static final long SALVAR_A_CADA_MS = 30_000;

	/** O que o motor precisa do jogo. */
	public interface Jogo {
		/** Acrescenta traduções (chave -> texto) ao idioma carregado. Chamado só na thread do jogo. */
		void injetar(Map<String, String> traduzidas);

		void naThreadDoJogo(Runnable r);
	}

	/**
	 * Chave sintética dos textos das missões do FTB Quests, que não têm chave de idioma: "[missão] " + texto em inglês.
	 * Elas passam pelo mesmo caminho das chaves dos mods (overrides.json pelo texto, tradução oficial, cache, modelo,
	 * força total, progresso); na hora de injetar, vão para a tabela das missões em vez do idioma do jogo.
	 */
	static final String PREFIXO_MISSAO = "[missão] ";

	private final Path pasta;
	private final Config config;
	private final Cache cache;
	/** O jogo de verdade. */
	private final Jogo jogo;
	/** O que o motor usa para injetar: separa as missões (tabela própria) do resto (idioma do jogo). */
	private final Jogo injetor;
	private final Revisao revisao;
	/** Cada processar() ganha um número; o trabalho em segundo plano de um número antigo para sozinho. */
	private final AtomicInteger geracao = new AtomicInteger();
	private final ExecutorService fila = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "AutoTradutor");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});

	private Vanilla vanilla;
	private Glossario glossario;
	private int hashReferencia;

	/** Abre o modelo com N threads por texto. Nos testes, um modelo falso. */
	interface AbridorDeModelo {
		Modelo abrir(int threads) throws Exception;
	}

	private final AbridorDeModelo abridor;
	/** true = força total: vários textos ao mesmo tempo. Só fica ligado enquanto alguém pede (a tela de progresso). */
	private volatile boolean turbo;
	/** O trabalho em andamento (null = nada a traduzir agora). */
	private volatile Trabalho atual;
	/** Trabalho agendado que ainda não começou (geração e total), para o status não dizer "nada" nesse intervalo. */
	private volatile int agendadoG, agendadoTotal;

	/** Textos das missões que o jogo recebeu (já sem as linhas que não se traduzem). */
	private volatile Set<String> missoes = Set.of();
	/** Texto em inglês da missão -> tradução pronta. Lido pelo Mixin a cada vez que o FTB monta um título. */
	private final Map<String, String> traducoesMissoes = new ConcurrentHashMap<>();
	/** Avisado na thread do jogo quando chegam traduções de missões (para o FTB redesenhar o livro). */
	private volatile Runnable aoTraduzirMissoes = () -> {};
	/** O idioma é pt_br (processar foi chamado e parar não): fora disso as missões ficam em inglês. */
	private volatile boolean ativo;
	/** A última carga de idioma, para replanejar quando chegam missões novas. Só na thread do jogo. */
	private Map<String, String> ultimoEn, ultimoPt, ultimoVanillaEn, ultimoVanillaPt;

	private Motor(Path pasta, Config config, Jogo jogo, AbridorDeModelo abridor) {
		this.pasta = pasta;
		this.config = config;
		this.jogo = jogo;
		this.injetor = new Jogo() {
			@Override
			public void injetar(Map<String, String> traduzidas) {
				injetarSeparando(traduzidas);
			}

			@Override
			public void naThreadDoJogo(Runnable r) {
				jogo.naThreadDoJogo(r);
			}
		};
		this.cache = new Cache(pasta.resolve("cache-" + config.idiomaDestino + ".json"));
		this.revisao = new Revisao(pasta, config, cache, injetor);
		this.abridor = abridor != null ? abridor : threads -> Tradutor.abrir(pasta.resolve("modelo"), config.modeloUrl, threads, config.rapido());
	}

	/** Para os testes: motor com config pronta e modelo falso. */
	static Motor paraTeste(Path pasta, Config config, Jogo jogo, AbridorDeModelo abridor) {
		return new Motor(pasta, config, jogo, abridor);
	}

	/** Quantos textos ao mesmo tempo no modo força total (medido: 4 x 3 threads = 1,8x o modo normal num Ryzen 5 5600G). */
	int paraleloTurbo() {
		if (config.turboParalelo > 0) return config.turboParalelo;
		int cpus = Runtime.getRuntime().availableProcessors();
		return Math.max(2, Math.min(8, cpus / config.threadsEfetivas()));
	}

	/**
	 * Estado da tradução, para a tela e o comando /autotradutor status.
	 * @param textosPorSegundo velocidade dos últimos segundos (0 enquanto não há medida)
	 * @param segundosRestantes estimativa; -1 = ainda sem estimativa
	 */
	public record Status(boolean traduzindo, boolean preparando, boolean turbo, int feitos, int total,
	                     double textosPorSegundo, long segundosRestantes, int paraleloTurbo) {
		public int porcento() {
			return total == 0 ? 100 : (int) (feitos * 100L / total);
		}

		/** "1.234 / 32.927 textos (3%)" */
		public String linhaProgresso() {
			return numero(feitos) + " / " + numero(total) + " textos (" + porcento() + "%)";
		}

		/** "8,2 textos/s · faltam ~1 h 05 min" */
		public String linhaVelocidade() {
			if (preparando) return "preparando o tradutor...";
			if (textosPorSegundo <= 0) return "medindo a velocidade...";
			return String.format(BR, "%.1f textos/s", textosPorSegundo) + " · faltam ~" + tempo(segundosRestantes);
		}

		public String linhaModo() {
			return turbo ? "FORÇA TOTAL (" + paraleloTurbo + " textos ao mesmo tempo)" : "segundo plano (1 texto por vez)";
		}

		/** Uma linha só, para o chat. */
		public String resumo() {
			if (!traduzindo) return "nada para traduzir agora: tudo já está traduzido ou no cache.";
			return linhaProgresso() + " · " + linhaVelocidade() + " · " + linhaModo();
		}

		static String numero(int n) {
			return String.format(BR, "%,d", n);
		}

		static String tempo(long seg) {
			if (seg < 0) return "?";
			if (seg < 60) return "1 min";
			long min = (seg + 59) / 60;
			return min < 60 ? min + " min" : (min / 60) + " h " + String.format("%02d", min % 60) + " min";
		}
	}

	private static final Locale BR = Locale.forLanguageTag("pt-BR");

	public Status status() {
		Trabalho t = atual;
		if (t == null || t.g != geracao.get()) {
			int ag = agendadoG;
			if (ag != 0 && ag == geracao.get()) return new Status(true, true, turbo, 0, agendadoTotal, 0, -1, paraleloTurbo());
			if (t == null) return new Status(false, false, false, 0, 0, 0, -1, paraleloTurbo());
		}
		double v = t.velocidadeRecente();
		int feitos = t.feitos.get();
		long resta = v > 0 ? (long) ((t.total - feitos) / v) : -1;
		return new Status(true, !t.modeloAberto, turbo, feitos, t.total, v, resta, paraleloTurbo());
	}

	/**
	 * Liga a força total. Só faz sentido com tradução em andamento (devolve false se não houver).
	 * Quem liga deve desligar (normal()) quando a pessoa sair da tela; ao terminar, volta sozinho ao normal.
	 */
	public boolean ligarTurbo() {
		Trabalho t = atual;
		if (t == null) return false;
		if (!turbo) {
			turbo = true;
			LOGGER.info("Velocidade: FORÇA TOTAL ({} textos ao mesmo tempo). O jogo fica pesado até voltar ao segundo plano.", paraleloTurbo());
			synchronized (t) { t.notifyAll(); }
		}
		return true;
	}

	/** Volta ao segundo plano na hora: os trabalhadores extras largam o texto do meio (ele volta para a fila). */
	public void normal() {
		if (!turbo) return;
		turbo = false;
		Trabalho t = atual;
		if (t != null) {
			t.desligadoEm = System.nanoTime();
			synchronized (t) { t.notifyAll(); }
		}
		LOGGER.info("Velocidade: segundo plano (1 texto por vez).");
	}

	public boolean turboLigado() {
		return turbo;
	}

	/** Para os testes: espera o trabalho em andamento terminar. */
	void esperarTerminar(long maxMs) throws Exception {
		long fim = System.currentTimeMillis() + maxMs;
		Thread.sleep(50);
		while (atual != null && System.currentTimeMillis() < fim) Thread.sleep(20);
		fila.submit(() -> {}).get();
	}

	/** Para os testes: o último tempo de parada dos trabalhadores extras (ms), ou -1. */
	long ultimaParadaMs() {
		Trabalho t = atual;
		return t == null ? -1 : t.ultimaParadaMs;
	}

	/** Lê a config e prepara o motor. null = mod desligado na config. */
	public static Motor criar(Path pasta, Jogo jogo) {
		LOGGER.info(Creditos.linhaDoLog());
		Config config = Config.carregar(pasta.resolve("config.json"));
		if (!config.ativo) {
			LOGGER.info("AutoTradutor desligado na config (\"ativo\": false).");
			return null;
		}
		Motor m = new Motor(pasta, config, jogo, null);
		LOGGER.info("AutoTradutor carregado! Idioma: {} | Modelo: {} | Cache: {} traduções", config.idiomaDestino, config.modeloUrl, m.cache.tamanho());
		return m;
	}

	public boolean indicadorLigado() {
		return config.indicador;
	}

	public String cantoIndicador() {
		return config.cantoIndicador;
	}

	/** O idioma deixou de ser pt_br: para a tradução em segundo plano e a revisão, e esconde o indicador. */
	public void parar() {
		geracao.incrementAndGet();
		turbo = false;
		revisao.parar();
		Progresso.parar();
		ativo = false;
		if (!traducoesMissoes.isEmpty()) {
			traducoesMissoes.clear(); // as missões voltam ao inglês
			aoTraduzirMissoes.run();
		}
	}

	/**
	 * Textos das missões do FTB Quests (títulos, subtítulos, linhas de descrição) que o jogo acabou de receber, do
	 * arquivo local (mundo solo, anfitrião do LAN) ou do servidor (quem entra no LAN). Chamado na thread do jogo.
	 * Linhas em JSON e linhas só de marcadores ficam de fora. Se for o mesmo conjunto de antes, não faz nada; se
	 * mudou, replaneja a última carga de idioma junto com as missões (o que já está no cache não é traduzido de novo).
	 */
	public void missoes(Collection<String> textos) {
		Set<String> novos = new HashSet<>();
		for (String t : textos) if (Missoes.traduzivel(t)) novos.add(t);
		if (novos.equals(missoes)) return;
		missoes = Set.copyOf(novos);
		LOGGER.info("Missões do FTB Quests: {} textos para traduzir.", novos.size());
		if (ativo && ultimoEn != null) processar(ultimoEn, ultimoPt, ultimoVanillaEn, ultimoVanillaPt);
	}

	/** Tradução pronta de um texto de missão, ou null (fica em inglês). Só uma consulta: pode ser chamado sempre. */
	public String traducaoMissao(String ingles) {
		return ativo && ingles != null ? traducoesMissoes.get(ingles) : null;
	}

	/** Quem chamar (na thread do jogo) quando chegarem traduções de missões. */
	public void aoTraduzirMissoes(Runnable r) {
		aoTraduzirMissoes = r == null ? () -> {} : r;
	}

	/** Chaves das missões vão para a tabela das missões; o resto, para o idioma do jogo. Na thread do jogo. */
	private void injetarSeparando(Map<String, String> traduzidas) {
		Map<String, String> idioma = null;
		boolean temMissao = false;
		for (Map.Entry<String, String> e : traduzidas.entrySet()) {
			if (!e.getKey().startsWith(PREFIXO_MISSAO)) continue;
			if (idioma == null) {
				idioma = new HashMap<>(traduzidas);
			}
			idioma.remove(e.getKey());
			if (ativo) traducoesMissoes.put(e.getKey().substring(PREFIXO_MISSAO.length()), e.getValue());
			temMissao = true;
		}
		if (idioma == null) idioma = traduzidas;
		if (!idioma.isEmpty()) jogo.injetar(idioma);
		if (temMissao && ativo) aoTraduzirMissoes.run();
	}

	/**
	 * Chamado na thread do jogo depois de cada carga de idiomas, só quando o idioma é pt_br.
	 *
	 * @param en        en_us de tudo (jogo + mods): chave -> texto
	 * @param pt        pt_br que já existe (do jogo, dos mods e dos pacotes de recursos)
	 * @param vanillaEn en_us só do Minecraft (referência para a tradução oficial e o glossário)
	 * @param vanillaPt pt_br só do Minecraft
	 */
	public void processar(Map<String, String> enDoJogo, Map<String, String> pt, Map<String, String> vanillaEn, Map<String, String> vanillaPt) {
		int g = geracao.incrementAndGet();
		revisao.parar();
		ultimoEn = enDoJogo;
		ultimoPt = pt;
		ultimoVanillaEn = vanillaEn;
		ultimoVanillaPt = vanillaPt;
		ativo = true;
		Set<String> ms = missoes;
		Map<String, String> en = enDoJogo;
		if (!ms.isEmpty()) { // as missões entram como chaves sintéticas, pelo mesmo caminho
			en = new HashMap<>(enDoJogo);
			for (String t : ms) en.put(PREFIXO_MISSAO + t, t);
		}
		int h = vanillaEn.hashCode() * 31 + vanillaPt.hashCode();
		if (vanilla == null || h != hashReferencia) {
			vanilla = new Vanilla(vanillaEn, vanillaPt);
			glossario = new Glossario(vanillaEn, vanillaPt);
			hashReferencia = h;
			LOGGER.info("Glossário do Minecraft: {}", glossario.resumo());
		}
		Vanilla v = vanilla;
		Glossario gl = glossario;

		Map<String, String> ov = Plano.carregarOverrides(pasta.resolve("overrides.json"));
		Plano plano = Plano.montar(en, pt, ov, ingles -> {
			String oficial = v.traduzir(ingles);
			return oficial != null ? oficial : gl.compor(ingles);
		}, cache::get);
		LOGGER.info("Idiomas: {} chaves en_us{} | {} do overrides.json | {} da tradução oficial do Minecraft/moldes ({} textos de referência) | {} do cache | {} textos novos a traduzir",
				enDoJogo.size(), ms.isEmpty() ? "" : " + " + ms.size() + " textos de missões", plano.porOverride(), plano.porVanilla(),
				v.tamanho(), plano.porCache(), plano.pendentes().size());
		if (!plano.traduzidas().isEmpty()) injetor.injetar(plano.traduzidas());

		// Para traducoes-automaticas.json e para a revisão: o que veio do modelo, com as chaves de cada texto.
		Map<String, String> automaticas = new ConcurrentHashMap<>(plano.doModelo());
		Map<String, List<String>> chavesPorTexto = new ConcurrentHashMap<>();
		en.forEach((chave, ingles) -> {
			if (plano.doModelo().containsKey(ingles) && plano.doModelo().get(ingles).equals(plano.traduzidas().get(chave))) {
				chavesPorTexto.computeIfAbsent(ingles, k -> new ArrayList<>()).add(chave);
			}
		});

		if (plano.pendentes().isEmpty()) {
			agendadoG = 0;
			Progresso.parar();
			fila.submit(() -> terminar(g, automaticas, chavesPorTexto, gl));
			return;
		}
		agendadoTotal = plano.pendentes().size();
		agendadoG = g;
		fila.submit(() -> {
			try {
				if (geracao.get() != g) return;
				traduzirPendentes(g, plano.pendentes(), gl, automaticas, chavesPorTexto);
				terminar(g, automaticas, chavesPorTexto, gl);
			} finally {
				if (agendadoG == g) agendadoG = 0;
			}
		});
	}

	/** Um trabalho de tradução (uma carga de idioma): fila, contadores e velocidade. */
	private static final class Trabalho {
		final int g, total;
		final java.util.concurrent.ConcurrentLinkedDeque<String> fila;
		final AtomicInteger feitos = new AtomicInteger(), mantidos = new AtomicInteger(), emAndamento = new AtomicInteger();
		final long inicio = System.nanoTime();
		volatile boolean modeloAberto, falhou;
		volatile long desligadoEm;
		/** Para os testes: quanto o último trabalhador extra levou para parar depois de normal(). */
		volatile long ultimaParadaMs = -1;
		long ultimoSalvo = System.currentTimeMillis();
		Map<String, String> lote = new HashMap<>();
		/** Momentos (nanos) dos últimos textos terminados, para a velocidade recente. */
		private final java.util.ArrayDeque<Long> tempos = new java.util.ArrayDeque<>();

		Trabalho(int g, List<String> textos) {
			this.g = g;
			this.total = textos.size();
			this.fila = new java.util.concurrent.ConcurrentLinkedDeque<>(textos);
		}

		synchronized void marcarTempo(long agora) {
			tempos.addLast(agora);
			while (tempos.size() > 1 && agora - tempos.peekFirst() > 20_000_000_000L) tempos.pollFirst();
		}

		/** Textos por segundo nos últimos ~20 s (ou desde o começo, se faz menos tempo). */
		synchronized double velocidadeRecente() {
			if (tempos.size() < 2) return 0;
			double seg = (System.nanoTime() - tempos.peekFirst()) / 1e9;
			return seg <= 0 ? 0 : (tempos.size() - 1) / seg;
		}
	}

	private void traduzirPendentes(int g, Map<String, List<String>> pendentes, Glossario gl,
	                               Map<String, String> automaticas, Map<String, List<String>> chavesPorTexto) {
		// Curtos primeiro: muitos nomes aparecem logo, e o progresso anda rápido no começo.
		List<String> textos = new ArrayList<>(pendentes.keySet());
		textos.sort(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder()));
		Trabalho t = new Trabalho(g, textos);
		atual = t;
		if (agendadoG == g) agendadoG = 0; // daqui em diante o status vem do próprio trabalho
		Progresso.iniciar(t.total);
		int maxTrabalhadores = paraleloTurbo();
		try (Modelo modelo = abridor.abrir(config.threadsEfetivas())) {
			t.modeloAberto = true;
			Progresso.avancar(0);
			// Trabalhador 0 sempre roda; os outros só enquanto a força total estiver ligada.
			List<Thread> trabalhadores = new ArrayList<>();
			for (int id = 0; id < maxTrabalhadores; id++) {
				int meuId = id;
				Thread th = new Thread(() -> trabalhar(t, meuId, modelo, gl, pendentes, automaticas, chavesPorTexto),
						"AutoTradutor-" + id);
				th.setDaemon(true);
				th.setPriority(Thread.MIN_PRIORITY);
				trabalhadores.add(th);
				th.start();
			}
			for (Thread th : trabalhadores) th.join();
			if (geracao.get() != g || t.falhou) {
				cache.salvar();
				return;
			}
			cache.salvar();
			Progresso.concluir(System.currentTimeMillis());
			if (turbo) {
				turbo = false;
				LOGGER.info("Tradução concluída na força total; de volta ao segundo plano.");
			}
		} catch (Exception e) {
			Progresso.parar();
			cache.salvar();
			LOGGER.error("O tradutor falhou ({}). Os textos que faltam ficam em inglês; tento de novo na próxima recarga de idioma (F3+T).", e.toString());
		} finally {
			if (atual == t) atual = null;
		}
	}

	/** O laço de um trabalhador: pega o próximo texto da fila, traduz, guarda e injeta em lotes. */
	private void trabalhar(Trabalho t, int id, Modelo modelo, Glossario gl, Map<String, List<String>> pendentes,
	                       Map<String, String> automaticas, Map<String, List<String>> chavesPorTexto) {
		java.util.function.BooleanSupplier cancelar = () -> geracao.get() != t.g || t.falhou || (id > 0 && !turbo);
		while (geracao.get() == t.g && !t.falhou) {
			if (id > 0 && !turbo) { // extra: espera a força total ser ligada (ou o trabalho acabar)
				if (t.fila.isEmpty()) return;
				synchronized (t) {
					try { t.wait(500); } catch (InterruptedException e) { return; }
				}
				continue;
			}
			t.emAndamento.incrementAndGet();
			// Vários textos por chamada quando o modelo ganha com isso (modo rápido: o decoder lê os pesos uma vez
			// para o lote inteiro). A fila está ordenada do mais curto ao mais longo: vizinhos têm tamanhos parecidos.
			List<String> textos = new ArrayList<>();
			for (String ingles; textos.size() < modelo.textosPorChamada() && (ingles = t.fila.pollFirst()) != null; ) {
				String jaFeito = cache.get(ingles); // um trabalho anterior (recarga de idioma) pode ter acabado este texto
				if (jaFeito != null) terminarTexto(t, ingles, jaFeito.isEmpty() ? null : jaFeito, pendentes, automaticas, chavesPorTexto);
				else textos.add(ingles);
			}
			if (textos.isEmpty()) {
				t.emAndamento.decrementAndGet();
				if (t.emAndamento.get() == 0 && t.fila.isEmpty()) return;
				synchronized (t) { // outro trabalhador pode devolver um texto cancelado
					try { t.wait(50); } catch (InterruptedException e) { return; }
				}
				continue;
			}
			List<String> traducoes;
			try {
				traducoes = traduzirLote(modelo, gl, textos, cancelar);
			} catch (Modelo.Cancelado c) {
				for (int i = textos.size() - 1; i >= 0; i--) t.fila.addFirst(textos.get(i)); // voltam para a fila, na mesma ordem
				t.emAndamento.decrementAndGet();
				if (id > 0 && !turbo && t.desligadoEm > 0) {
					long ms = (System.nanoTime() - t.desligadoEm) / 1_000_000;
					t.ultimaParadaMs = ms;
					LOGGER.info("Força total desligada: trabalhador extra {} parou em {} ms.", id, ms);
				}
				synchronized (t) { t.notifyAll(); }
				continue;
			} catch (Exception e) {
				t.emAndamento.decrementAndGet();
				if (!t.falhou) {
					t.falhou = true;
					Progresso.parar();
					LOGGER.error("O tradutor falhou ({}). Os textos que faltam ficam em inglês; tento de novo na próxima recarga de idioma (F3+T).", e.toString());
				}
				return;
			}
			for (int i = 0; i < textos.size(); i++) terminarTexto(t, textos.get(i), traducoes.get(i), pendentes, automaticas, chavesPorTexto);
			t.emAndamento.decrementAndGet();
		}
	}

	/** Guarda no cache, junta no lote e, a cada LOTE textos, injeta no jogo e mostra o progresso no log. */
	private void terminarTexto(Trabalho t, String ingles, String traducao, Map<String, List<String>> pendentes,
	                           Map<String, String> automaticas, Map<String, List<String>> chavesPorTexto) {
		cache.put(ingles, traducao == null ? "" : traducao);
		if (traducao != null) {
			automaticas.put(ingles, traducao);
			chavesPorTexto.put(ingles, pendentes.get(ingles));
		}
		t.marcarTempo(System.nanoTime());
		Map<String, String> pronto = null;
		int feitos;
		synchronized (t.feitos) {
			if (traducao == null) t.mantidos.incrementAndGet();
			else for (String chave : pendentes.get(ingles)) t.lote.put(chave, traducao);
			feitos = t.feitos.incrementAndGet();
			Progresso.avancar(feitos);
			if (feitos % LOTE == 0 || feitos == t.total) {
				pronto = t.lote;
				t.lote = new HashMap<>();
			}
		}
		if (pronto == null) return;
		Map<String, String> injetar = pronto;
		jogo.naThreadDoJogo(() -> {
			if (geracao.get() == t.g && !injetar.isEmpty()) injetor.injetar(injetar);
		});
		boolean salvar;
		synchronized (t) {
			salvar = System.currentTimeMillis() - t.ultimoSalvo > SALVAR_A_CADA_MS && feitos != t.total;
			if (salvar) t.ultimoSalvo = System.currentTimeMillis();
		}
		if (salvar) cache.salvar();
		double porSeg = feitos / Math.max(1e-9, (System.nanoTime() - t.inicio) / 1e9);
		LOGGER.info("Progresso: {}/{} textos ({} mantidos em inglês), {} por segundo, faltam ~{} min{}", feitos, t.total, t.mantidos.get(),
				String.format(Locale.forLanguageTag("pt-BR"), "%.1f", porSeg), (long) ((t.total - feitos) / porSeg / 60),
				turbo ? " [força total]" : "");
	}

	/** Um texto: protege marcadores, gera candidatas, recoloca marcadores e aplica o glossário. null = fica em inglês. */
	static String traduzirUm(Modelo t, Glossario gl, String ingles) throws Exception {
		return traduzirLote(t, gl, List.of(ingles), () -> false).get(0);
	}

	static List<String> traduzirLote(Modelo t, Glossario gl, List<String> ingleses) throws Exception {
		return traduzirLote(t, gl, ingleses, () -> false);
	}

	private static final java.util.regex.Pattern QUEBRAS = java.util.regex.Pattern.compile("\\R+");

	/**
	 * Vários textos de uma vez (uma chamada do modelo para o lote todo). Para cada texto: protege marcadores,
	 * gera candidatas, recoloca marcadores e aplica o glossário; null = fica em inglês.
	 * Texto com vários parágrafos: cada parágrafo é traduzido separado (o modelo é treinado em frases e se perde em
	 * textos longos); as quebras de linha ficam exatamente como no original; se um parágrafo falhar, o texto todo
	 * fica em inglês.
	 */
	static List<String> traduzirLote(Modelo t, Glossario gl, List<String> ingleses, java.util.function.BooleanSupplier cancelar) throws Exception {
		List<String> paragrafos = new ArrayList<>();       // o que vai para o modelo (já protegido)
		List<Marcadores.Protegido> protegidos = new ArrayList<>();
		List<String> originais = new ArrayList<>();
		List<List<Object>> montagem = new ArrayList<>();    // por texto: String literal ou Integer = índice do parágrafo
		for (String ingles : ingleses) {
			List<Object> partes = new ArrayList<>();
			java.util.regex.Matcher m = QUEBRAS.matcher(ingles);
			int fim = 0;
			while (true) {
				boolean achou = m.find();
				String parte = ingles.substring(fim, achou ? m.start() : ingles.length());
				if (!Marcadores.temLetras(parte)) {
					partes.add(parte);
				} else {
					String miolo = parte.strip();
					partes.add(parte.substring(0, parte.length() - parte.stripLeading().length()));
					partes.add(paragrafos.size());
					partes.add(parte.substring(parte.stripTrailing().length()));
					Marcadores.Protegido p = Marcadores.proteger(miolo);
					protegidos.add(p);
					originais.add(miolo);
					paragrafos.add(p.texto());
				}
				if (!achou) break;
				partes.add(m.group());
				fim = m.end();
			}
			montagem.add(partes);
		}

		List<List<String>> candidatas = paragrafos.isEmpty() ? List.of() : t.traduzirLote(paragrafos, cancelar);
		String[] traduzidos = new String[paragrafos.size()];
		for (int i = 0; i < paragrafos.size(); i++) {
			List<String> boas = new ArrayList<>();
			for (String c : candidatas.get(i)) {
				String r = Marcadores.restaurar(c, protegidos.get(i));
				if (r != null) boas.add(r);
			}
			traduzidos[i] = boas.isEmpty() ? null : gl.aplicar(originais.get(i), boas);
		}

		List<String> saida = new ArrayList<>();
		for (List<Object> partes : montagem) {
			StringBuilder sb = new StringBuilder();
			boolean ok = true;
			for (Object o : partes) {
				if (o instanceof Integer i) {
					if (traduzidos[i] == null) { ok = false; break; }
					sb.append(traduzidos[i]);
				} else {
					sb.append((String) o);
				}
			}
			saida.add(ok ? sb.toString() : null);
		}
		return saida;
	}

	/** Grava a lista para consulta e, se ligada, começa a revisão online. */
	private void terminar(int g, Map<String, String> automaticas, Map<String, List<String>> chavesPorTexto, Glossario gl) {
		if (geracao.get() != g) return;
		gravarAutomaticas(automaticas, chavesPorTexto);
		if (config.revisaoOnline) revisao.iniciar(new HashMap<>(automaticas), new HashMap<>(chavesPorTexto), gl);
	}

	/** traducoes-automaticas.json: chave -> {en, pt}, para o usuário achar a chave e corrigir no overrides.json. */
	private void gravarAutomaticas(Map<String, String> automaticas, Map<String, List<String>> chavesPorTexto) {
		Map<String, JsonObject> porChave = new TreeMap<>();
		chavesPorTexto.forEach((ingles, chaves) -> {
			String traducao = automaticas.get(ingles);
			if (traducao == null) return;
			for (String chave : chaves) {
				JsonObject o = new JsonObject();
				o.addProperty("en", ingles);
				o.addProperty("pt", traducao);
				porChave.put(chave, o);
			}
		});
		try {
			Files.createDirectories(pasta);
			Files.writeString(pasta.resolve("traducoes-automaticas.json"), Config.GSON.toJson(porChave));
		} catch (IOException e) {
			LOGGER.error("Não consegui gravar traducoes-automaticas.json: {}", e.getMessage());
		}
	}
}

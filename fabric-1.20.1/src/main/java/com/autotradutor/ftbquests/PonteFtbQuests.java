// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor.ftbquests;

import com.autotradutor.Motor;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/**
 * Ponte entre o AutoTradutor e o FTB Quests (opcional). Só é carregada quando o FTB Quests está instalado.
 * - Coleta: quando as missões chegam ao jogador (arquivo local ou rede), manda títulos, subtítulos e linhas de
 *   descrição para o motor, que traduz em segundo plano como os textos dos mods.
 * - Exibição: os Mixins perguntam aqui a tradução de cada texto cru; sem tradução, fica o inglês.
 * - Atualização: quando chegam traduções, limpa o cache de textos do FTB (no máximo a cada 2 s) e, no fim, redesenha
 *   o livro se estiver aberto. Nunca altera o texto cru das missões (o que o editor e os arquivos usam).
 */
public final class PonteFtbQuests {
	private static volatile Motor motor;
	/** Chegaram traduções que o FTB ainda não mostrou. */
	private static volatile boolean pendente;
	private static long ultimaLimpeza;
	/** Limpou durante a tradução: redesenha o livro aberto quando a tradução acabar. */
	private static boolean redesenharNoFim;

	private PonteFtbQuests() {}

	public static void iniciar(Motor m) {
		motor = m;
		m.aoTraduzirMissoes(() -> pendente = true);
		ClientTickEvents.END_CLIENT_TICK.register(PonteFtbQuests::tick);
		Motor.LOGGER.info("FTB Quests encontrado: as missões também serão traduzidas.");
	}

	/** Chamado pelo Mixin no fim de ClientQuestFile.syncFromServer. */
	public static void aoSincronizar() {
		Motor m = motor;
		if (m == null) return;
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			ClientQuestFile f = ClientQuestFile.INSTANCE;
			if (f == null) return;
			List<String> textos = coletar(f);
			Motor.LOGGER.info("Missões recebidas: {} objetos, {} textos.", f.getAllObjects().size(), textos.size());
			m.missoes(textos);
		});
	}

	/** Título de tudo; subtítulo e descrição das missões; subtítulo dos capítulos. */
	static List<String> coletar(BaseQuestFile f) {
		List<String> r = new ArrayList<>();
		for (QuestObjectBase o : f.getAllObjects()) {
			r.add(o.getRawTitle());
			if (o instanceof Quest q) {
				r.add(q.getRawSubtitle());
				r.addAll(q.getRawDescription());
			} else if (o instanceof Chapter c) {
				r.addAll(c.getRawSubtitle());
			}
		}
		return r;
	}

	/** Só para o lado do cliente: o servidor (inclusive o interno do anfitrião do LAN) continua com o inglês. */
	private static boolean doCliente(QuestObjectBase o) {
		BaseQuestFile f = o.getQuestFile();
		return f != null && !f.isServerSide();
	}

	/** Tradução de um texto cru de missão, ou o próprio texto se não houver. */
	public static String texto(QuestObjectBase o, String cru) {
		Motor m = motor;
		if (m == null || cru == null || cru.isEmpty() || !doCliente(o)) return cru;
		String t = m.traducaoMissao(cru);
		return t != null ? t : cru;
	}

	/** Tradução linha a linha (descrição, subtítulo do capítulo): mesma quantidade de linhas, na mesma ordem. */
	public static List<String> linhas(QuestObjectBase o, List<String> cruas) {
		Motor m = motor;
		if (m == null || cruas == null || cruas.isEmpty() || !doCliente(o)) return cruas;
		List<String> r = null;
		for (int i = 0; i < cruas.size(); i++) {
			String t = m.traducaoMissao(cruas.get(i));
			if (t == null) continue;
			if (r == null) r = new ArrayList<>(cruas);
			r.set(i, t);
		}
		return r == null ? cruas : r;
	}

	private static void tick(Minecraft mc) {
		if (!pendente && !redesenharNoFim) return;
		Motor m = motor;
		if (m == null) return;
		boolean traduzindo = m.status().traduzindo();
		long agora = System.currentTimeMillis();
		ClientQuestFile f = ClientQuestFile.INSTANCE;
		if (pendente && (!traduzindo || agora - ultimaLimpeza >= 2000)) {
			pendente = false;
			ultimaLimpeza = agora;
			if (f == null) return;
			// Durante a tradução: só limpa o cache de textos (o texto novo aparece ao abrir a missão, sem piscar a tela).
			if (traduzindo) {
				f.clearCachedData();
				redesenharNoFim = true;
			} else {
				f.refreshGui(); // limpa o cache e redesenha o livro, se estiver aberto
				redesenharNoFim = false;
			}
		} else if (redesenharNoFim && !traduzindo && !pendente) {
			redesenharNoFim = false;
			if (f != null) f.refreshGui();
		}
	}
}

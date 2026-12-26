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
import dev.ftb.mods.ftbquests.quest.translation.TranslationKey;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/**
 * Ponte entre o AutoTradutor e o FTB Quests (opcional). Só é carregada quando o FTB Quests está instalado.
 * No FTB Quests da 1.21.1 os textos não ficam nas missões: ficam em tabelas por idioma (config/ftbquests/quests/lang),
 * que chegam ao jogador DEPOIS das missões. Sem pt_br na tabela, o FTB mostra o idioma de reserva (en_us).
 * - Coleta: quando as tabelas chegam, manda títulos, subtítulos e linhas de descrição que cairiam no inglês para o
 *   motor, que traduz em segundo plano como os textos dos mods.
 * - Prioridade: se o modpack trouxe a missão em pt_br (tradução humana), o AutoTradutor não mexe nela.
 * - Exibição: os Mixins perguntam aqui a tradução de cada texto cru; sem tradução, fica o inglês.
 * - Atualização: quando chegam traduções, limpa o cache de textos do FTB (no máximo a cada 2 s) e, no fim, redesenha
 *   o livro se estiver aberto. Nunca altera o texto cru das missões (o que o editor e os arquivos usam).
 */
public final class PonteFtbQuests {
	private static volatile Motor motor;
	/** Chegaram traduções que o FTB ainda não mostrou. */
	private static volatile boolean pendente;
	/** Chegaram missões ou tabelas de idioma do FTB: coletar os textos no próximo tick. */
	private static volatile boolean coletar;
	private static long ultimaLimpeza;
	/** Limpou durante a tradução: redesenha o livro aberto quando a tradução acabar. */
	private static boolean redesenharNoFim;

	private PonteFtbQuests() {}

	public static void iniciar(Motor m) {
		motor = m;
		m.aoTraduzirMissoes(() -> pendente = true);
		Motor.LOGGER.info("FTB Quests encontrado: as missões também serão traduzidas.");
	}

	/** Chamado pelos Mixins quando chegam as missões ou uma tabela de idioma (uma por idioma, em mensagens seguidas). */
	public static void aoSincronizar() {
		coletar = true;
	}

	/** Título de tudo; subtítulo e descrição das missões; subtítulo dos capítulos. Menos o que já tem pt_br no FTB. */
	static List<String> coletar(BaseQuestFile f) {
		List<String> r = new ArrayList<>();
		for (QuestObjectBase o : f.getAllObjects()) {
			if (cairiaNoIngles(o, TranslationKey.TITLE)) r.add(o.getRawTitle());
			if (o instanceof Quest q) {
				if (cairiaNoIngles(q, TranslationKey.QUEST_SUBTITLE)) r.add(q.getRawSubtitle());
				if (cairiaNoIngles(q, TranslationKey.QUEST_DESC)) r.addAll(q.getRawDescription());
			} else if (o instanceof Chapter c) {
				if (cairiaNoIngles(c, TranslationKey.CHAPTER_SUBTITLE)) r.addAll(c.getRawSubtitle());
			}
		}
		return r;
	}

	/**
	 * O FTB mostraria este texto em inglês? Não, se há texto no idioma do jogador (tradução humana do modpack), ou se o
	 * idioma de reserva do livro não é o inglês (modpack escrito em outra língua).
	 */
	static boolean cairiaNoIngles(QuestObjectBase o, TranslationKey qual) {
		BaseQuestFile f = o.getQuestFile();
		if (f == null || !f.getFallbackLocale().startsWith("en_")) return false;
		String idioma = f.getLocale();
		if (!"pt_br".equals(idioma)) return false; // o jogador escolheu outro idioma nas opções do FTB Quests
		return f.getTranslationManager().getEntry(o, idioma, qual).map(String::isEmpty, List::isEmpty);
	}

	/** Só para o lado do cliente: o servidor (inclusive o interno do anfitrião do LAN) continua com o inglês. */
	private static boolean doCliente(QuestObjectBase o) {
		BaseQuestFile f = o.getQuestFile();
		return f != null && !f.isServerSide();
	}

	/** Tradução de um texto cru de missão, ou o próprio texto se não houver. */
	public static String texto(QuestObjectBase o, TranslationKey qual, String cru) {
		Motor m = motor;
		if (m == null || cru == null || cru.isEmpty() || !doCliente(o) || !cairiaNoIngles(o, qual)) return cru;
		String t = m.traducaoMissao(cru);
		return t != null ? t : cru;
	}

	/** Tradução linha a linha (descrição, subtítulo do capítulo): mesma quantidade de linhas, na mesma ordem. */
	public static List<String> linhas(QuestObjectBase o, TranslationKey qual, List<String> cruas) {
		Motor m = motor;
		if (m == null || cruas == null || cruas.isEmpty() || !doCliente(o) || !cairiaNoIngles(o, qual)) return cruas;
		List<String> r = null;
		for (int i = 0; i < cruas.size(); i++) {
			String t = m.traducaoMissao(cruas.get(i));
			if (t == null) continue;
			if (r == null) r = new ArrayList<>(cruas);
			r.set(i, t);
		}
		return r == null ? cruas : r;
	}

	/** No fim de cada tick do cliente (chamado pela cola do loader). */
	public static void tick(Minecraft mc) {
		if (!coletar && !pendente && !redesenharNoFim) return;
		Motor m = motor;
		if (m == null) return;
		if (coletar) {
			coletar = false;
			ClientQuestFile f = ClientQuestFile.INSTANCE;
			if (f != null) {
				List<String> textos = coletar(f);
				Motor.LOGGER.info("Missões recebidas: {} objetos, {} textos.", f.getAllObjects().size(), textos.size());
				m.missoes(textos);
				pendente = true; // o FTB pode ter guardado textos antes de a tabela de idioma chegar
			}
		}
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

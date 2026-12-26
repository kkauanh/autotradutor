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
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.translation.TranslationKey;
import dev.ftb.mods.ftbquests.util.TextUtils;
import dev.ftb.mods.ftbquests.util.component.QuestDescriptionLine;
import dev.ftb.mods.ftbquests.util.component.TextContentLine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Teste automático das missões no jogo (só com AUTOTRADUTOR_TESTE_MISSOES=1, nunca no uso normal):
 * cria um mundo plano novo, espera as missões chegarem e serem traduzidas, confere o que o livro mostra e fecha o jogo.
 * Resultado no log, em linhas "[teste-missoes]"; captura de tela em screenshots/teste-missoes.png.
 */
public final class TesteMissoes {
	private static final String MUNDO = "teste-missoes";

	private TesteMissoes() {}

	public static void iniciar(Motor motor) {
		Thread t = new Thread(() -> {
			Minecraft mc = Minecraft.getInstance();
			try {
				rodar(mc, motor);
			} catch (Throwable e) {
				Motor.LOGGER.error("[teste-missoes] RESULTADO: FALHOU (erro no teste: {})", e.toString(), e);
			} finally {
				sair(mc);
			}
		}, "AutoTradutor-teste-missoes");
		t.setDaemon(true);
		t.start();
	}

	private static void log(String msg, Object... args) {
		Motor.LOGGER.info("[teste-missoes] " + msg, args);
	}

	private static <T> T noJogo(Minecraft mc, Supplier<T> s) throws Exception {
		return CompletableFuture.supplyAsync(s, mc).get(60, TimeUnit.SECONDS);
	}

	private static void esperar(String oQue, long maxMs, Supplier<Boolean> pronto) throws Exception {
		long fim = System.currentTimeMillis() + maxMs;
		while (!pronto.get()) {
			if (System.currentTimeMillis() > fim) throw new IllegalStateException("tempo esgotado esperando: " + oQue);
			Thread.sleep(250);
		}
	}

	private static void rodar(Minecraft mc, Motor motor) throws Exception {
		esperar("menu principal", 300_000, () -> mc.screen instanceof TitleScreen);
		esperar("tradução dos mods", 900_000, () -> !motor.status().traduzindo());
		Thread.sleep(2000);

		// 1. Mundo plano novo (apaga o do teste anterior).
		Path pasta = mc.gameDirectory.toPath().resolve("saves").resolve(MUNDO);
		if (Files.exists(pasta)) {
			try (Stream<Path> s = Files.walk(pasta)) {
				for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
			}
		}
		noJogo(mc, () -> {
			LevelSettings ajustes = new LevelSettings(MUNDO, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(),
					WorldDataConfiguration.DEFAULT);
			mc.createWorldOpenFlows().createFreshLevel(MUNDO, ajustes, new WorldOptions(20261221L, false, false),
					reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
					mc.screen);
			return null;
		});
		log("criando o mundo plano '{}'...", MUNDO);
		esperar("entrar no mundo e receber as missões", 300_000, () -> mc.player != null && mc.level != null && ClientQuestFile.INSTANCE != null
				&& !ClientQuestFile.INSTANCE.getAllObjects().isEmpty());
		Thread.sleep(3000);

		// 2. Fotografia do texto cru ANTES das traduções (para provar que ele não muda).
		Map<Long, String> crusAntes = noJogo(mc, () -> {
			Map<Long, String> m = new HashMap<>();
			for (QuestObjectBase o : ClientQuestFile.INSTANCE.getAllObjects()) m.put(o.id, cru(o));
			return m;
		});
		log("missões no jogo: {} objetos", crusAntes.size());

		esperar("tradução das missões", 900_000, () -> !motor.status().traduzindo());
		Thread.sleep(4000); // o tick da ponte limpa o cache do FTB

		// 3. Conferência.
		List<String> falhas = noJogo(mc, () -> conferir(motor, crusAntes));

		// 4. Captura de tela com uma missão aberta (para ver com os próprios olhos).
		noJogo(mc, () -> {
			Quest q = acharMissao(ClientQuestFile.INSTANCE, "&6Kill the Wither");
			if (q != null) ClientQuestFile.openGui(q, true);
			return null;
		});
		Thread.sleep(3000);
		noJogo(mc, () -> {
			Screenshot.grab(mc.gameDirectory, "teste-missoes.png", mc.getMainRenderTarget(), c -> log("captura: {}", c.getString()));
			return null;
		});
		Thread.sleep(1500);

		if (falhas.isEmpty()) log("RESULTADO: PASSOU");
		else {
			for (String f : falhas) log("FALHA: {}", f);
			log("RESULTADO: FALHOU ({} problemas)", falhas.size());
		}
	}

	/** O texto cru de um objeto, tudo junto (título | subtítulo | descrição | subtítulo do capítulo). */
	private static String cru(QuestObjectBase o) {
		StringBuilder sb = new StringBuilder(o.getRawTitle());
		if (o instanceof Quest q) sb.append(" | ").append(q.getRawSubtitle()).append(" | ").append(String.join(" / ", q.getRawDescription()));
		if (o instanceof Chapter c) sb.append(" | ").append(String.join(" / ", c.getRawSubtitle()));
		return sb.toString();
	}

	private static Quest acharMissao(BaseQuestFile f, String tituloCru) {
		Quest[] achou = new Quest[1];
		f.forAllQuests(q -> {
			if (achou[0] == null && q.getRawTitle().equals(tituloCru)) achou[0] = q;
		});
		return achou[0];
	}

	private static String exibido(String cru) {
		return TextUtils.parseRawTextAsComponent(cru, ClientQuestFile.INSTANCE.holderLookup()).getString();
	}

	/** O que uma linha da descrição mostra: o texto, ou o tipo do elemento (imagem, quebra de página...). */
	private static String linha(QuestDescriptionLine l) {
		return l instanceof TextContentLine t ? t.getComponent().getString() : "<" + l.getClass().getSimpleName() + ">";
	}

	private static String linhaExibida(String cru) {
		return linha(TextUtils.parseRawText(cru, ClientQuestFile.INSTANCE.holderLookup()));
	}

	private static List<String> conferir(Motor motor, Map<Long, String> crusAntes) {
		List<String> falhas = new ArrayList<>();
		ClientQuestFile f = ClientQuestFile.INSTANCE;
		int textos = 0, traduzidos = 0, humanas = 0;
		for (QuestObjectBase o : f.getAllObjects()) {
			// O texto cru não pode mudar (é o que o editor e os arquivos usam).
			if (!cru(o).equals(crusAntes.get(o.id))) falhas.add("texto cru mudou: " + crusAntes.get(o.id) + " -> " + cru(o));
			List<String[]> pares = new ArrayList<>(); // {cru, exibido}
			String titulo = o.getRawTitle();
			if (!titulo.isEmpty()) {
				if (PonteFtbQuests.cairiaNoIngles(o, TranslationKey.TITLE)) pares.add(new String[]{titulo, o.getTitle().getString()});
				else {
					// O modpack trouxe este título em pt_br: tem que aparecer exatamente como ele escreveu.
					humanas++;
					if (!o.getTitle().getString().equals(exibido(titulo))) falhas.add("tradução humana trocada: " + titulo + " -> " + o.getTitle().getString());
				}
			}
			if (o instanceof Quest q) {
				if (!q.getRawSubtitle().isEmpty()) pares.add(new String[]{q.getRawSubtitle(), q.getSubtitle().getString()});
				List<String> desc = q.getRawDescription();
				List<QuestDescriptionLine> mostrada = q.getDescription();
				if (desc.size() != mostrada.size()) falhas.add("descrição mudou de tamanho: " + desc.size() + " -> " + mostrada.size());
				else for (int i = 0; i < desc.size(); i++) pares.add(new String[]{desc.get(i), linha(mostrada.get(i))});
			}
			for (String[] p : pares) {
				String traducao = motor.traducaoMissao(p[0]);
				String esperado = linhaExibida(traducao != null ? traducao : p[0]);
				if (!esperado.equals(p[1])) falhas.add("livro mostra '" + p[1] + "', esperado '" + esperado + "' (cru: " + p[0] + ")");
				if (com.autotradutor.Missoes.traduzivel(p[0])) {
					textos++;
					if (traducao != null) traduzidos++;
					else log("ficou em inglês: {}", p[0]);
				} else if (traducao != null) {
					falhas.add("linha que não se traduz ganhou tradução: " + p[0]);
				}
				if (traducao != null && !com.autotradutor.Missoes.mesmosMarcadores(p[0], traducao)) {
					falhas.add("marcador perdido: " + p[0] + " -> " + traducao);
				}
			}
		}
		log("traduzidos {} de {} textos de missão ({}%)", traduzidos, textos, textos == 0 ? 0 : traduzidos * 100 / textos);
		log("títulos com pt_br do próprio modpack, mantidos: {}", humanas);
		if (humanas == 0) falhas.add("o título de teste com pt_br do modpack não foi reconhecido como tradução humana");
		if (textos == 0) falhas.add("nenhum texto de missão encontrado");
		else if (traduzidos * 100 < textos * 80) falhas.add("menos de 80% traduzido");

		// Exemplos para o log.
		Quest q = acharMissao(f, "&6Kill the Wither");
		if (q == null) falhas.add("missão de teste '&6Kill the Wither' não encontrada");
		else log("exemplo: '{}' / '{}' / {}", q.getTitle().getString(), q.getSubtitle().getString(),
				q.getDescription().stream().map(TesteMissoes::linha).toList());

		// O servidor interno (o do anfitrião do LAN) continua em inglês.
		ServerQuestFile s = ServerQuestFile.INSTANCE;
		if (s == null) falhas.add("servidor interno sem missões");
		else {
			Quest qs = acharMissao(s, "&6Kill the Wither");
			if (qs == null) falhas.add("missão de teste não encontrada no servidor");
			else if (!qs.getTitle().getString().equals(qs.getRawTitle())) // no servidor o FTB mostra o texto cru
				falhas.add("servidor interno mostra tradução: " + qs.getTitle().getString());
			else log("servidor interno continua em inglês: '{}'", qs.getTitle().getString());
		}
		return falhas;
	}

	private static void sair(Minecraft mc) {
		try {
			Thread.sleep(1000);
		} catch (InterruptedException ignored) {
		}
		mc.execute(() -> {
			if (mc.level != null) {
				mc.level.disconnect();
				mc.disconnect(new GenericMessageScreen(Component.literal("Saindo do teste...")));
			}
			mc.stop();
		});
	}
}

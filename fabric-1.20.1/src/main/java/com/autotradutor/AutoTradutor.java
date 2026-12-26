// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;

import java.nio.file.Path;
import java.util.Map;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/** Entrada da versão Fabric 1.20.1. O motor está em nucleo/; aqui só a cola com o jogo. Só no cliente. */
public class AutoTradutor implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		Path pasta = FabricLoader.getInstance().getConfigDir().resolve(Motor.MOD_ID);
		Motor motor = Motor.criar(pasta, new Motor.Jogo() {
			@Override
			public void injetar(Map<String, String> traduzidas) {
				Idioma.injetar(traduzidas);
			}

			@Override
			public void naThreadDoJogo(Runnable r) {
				Minecraft.getInstance().execute(r);
			}
		});
		if (motor == null) return;

		// Roda depois do carregamento de idiomas do jogo, a cada recarga de recursos (F3+T, troca de idioma...).
		Idioma idioma = new Idioma(motor);
		ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(idioma);
		// Defesa: mods como Lazy Language Loader trocam o idioma sem chamar o gancho acima.
		ClientTickEvents.END_CLIENT_TICK.register(idioma::conferir);

		if (motor.indicadorLigado()) {
			String canto = motor.cantoIndicador();
			// No mundo (HUD)...
			HudRenderCallback.EVENT.register((g, delta) -> {
				if (Minecraft.getInstance().screen == null) Indicador.desenhar(g, canto);
			});
			// ...e nos menus (a tradução começa no menu principal).
			ScreenEvents.AFTER_INIT.register((mc, tela, w, h) -> {
				if (!(tela instanceof TelaTradutor)) { // a tela própria já mostra o progresso
					ScreenEvents.afterRender(tela).register((t, g, x, y, delta) -> Indicador.desenhar(g, canto));
				}
			});
		}

		// Botão "AutoTradutor" na tela inicial e no menu de pause (no canto oposto ao do indicador).
		ScreenEvents.AFTER_INIT.register((mc, tela, w, h) -> {
			if (!(tela instanceof TitleScreen) && !(tela instanceof PauseScreen)) return;
			int x = motor.cantoIndicador().endsWith("direito") ? 4 : w - 84;
			Screens.getButtons(tela).add(Button.builder(Component.literal("AutoTradutor"),
					b -> mc.setScreen(new TelaTradutor(tela, motor, false))).bounds(x, 4, 80, 20).build());
		});

		// Comandos do cliente (valem em mundo local e em servidor): /autotradutor turbo | normal | status
		ClientCommandRegistrationCallback.EVENT.register((d, ctx) -> d.register(literal("autotradutor")
				.executes(c -> {
					c.getSource().sendFeedback(Component.literal("[AutoTradutor] " + motor.status().resumo()));
					return 1;
				})
				.then(literal("status").executes(c -> {
					c.getSource().sendFeedback(Component.literal("[AutoTradutor] " + motor.status().resumo()));
					return 1;
				}))
				.then(literal("turbo").executes(c -> {
					if (!motor.status().traduzindo()) {
						c.getSource().sendFeedback(Component.literal("[AutoTradutor] Nada para traduzir agora."));
						return 0;
					}
					// Depois que o chat fechar: a tela de progresso é a "trava" da força total.
					Minecraft mc = Minecraft.getInstance();
					mc.tell(() -> mc.setScreen(new TelaTradutor(null, motor, true)));
					return 1;
				}))
				.then(literal("normal").executes(c -> {
					motor.normal();
					c.getSource().sendFeedback(Component.literal("[AutoTradutor] Segundo plano. " + motor.status().resumo()));
					return 1;
				}))));

		// Missões do FTB Quests: só se o FTB Quests estiver instalado (não é dependência).
		if (FabricLoader.getInstance().isModLoaded("ftbquests")) {
			com.autotradutor.ftbquests.PonteFtbQuests.iniciar(motor);
			if (System.getenv("AUTOTRADUTOR_TESTE_MISSOES") != null) com.autotradutor.ftbquests.TesteMissoes.iniciar(motor);
		} else {
			Motor.LOGGER.info("FTB Quests não está instalado: nada de missões para traduzir.");
		}

		testeAutomaticoDoTurbo(motor);
		testeSairAoTerminar(motor);
		testeTelas(motor);
	}

	/**
	 * Só para teste (AUTOTRADUTOR_TESTE_TELAS=1): no menu principal, abre a tela do AutoTradutor e a tela "Apoie", tira
	 * uma captura de cada (screenshots/tela-autotradutor.png e tela-apoie.png) e fecha o jogo. Limite de 10 min.
	 */
	private static void testeTelas(Motor motor) {
		if (System.getenv("AUTOTRADUTOR_TESTE_TELAS") == null) return;
		Thread t = new Thread(() -> {
			try {
				Minecraft mc = Minecraft.getInstance();
				long limite = System.currentTimeMillis() + 10 * 60_000;
				while (!(mc.screen instanceof TitleScreen) && System.currentTimeMillis() < limite) Thread.sleep(500);
				Thread.sleep(3000);
				Screen menu = mc.screen;
				TelaTradutor tela = new TelaTradutor(menu, motor, false);
				mc.execute(() -> mc.setScreen(tela));
				Thread.sleep(2000);
				capturar(mc, "tela-autotradutor.png");
				mc.execute(() -> mc.setScreen(new TelaApoie(tela)));
				Thread.sleep(2000);
				capturar(mc, "tela-apoie.png");
				Thread.sleep(1000);
				Motor.LOGGER.info("[teste-telas] fechando o jogo; tela atual: {}", mc.screen == null ? "nenhuma" : mc.screen.getClass().getSimpleName());
				mc.execute(mc::stop);
			} catch (InterruptedException ignored) {
			}
		}, "AutoTradutor-teste-telas");
		t.setDaemon(true);
		t.start();
	}

	private static void capturar(Minecraft mc, String nome) throws InterruptedException {
		mc.execute(() -> net.minecraft.client.Screenshot.grab(mc.gameDirectory, nome, mc.getMainRenderTarget(),
				c -> Motor.LOGGER.info("[teste-telas] captura: {} ({})", nome, c.getString())));
		Thread.sleep(1000);
	}

	/**
	 * Só para teste (AUTOTRADUTOR_TESTE_SAIR=1): no menu principal, espera a tradução dos mods terminar e fecha o jogo,
	 * para o teste do .jar rodar sozinho. Limite de 15 min.
	 */
	private static void testeSairAoTerminar(Motor motor) {
		if (System.getenv("AUTOTRADUTOR_TESTE_SAIR") == null || System.getenv("AUTOTRADUTOR_TESTE_MISSOES") != null) return;
		Thread t = new Thread(() -> {
			try {
				Minecraft mc = Minecraft.getInstance();
				long limite = System.currentTimeMillis() + 15 * 60_000;
				while (!(mc.screen instanceof TitleScreen) && System.currentTimeMillis() < limite) Thread.sleep(500);
				Thread.sleep(5000);
				while (motor.status().traduzindo() && System.currentTimeMillis() < limite) Thread.sleep(1000);
				Thread.sleep(3000);
				Motor.LOGGER.info("[teste] {}: {}", System.currentTimeMillis() < limite ? "tradução terminada, fechando o jogo" : "LIMITE DE TEMPO, fechando o jogo",
						motor.status().resumo());
				mc.execute(mc::stop);
			} catch (InterruptedException ignored) {
			}
		}, "AutoTradutor-teste-sair");
		t.setDaemon(true);
		t.start();
	}

	/**
	 * Só para teste (AUTOTRADUTOR_TESTE_TURBO=segundos): no menu principal, liga a força total pela tela, mede o FPS e,
	 * depois dos segundos pedidos, simula o Esc e mede quanto o jogo levou para responder. Resultado no log.
	 */
	private static void testeAutomaticoDoTurbo(Motor motor) {
		String v = System.getenv("AUTOTRADUTOR_TESTE_TURBO");
		if (v == null || v.isBlank()) return;
		long segundos = Long.parseLong(v.strip());
		Thread t = new Thread(() -> {
			try {
				Minecraft mc = Minecraft.getInstance();
				while (!(mc.screen instanceof TitleScreen) || !motor.status().traduzindo() || motor.status().preparando()) Thread.sleep(200);
				Thread.sleep(3000);
				int[] fpsNormal = new int[5];
				for (int i = 0; i < 5; i++) { Thread.sleep(1000); fpsNormal[i] = mc.getFps(); }
				Motor.LOGGER.info("[teste] FPS no segundo plano (menu): {} | {}", java.util.Arrays.toString(fpsNormal), motor.status().resumo());
				Screen menu = mc.screen;
				mc.execute(() -> mc.setScreen(new TelaTradutor(menu, motor, true)));
				int[] fps = new int[(int) segundos];
				for (int i = 0; i < segundos; i++) { Thread.sleep(1000); fps[i] = mc.getFps(); }
				Motor.LOGGER.info("[teste] FPS durante a força total: {} | {}", java.util.Arrays.toString(fps), motor.status().resumo());
				long pedido = System.nanoTime();
				mc.execute(() -> {
					Motor.LOGGER.info("[teste] Esc atendido pelo jogo em {} ms", (System.nanoTime() - pedido) / 1_000_000);
					if (mc.screen instanceof TelaTradutor tela) tela.onClose();
				});
				Thread.sleep(3000);
				Motor.LOGGER.info("[teste] depois do Esc: tela = {}, turbo = {} | {}", mc.screen == null ? "nenhuma" : mc.screen.getClass().getSimpleName(),
						motor.turboLigado(), motor.status().resumo());
			} catch (InterruptedException ignored) {
			}
		}, "AutoTradutor-teste");
		t.setDaemon(true);
		t.start();
	}
}

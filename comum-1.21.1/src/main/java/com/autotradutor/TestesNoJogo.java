// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

/** Testes automáticos do .jar no jogo, ligados só por variáveis de ambiente AUTOTRADUTOR_TESTE_*; nunca no uso normal. */
final class TestesNoJogo {
	private TestesNoJogo() {}

	/**
	 * Só para teste (AUTOTRADUTOR_TESTE_TELAS=1): no menu principal, abre a tela do AutoTradutor e a tela "Apoie", tira
	 * uma captura de cada (screenshots/tela-autotradutor.png e tela-apoie.png) e fecha o jogo. Limite de 10 min.
	 */
	static void testeTelas(Motor motor) {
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
	static void testeSairAoTerminar(Motor motor) {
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
	static void testeAutomaticoDoTurbo(Motor motor) {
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

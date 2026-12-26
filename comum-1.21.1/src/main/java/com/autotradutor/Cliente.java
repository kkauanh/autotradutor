// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import com.autotradutor.ftbquests.PonteFtbQuests;
import com.autotradutor.ftbquests.TesteMissoes;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManager;

import java.nio.file.Path;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Tudo que o mod faz no Minecraft 1.21.1 e é igual em qualquer loader. A cola de cada loader (classe AutoTradutor de
 * fabric-1.21.1 e neoforge-1.21.1) só liga os eventos dele a estes métodos.
 */
final class Cliente {
	private final Motor motor;
	private final Idioma idioma;
	private final boolean comFtb;

	private Cliente(Motor motor, boolean comFtb) {
		this.motor = motor;
		this.idioma = new Idioma(motor);
		this.comFtb = comFtb;
	}

	/** null se o mod está desligado na config. comFtb: o FTB Quests está instalado? (Não é dependência.) */
	static Cliente criar(Path pastaConfig, boolean comFtb) {
		Motor motor = Motor.criar(pastaConfig.resolve(Motor.MOD_ID), new Motor.Jogo() {
			@Override
			public void injetar(Map<String, String> traduzidas) {
				Idioma.injetar(traduzidas);
			}

			@Override
			public void naThreadDoJogo(Runnable r) {
				Minecraft.getInstance().execute(r);
			}
		});
		if (motor == null) return null;
		Cliente c = new Cliente(motor, comFtb);
		if (comFtb) {
			PonteFtbQuests.iniciar(motor);
			if (System.getenv("AUTOTRADUTOR_TESTE_MISSOES") != null) TesteMissoes.iniciar(motor);
		} else {
			Motor.LOGGER.info("FTB Quests não está instalado: nada de missões para traduzir.");
		}
		TestesNoJogo.testeAutomaticoDoTurbo(motor);
		TestesNoJogo.testeSairAoTerminar(motor);
		TestesNoJogo.testeTelas(motor);
		return c;
	}

	/** A cada recarga de recursos (F3+T, troca de idioma...), depois do carregador de idiomas do jogo. */
	void aoRecarregar(ResourceManager rm) {
		idioma.processar(rm);
	}

	/** No fim de cada tick do cliente. */
	void tick(Minecraft mc) {
		// Defesa: há mods que trocam o idioma sem chamar o gancho de recarga.
		idioma.conferir(mc);
		if (comFtb) PonteFtbQuests.tick(mc);
	}

	/** Indicador no mundo; com um menu aberto, quem desenha é o indicadorNoMenu. */
	void indicadorNoMundo(GuiGraphics g) {
		if (motor.indicadorLigado() && Minecraft.getInstance().screen == null) Indicador.desenhar(g, motor.cantoIndicador());
	}

	/** Indicador nos menus (a tradução começa no menu principal). A tela própria já mostra o progresso. */
	void indicadorNoMenu(Screen tela, GuiGraphics g) {
		if (motor.indicadorLigado() && !(tela instanceof TelaTradutor)) Indicador.desenhar(g, motor.cantoIndicador());
	}

	/** Botão "AutoTradutor" da tela inicial e do menu de pause (no canto oposto ao do indicador); null nas outras telas. */
	Button botao(Screen tela) {
		if (!(tela instanceof TitleScreen) && !(tela instanceof PauseScreen)) return null;
		int x = motor.cantoIndicador().endsWith("direito") ? 4 : tela.width - 84;
		return Button.builder(Component.literal("AutoTradutor"),
				b -> Minecraft.getInstance().setScreen(new TelaTradutor(tela, motor, false))).bounds(x, 4, 80, 20).build();
	}

	/** Comandos do cliente (valem em mundo local e em servidor): /autotradutor turbo | normal | status */
	<S> LiteralArgumentBuilder<S> comandos(BiConsumer<S, Component> responder) {
		return LiteralArgumentBuilder.<S>literal("autotradutor")
				.executes(c -> responder(responder, c.getSource(), motor.status().resumo(), 1))
				.then(LiteralArgumentBuilder.<S>literal("status")
						.executes(c -> responder(responder, c.getSource(), motor.status().resumo(), 1)))
				.then(LiteralArgumentBuilder.<S>literal("turbo").executes(c -> {
					if (!motor.status().traduzindo()) return responder(responder, c.getSource(), "Nada para traduzir agora.", 0);
					// Depois que o chat fechar: a tela de progresso é a "trava" da força total.
					Minecraft mc = Minecraft.getInstance();
					mc.tell(() -> mc.setScreen(new TelaTradutor(null, motor, true)));
					return 1;
				}))
				.then(LiteralArgumentBuilder.<S>literal("normal").executes(c -> {
					motor.normal();
					return responder(responder, c.getSource(), "Segundo plano. " + motor.status().resumo(), 1);
				}));
	}

	private static <S> int responder(BiConsumer<S, Component> responder, S quem, String texto, int resultado) {
		responder.accept(quem, Component.literal("[AutoTradutor] " + texto));
		return resultado;
	}
}

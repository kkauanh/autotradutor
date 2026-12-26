// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Tela "AutoTradutor": progresso (X/Y, %), velocidade, tempo restante e as duas velocidades.
 * A força total só fica ligada enquanto esta tela está aberta: sair dela por qualquer caminho (Esc, botão,
 * outra tela por cima, desconectar) volta ao segundo plano. Num mundo local, o jogo fica pausado aqui.
 * No rodapé: o crédito do autor e do modelo, e o botão "Apoie".
 */
final class TelaTradutor extends Screen {
	private static final int VERDE = 0xFF55FF55, AMARELO = 0xFFFFFF55, CINZA = 0xFFAAAAAA, BRANCO = 0xFFFFFFFF;

	private final Screen anterior;
	private final Motor motor;
	/** Aberta pelo comando /autotradutor turbo: liga a força total ao abrir. */
	private boolean ligarAoAbrir;
	/** Como os botões estão montados agora, para remontar quando o estado muda. */
	private int layout = -1;
	private String aviso = "";

	TelaTradutor(Screen anterior, Motor motor, boolean ligarTurbo) {
		super(Component.literal("AutoTradutor"));
		this.anterior = anterior;
		this.motor = motor;
		this.ligarAoAbrir = ligarTurbo;
	}

	@Override
	protected void init() {
		if (ligarAoAbrir) {
			ligarAoAbrir = false;
			ligarTurbo();
		}
		montar();
	}

	/** 0 = nada a traduzir, 1 = segundo plano, 2 = força total. */
	private int estado() {
		Motor.Status st = motor.status();
		return !st.traduzindo() ? 0 : st.turbo() ? 2 : 1;
	}

	private void montar() {
		clearWidgets();
		layout = estado();
		// Rodapé: botão "Apoie", discreto, no canto (abre a tela com o Ko-fi e a chave Pix).
		addRenderableWidget(Button.builder(Component.literal("♥ Apoie"), b -> minecraft.setScreen(new TelaApoie(this)))
				.bounds(width - 66, height - 24, 60, 20).build());
		int cx = width / 2, y = height / 2 + 30;
		if (layout == 2) {
			addRenderableWidget(Button.builder(Component.literal("Cancelar e voltar ao segundo plano"), b -> voltarAoNormal())
					.bounds(cx - 130, y, 260, 20).build());
			return;
		}
		Button turbo = Button.builder(Component.literal("Força total (trava o jogo)"), b -> ligarTurbo())
				.bounds(cx - 155, y, 150, 20).build();
		turbo.active = layout == 1;
		addRenderableWidget(turbo);
		Button normal = Button.builder(Component.literal("Segundo plano"), b -> {}).bounds(cx + 5, y, 150, 20).build();
		normal.active = false; // é o modo em que já está
		addRenderableWidget(normal);
		addRenderableWidget(Button.builder(Component.literal("Voltar"), b -> onClose()).bounds(cx - 100, y + 26, 200, 20).build());
	}

	private void ligarTurbo() {
		aviso = motor.ligarTurbo() ? "" : "Nada para traduzir agora.";
	}

	private void voltarAoNormal() {
		motor.normal();
		onClose();
	}

	@Override
	public void tick() {
		if (estado() != layout) {
			if (layout == 2 && estado() == 0) aviso = "Tradução concluída! Voltou ao segundo plano sozinho.";
			montar();
		}
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta); // na 1.21.1 isto desenha também o fundo, então vem antes do texto
		int cx = width / 2, y = height / 2 - 62;
		g.drawCenteredString(font, title, cx, y, BRANCO);
		Motor.Status st = motor.status();
		if (!st.traduzindo()) {
			g.drawCenteredString(font, aviso.isEmpty() ? "Nada para traduzir agora: tudo já está traduzido ou no cache." : aviso, cx, y + 24, VERDE);
		} else {
			g.drawCenteredString(font, st.linhaProgresso(), cx, y + 18, BRANCO);
			int bw = 260, bx = cx - bw / 2, by = y + 31;
			g.fill(bx, by, bx + bw, by + 5, 0xFF404040);
			g.fill(bx, by, bx + (int) (bw * Math.min(1.0, st.feitos() / (double) Math.max(1, st.total()))), by + 5, VERDE);
			g.drawCenteredString(font, st.linhaVelocidade(), cx, y + 42, CINZA);
			g.drawCenteredString(font, "Modo: " + st.linhaModo(), cx, y + 56, st.turbo() ? AMARELO : CINZA);
			if (st.turbo()) {
				g.drawCenteredString(font, "O jogo fica travado enquanto a força total estiver ligada.", cx, y + 74, AMARELO);
				g.drawCenteredString(font, "Esc ou o botão abaixo voltam ao segundo plano na hora.", cx, y + 85, AMARELO);
			} else {
				g.drawCenteredString(font, "Segundo plano: dá para jogar enquanto traduz.", cx, y + 74, CINZA);
				g.drawCenteredString(font, "Força total: usa o processador todo (o jogo trava até você voltar).", cx, y + 85, CINZA);
			}
		}
		TelaApoie.rodape(g, font, height);
	}

	@Override
	public boolean isPauseScreen() {
		return true;
	}

	@Override
	public void onClose() {
		motor.normal();
		minecraft.setScreen(anterior);
	}

	/** Qualquer saída desta tela desliga a força total (a tela é a "trava" do turbo). */
	@Override
	public void removed() {
		motor.normal();
	}
}

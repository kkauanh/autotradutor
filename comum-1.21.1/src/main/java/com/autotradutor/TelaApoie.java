// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Tela "Apoie", aberta pelo botão no rodapé da tela do AutoTradutor. Só mostra os links: o Ko-fi abre no navegador
 * depois da confirmação do próprio Minecraft, e a chave Pix é copiada para a área de transferência. O mod nunca
 * processa pagamento nem abre nada sozinho.
 */
final class TelaApoie extends Screen {
	private static final int VERDE = 0xFF55FF55, AMARELO = 0xFFFFFF55, CINZA = 0xFFAAAAAA, BRANCO = 0xFFFFFFFF;

	private final Screen anterior;
	private String aviso = "";

	TelaApoie(Screen anterior) {
		super(Component.literal("Apoie o AutoTradutor"));
		this.anterior = anterior;
	}

	@Override
	protected void init() {
		int cx = width / 2, y = height / 2 + 34;
		addRenderableWidget(Button.builder(Component.literal("Abrir o Ko-fi"), b -> abrirKofi()).bounds(cx - 155, y, 150, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Copiar a chave Pix"), b -> {
			minecraft.keyboardHandler.setClipboard(Creditos.PIX);
			aviso = "Chave Pix copiada! É só colar no app do seu banco.";
		}).bounds(cx + 5, y, 150, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Voltar"), b -> onClose()).bounds(cx - 100, y + 26, 200, 20).build());
	}

	/** Confirmação do próprio Minecraft ("Abrir / Copiar / Cancelar") e depois volta para esta tela. */
	private void abrirKofi() {
		minecraft.setScreen(new ConfirmLinkScreen(abrir -> {
			if (abrir) Util.getPlatform().openUri(Creditos.KOFI);
			minecraft.setScreen(this);
		}, Creditos.KOFI, true));
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta); // na 1.21.1 isto desenha também o fundo, então vem antes do texto
		int cx = width / 2, y = height / 2 - 72;
		g.drawCenteredString(font, title, cx, y, BRANCO);
		g.drawCenteredString(font, "O AutoTradutor é grátis e feito por uma pessoa só.", cx, y + 20, BRANCO);
		g.drawCenteredString(font, "Se ele te ajudou, considere apoiar o projeto.", cx, y + 32, CINZA);
		g.drawCenteredString(font, "Doação voluntária: não dá vantagem no jogo.", cx, y + 44, CINZA);
		g.drawCenteredString(font, "Ko-fi (cartão / PayPal): ko-fi.com/kkauanh", cx, y + 64, BRANCO);
		g.drawCenteredString(font, "Pix (chave aleatória):", cx, y + 78, BRANCO);
		g.drawCenteredString(font, Creditos.PIX, cx, y + 90, AMARELO);
		if (!aviso.isEmpty()) g.drawCenteredString(font, aviso, cx, height / 2 + 86, VERDE);
		rodape(g, font, height);
	}

	/**
	 * Crédito do autor e do modelo, discreto no canto inferior esquerdo. Tem que ficar visível na tela do AutoTradutor:
	 * é o termo adicional da licença (NOTICE.md).
	 */
	static void rodape(GuiGraphics g, Font font, int height) {
		g.drawString(font, Creditos.CREDITO, 6, height - 22, CINZA);
		g.drawString(font, Creditos.MODELO, 6, height - 11, CINZA);
	}

	@Override
	public boolean isPauseScreen() {
		return true;
	}

	@Override
	public void onClose() {
		minecraft.setScreen(anterior);
	}
}

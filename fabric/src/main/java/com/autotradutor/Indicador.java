// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Indicador discreto de progresso num canto da tela: no mundo (HUD) e nos menus (a tradução começa no menu principal). */
final class Indicador {
	private static final int MARGEM = 4, PAD = 3, LARGURA_MIN = 120, ALTURA_BARRA = 3;

	static void registrar(String canto) {
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(Motor.MOD_ID, "progresso"), g -> {
			if (Minecraft.getInstance().gui.screen() == null) desenhar(g, canto); // com tela aberta, quem desenha é o evento abaixo
		});
		ScreenEvents.AFTER_INIT.register((mc, tela, w, h) -> ScreenEvents.afterExtract(tela).register((t, g) -> desenhar(g, canto)));
	}

	private static void desenhar(GuiGraphicsExtractor g, String canto) {
		String texto = Progresso.texto(System.currentTimeMillis());
		if (texto == null) return;
		Font font = Minecraft.getInstance().font;
		int w = Math.max(LARGURA_MIN, font.width(texto)) + 2 * PAD;
		int h = font.lineHeight + 2 + ALTURA_BARRA + 2 * PAD;
		int x = canto.endsWith("direito") ? g.guiWidth() - w - MARGEM : MARGEM;
		int y = canto.startsWith("inferior") ? g.guiHeight() - h - MARGEM : MARGEM;

		g.fill(x, y, x + w, y + h, 0x90000000);
		g.text(font, texto, x + PAD, y + PAD, 0xFFFFFFFF, true);
		int by = y + PAD + font.lineHeight + 2, bw = w - 2 * PAD;
		g.fill(x + PAD, by, x + PAD + bw, by + ALTURA_BARRA, 0xFF404040);
		g.fill(x + PAD, by, x + PAD + (int) (bw * Progresso.fracao()), by + ALTURA_BARRA, 0xFF55FF55);
	}
}

// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Entrada da versão NeoForge 1.21.1: só liga os eventos do NeoForge ao Cliente (comum-1.21.1/).
 * Só no cliente: num servidor dedicado esta classe nem é carregada.
 */
@Mod(value = Motor.MOD_ID, dist = Dist.CLIENT)
public final class AutoTradutor {
	public AutoTradutor(IEventBus modBus) {
		Cliente cliente = Cliente.criar(FMLPaths.CONFIGDIR.get(), ModList.get().isLoaded("ftbquests"));
		if (cliente == null) return;

		// Os ouvintes dos mods entram depois dos do jogo, então este roda depois do carregador de idiomas.
		modBus.addListener((RegisterClientReloadListenersEvent e) ->
				e.registerReloadListener((ResourceManagerReloadListener) cliente::aoRecarregar));

		IEventBus jogo = NeoForge.EVENT_BUS;
		jogo.addListener((ClientTickEvent.Post e) -> cliente.tick(Minecraft.getInstance()));
		jogo.addListener((RenderGuiEvent.Post e) -> cliente.indicadorNoMundo(e.getGuiGraphics()));
		jogo.addListener((ScreenEvent.Render.Post e) -> cliente.indicadorNoMenu(e.getScreen(), e.getGuiGraphics()));
		jogo.addListener((ScreenEvent.Init.Post e) -> {
			Button botao = cliente.botao(e.getScreen());
			if (botao != null) e.addListener(botao);
		});
		jogo.addListener((RegisterClientCommandsEvent e) -> e.getDispatcher().register(
				cliente.<CommandSourceStack>comandos((quem, texto) -> quem.sendSuccess(() -> texto, false))));
	}
}

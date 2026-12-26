// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;

/** Liga os eventos do Forge 1.20.1 ao Cliente. Separada da entrada porque só pode ser carregada no cliente. */
final class EventosForge {
	private EventosForge() {}

	static void ligar() {
		Cliente cliente = Cliente.criar(FMLPaths.CONFIGDIR.get(), ModList.get().isLoaded("ftbquests"));
		if (cliente == null) return;

		// Os ouvintes dos mods entram depois dos do jogo, então este roda depois do carregador de idiomas.
		FMLJavaModLoadingContext.get().getModEventBus().addListener((RegisterClientReloadListenersEvent e) ->
				e.registerReloadListener((ResourceManagerReloadListener) cliente::aoRecarregar));

		IEventBus jogo = MinecraftForge.EVENT_BUS;
		jogo.addListener((TickEvent.ClientTickEvent e) -> {
			if (e.phase == TickEvent.Phase.END) cliente.tick(Minecraft.getInstance());
		});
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

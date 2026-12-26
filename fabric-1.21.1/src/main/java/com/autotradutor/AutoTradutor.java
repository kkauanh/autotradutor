// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourceReloadListenerKeys;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.Button;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.Collection;
import java.util.Set;

/** Entrada da versão Fabric 1.21.1: só liga os eventos do Fabric ao Cliente (comum-1.21.1/). Só no cliente. */
public final class AutoTradutor implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		FabricLoader loader = FabricLoader.getInstance();
		Cliente cliente = Cliente.criar(loader.getConfigDir(), loader.isModLoaded("ftbquests"));
		if (cliente == null) return;

		ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new Recarga(cliente));
		ClientTickEvents.END_CLIENT_TICK.register(cliente::tick);
		HudRenderCallback.EVENT.register((g, delta) -> cliente.indicadorNoMundo(g));
		ScreenEvents.AFTER_INIT.register((mc, tela, w, h) -> {
			ScreenEvents.afterRender(tela).register((t, g, x, y, delta) -> cliente.indicadorNoMenu(t, g));
			Button botao = cliente.botao(tela);
			if (botao != null) Screens.getButtons(tela).add(botao);
		});
		ClientCommandRegistrationCallback.EVENT.register((d, ctx) ->
				d.register(cliente.<FabricClientCommandSource>comandos(FabricClientCommandSource::sendFeedback)));
	}

	/** Roda depois do carregador de idiomas do próprio jogo, a cada recarga de recursos. */
	private record Recarga(Cliente cliente) implements SimpleSynchronousResourceReloadListener {
		private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Motor.MOD_ID, "traducoes");

		@Override
		public ResourceLocation getFabricId() {
			return ID;
		}

		@Override
		public Collection<ResourceLocation> getFabricDependencies() {
			return Set.of(ResourceReloadListenerKeys.LANGUAGES);
		}

		@Override
		public void onResourceManagerReload(ResourceManager rm) {
			cliente.aoRecarregar(rm);
		}
	}
}

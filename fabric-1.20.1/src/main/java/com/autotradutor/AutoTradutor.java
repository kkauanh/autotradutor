package com.autotradutor;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackType;

import java.nio.file.Path;
import java.util.Map;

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
			ScreenEvents.AFTER_INIT.register((mc, tela, w, h) ->
					ScreenEvents.afterRender(tela).register((t, g, x, y, delta) -> Indicador.desenhar(g, canto)));
		}
	}
}

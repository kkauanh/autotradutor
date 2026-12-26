// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.ResourceReloaderKeys;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;

import java.nio.file.Path;

/** Entrada da versão Fabric (Minecraft 26.4). O motor está em nucleo/; aqui só a cola com o jogo. */
public class AutoTradutor implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		Path pasta = FabricLoader.getInstance().getConfigDir().resolve(Motor.MOD_ID);
		Motor motor = Motor.criar(pasta, new Motor.Jogo() {
			@Override
			public void injetar(java.util.Map<String, String> traduzidas) {
				Idioma.injetar(traduzidas);
			}

			@Override
			public void naThreadDoJogo(Runnable r) {
				Minecraft.getInstance().execute(r);
			}
		});
		if (motor == null) return;

		// Roda depois do carregamento de idiomas do jogo, a cada recarga de recursos (F3+T, troca de idioma...).
		Identifier id = Identifier.fromNamespaceAndPath(Motor.MOD_ID, "traducoes");
		ResourceLoader rl = ResourceLoader.get(PackType.CLIENT_RESOURCES);
		rl.registerReloadListener(id, new Idioma(motor));
		rl.addListenerOrdering(ResourceReloaderKeys.Client.LANGUAGES, id);
		if (motor.indicadorLigado()) Indicador.registrar(motor.cantoIndicador());
	}
}

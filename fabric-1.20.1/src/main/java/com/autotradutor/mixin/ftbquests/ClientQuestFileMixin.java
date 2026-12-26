// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor.mixin.ftbquests;

import com.autotradutor.ftbquests.PonteFtbQuests;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * As missões chegaram ao jogador: do arquivo local (mundo solo e anfitrião do LAN, pelo servidor interno) ou pela
 * rede (quem entra no LAN ou num servidor). Nos dois casos o FTB passa por aqui. Só lê; não muda nada.
 */
@Mixin(value = ClientQuestFile.class, remap = false)
public abstract class ClientQuestFileMixin {
	@Inject(method = "syncFromServer", at = @At("TAIL"))
	private static void autotradutor$missoesChegaram(CallbackInfo ci) {
		PonteFtbQuests.aoSincronizar();
	}
}

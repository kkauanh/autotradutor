// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor.mixin.ftbquests;

import com.autotradutor.ftbquests.PonteFtbQuests;
import dev.ftb.mods.ftbquests.quest.translation.TranslationManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Uma tabela de idioma das missões chegou ao jogador (vem depois das missões). Só avisa; não muda nada. */
@Mixin(value = TranslationManager.class, remap = false)
public abstract class TranslationManagerMixin {
	@Inject(method = "syncTableFromServer", at = @At("TAIL"))
	private void autotradutor$tabelaChegou(CallbackInfo ci) {
		PonteFtbQuests.aoSincronizar();
	}
}

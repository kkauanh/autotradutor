// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor.mixin.ftbquests;

import com.autotradutor.ftbquests.PonteFtbQuests;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.translation.TranslationKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Título de missões, capítulos, grupos, tarefas e recompensas: só o texto exibido muda; o cru (editor, arquivos) não. */
@Mixin(value = QuestObjectBase.class, remap = false)
public abstract class QuestObjectBaseMixin {
	@Redirect(method = "getTitle", at = @At(value = "INVOKE", target = "Ldev/ftb/mods/ftbquests/quest/QuestObjectBase;getRawTitle()Ljava/lang/String;"))
	private String autotradutor$titulo(QuestObjectBase objeto) {
		return PonteFtbQuests.texto(objeto, TranslationKey.TITLE, objeto.getRawTitle());
	}
}

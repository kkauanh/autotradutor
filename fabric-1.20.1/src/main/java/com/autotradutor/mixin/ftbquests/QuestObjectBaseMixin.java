// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor.mixin.ftbquests;

import com.autotradutor.ftbquests.PonteFtbQuests;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Título de missões, capítulos, grupos, tarefas e recompensas: quando o FTB monta o título para exibir, lê a
 * tradução no lugar do texto cru. O texto cru (rawTitle) continua em inglês: editor e arquivos não mudam.
 */
@Mixin(value = QuestObjectBase.class, remap = false)
public abstract class QuestObjectBaseMixin {
	@Redirect(method = "getTitle", at = @At(value = "FIELD", target = "Ldev/ftb/mods/ftbquests/quest/QuestObjectBase;rawTitle:Ljava/lang/String;", opcode = Opcodes.GETFIELD))
	private String autotradutor$titulo(QuestObjectBase objeto) {
		return PonteFtbQuests.texto(objeto, objeto.getRawTitle());
	}
}

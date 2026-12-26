// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor.mixin.ftbquests;

import com.autotradutor.ftbquests.PonteFtbQuests;
import dev.ftb.mods.ftbquests.quest.Quest;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/** Subtítulo e descrição da missão: o FTB monta o texto exibido a partir da tradução (linha a linha). */
@Mixin(value = Quest.class, remap = false)
public abstract class QuestMixin {
	@Redirect(method = "getSubtitle", at = @At(value = "FIELD", target = "Ldev/ftb/mods/ftbquests/quest/Quest;rawSubtitle:Ljava/lang/String;", opcode = Opcodes.GETFIELD))
	private String autotradutor$subtitulo(Quest missao) {
		return PonteFtbQuests.texto(missao, missao.getRawSubtitle());
	}

	@Redirect(method = "getDescription", at = @At(value = "FIELD", target = "Ldev/ftb/mods/ftbquests/quest/Quest;rawDescription:Ljava/util/List;", opcode = Opcodes.GETFIELD))
	private List<String> autotradutor$descricao(Quest missao) {
		return PonteFtbQuests.linhas(missao, missao.getRawDescription());
	}
}

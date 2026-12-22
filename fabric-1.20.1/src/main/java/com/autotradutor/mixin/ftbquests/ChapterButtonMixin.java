package com.autotradutor.mixin.ftbquests;

import com.autotradutor.ftbquests.PonteFtbQuests;
import dev.ftb.mods.ftbquests.quest.Chapter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/** Subtítulo do capítulo (a dica na lista de capítulos do livro). */
@Mixin(targets = "dev.ftb.mods.ftbquests.client.gui.quests.ChapterPanel$ChapterButton", remap = false)
public abstract class ChapterButtonMixin {
	@Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Ldev/ftb/mods/ftbquests/quest/Chapter;getRawSubtitle()Ljava/util/List;"))
	private List<String> autotradutor$subtituloDoCapitulo(Chapter capitulo) {
		return PonteFtbQuests.linhas(capitulo, capitulo.getRawSubtitle());
	}
}

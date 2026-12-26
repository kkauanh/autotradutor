// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor.ftbquests;

import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Liga os Mixins do FTB Quests só quando o FTB Quests está instalado. Sem ele, nenhuma classe do FTB é tocada nem
 * carregada, e o AutoTradutor segue como sempre (o FTB Quests NÃO é dependência).
 */
public final class PluginMixinFtb implements IMixinConfigPlugin {
	static final String MOD_FTB_QUESTS = "ftbquests";

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return LoadingModList.get().getModFileById(MOD_FTB_QUESTS) != null;
	}

	@Override
	public void onLoad(String mixinPackage) {}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}

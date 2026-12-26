// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** Entrada da versão Forge 1.20.1. Só no cliente: num servidor dedicado não faz nada e não carrega nada. */
@Mod(Motor.MOD_ID)
public final class AutoTradutor {
	public AutoTradutor() {
		if (FMLEnvironment.dist == Dist.CLIENT) EventosForge.ligar();
	}
}

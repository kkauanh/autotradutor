// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import static com.autotradutor.Motor.LOGGER;

/**
 * Cola com o sistema de idioma do Minecraft 1.21.1 (Fabric e NeoForge). Depois de cada carga de idiomas, lê en_us e
 * pt_br de todos os mods e pacotes, entrega ao motor, e acrescenta as traduções no idioma carregado. Confere também a
 * cada tick se outro mod de idioma trocou o idioma sem passar pela recarga.
 * O campo ClientLanguage.storage é liberado por access widener (Fabric) ou access transformer (NeoForge).
 */
final class Idioma {
	private static boolean avisouIncompativel;

	private final Motor motor;
	/** O idioma carregado da última vez que processamos (o jogo cria um objeto novo a cada carga). */
	private Language processado;
	private String ultimoCodigo;

	Idioma(Motor motor) {
		this.motor = motor;
	}

	/** A cada tick: o idioma carregado mudou sem passar pela recarga? (Mods de idioma fazem isso.) */
	void conferir(Minecraft mc) {
		if (processado == null || mc.getOverlay() != null) return; // antes da 1ª carga, ou recarga em andamento
		if (Language.getInstance() == processado) return;
		if ("pt_br".equals(mc.getLanguageManager().getSelected())) {
			LOGGER.info("O idioma mudou para pt_br sem passar pelo AutoTradutor (outro mod de idioma?); processando agora.");
		}
		processar(mc.getResourceManager());
	}

	/** Chamado pelo loader depois do carregador de idiomas do próprio jogo, a cada recarga de recursos. */
	void processar(ResourceManager rm) {
		Minecraft mc = Minecraft.getInstance();
		processado = Language.getInstance();
		String codigo = mc.getLanguageManager().getSelected();
		if (!"pt_br".equals(codigo)) {
			motor.parar();
			if (!codigo.equals(ultimoCodigo)) LOGGER.info("Idioma do jogo é {}; nada a traduzir (só atuo em pt_br).", codigo);
			ultimoCodigo = codigo;
			return;
		}
		ultimoCodigo = codigo;
		try {
			Map<String, String> en = ler(rm, "en_us");
			Map<String, String> pt = ler(rm, "pt_br");
			motor.processar(en, pt, lerVanilla(rm, "en_us"), lerVanilla(rm, "pt_br"));
		} catch (RuntimeException e) {
			LOGGER.error("Erro ao ler os idiomas; o jogo segue em inglês nos textos sem tradução.", e);
		}
	}

	/** lang/CODIGO.json de todos os mods e pacotes ativos, na mesma ordem de prioridade do jogo. */
	private static Map<String, String> ler(ResourceManager rm, String codigo) {
		Map<String, String> m = new HashMap<>();
		for (String ns : rm.getNamespaces()) {
			for (Resource r : rm.getResourceStack(ResourceLocation.fromNamespaceAndPath(ns, "lang/" + codigo + ".json"))) carregar(r, m);
		}
		return m;
	}

	/** lang/CODIGO.json só do Minecraft (pacote "vanilla"), sem pacotes de recursos por cima. */
	private static Map<String, String> lerVanilla(ResourceManager rm, String codigo) {
		Map<String, String> m = new HashMap<>();
		for (Resource r : rm.getResourceStack(ResourceLocation.withDefaultNamespace("lang/" + codigo + ".json"))) {
			if ("vanilla".equals(r.sourcePackId())) carregar(r, m);
		}
		return m;
	}

	private static void carregar(Resource r, Map<String, String> m) {
		try (InputStream in = r.open()) {
			Language.loadFromJson(in, (chave, texto) -> m.put(chave, texto));
		} catch (Exception e) {
			LOGGER.warn("Arquivo de idioma ilegível no pacote {}: {}", r.sourcePackId(), e.getMessage());
		}
	}

	/** Mapa nosso (mutável) no lugar do mapa imutável do jogo; o jogo cria outro na próxima carga. */
	private static final class Textos extends HashMap<String, String> {
		Textos(Map<String, String> m) {
			super(m);
		}
	}

	/** Acrescenta traduções ao idioma carregado. Só na thread do jogo. */
	static void injetar(Map<String, String> traduzidas) {
		if (Language.getInstance() instanceof ClientLanguage cl) {
			if (!(cl.storage instanceof Textos)) cl.storage = new Textos(cl.storage);
			cl.storage.putAll(traduzidas);
		} else if (!avisouIncompativel) {
			avisouIncompativel = true;
			LOGGER.warn("O idioma carregado não é o padrão do Minecraft ({}); outro mod substituiu o sistema de idioma e não consigo injetar as traduções.",
					Language.getInstance().getClass().getName());
		}
	}
}

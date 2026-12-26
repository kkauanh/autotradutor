// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.autotradutor.Motor.LOGGER;

/**
 * config/autotradutor/config.json. Campos que faltam ficam com o valor padrão (e são acrescentados ao arquivo);
 * arquivo com erro: avisa no log, usa os padrões e NÃO sobrescreve o que o usuário escreveu.
 */
final class Config {
	static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	boolean ativo = true;
	String modeloUrl = "https://huggingface.co/Kkauanh/autotradutor-opus-mt-en-pt/resolve/main/";
	String idiomaDestino = "pt";
	/** Núcleos de CPU para o tradutor. 0 = automático (um quarto dos núcleos). */
	int threads = 0;
	/** Força total: quantos textos ao mesmo tempo. 0 = automático (núcleos / threads, entre 2 e 8). */
	int turboParalelo = 0;
	/**
	 * Modo rápido do tradutor (KV-cache, cruzado.onnx + decoder-kv.onnx): "sim", "nao" ou "auto" (o padrão do mod,
	 * RAPIDO_POR_PADRAO). "auto" deixa uma versão nova do mod mudar o padrão sem mexer no arquivo de quem já tem.
	 */
	String modoRapido = "auto";
	/**
	 * O que "auto" significa nesta versão: ligado. Prova de paridade (2000 textos do Prominence): 83,5% iguais ao
	 * modo normal, e a mesma qualidade (iguais ao modelo sem compressão: normal 83,7%, rápido 84,0%); 3x mais rápido.
	 */
	static final boolean RAPIDO_POR_PADRAO = true;
	boolean indicador = true;
	String cantoIndicador = "superior_esquerdo";
	boolean revisaoOnline = false;
	String emailMyMemory = "";

	static Config carregar(Path arquivo) {
		Config padrao = new Config();
		try {
			if (Files.notExists(arquivo)) {
				Files.createDirectories(arquivo.getParent());
				Files.writeString(arquivo, GSON.toJson(padrao));
				return padrao;
			}
			String texto = Files.readString(arquivo);
			JsonObject lido = JsonParser.parseString(texto).getAsJsonObject();
			Config c = GSON.fromJson(lido, Config.class);
			if (c == null) return padrao;
			if (faltaCampo(lido)) Files.writeString(arquivo, GSON.toJson(c)); // acrescenta os campos novos
			return c.conferido();
		} catch (IOException | JsonParseException | IllegalStateException e) {
			LOGGER.error("config.json com erro ({}). Usando os valores padrão; o arquivo não foi alterado.", e.getMessage());
			return padrao;
		}
	}

	private static boolean faltaCampo(JsonObject lido) {
		for (Field f : Config.class.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers())) continue;
			if (!lido.has(f.getName())) return true;
		}
		return false;
	}

	/** Valores nulos ou absurdos voltam ao padrão. */
	private Config conferido() {
		Config p = new Config();
		if (modeloUrl == null || modeloUrl.isBlank()) modeloUrl = p.modeloUrl;
		if (!modeloUrl.endsWith("/")) modeloUrl += "/";
		if (idiomaDestino == null || idiomaDestino.isBlank()) idiomaDestino = p.idiomaDestino;
		if (threads < 0) threads = 0;
		if (turboParalelo < 0) turboParalelo = 0;
		if (cantoIndicador == null || !cantoIndicador.matches("(superior|inferior)_(esquerdo|direito)")) cantoIndicador = p.cantoIndicador;
		if (emailMyMemory == null) emailMyMemory = "";
		if (modoRapido == null || !modoRapido.matches("auto|sim|nao")) modoRapido = p.modoRapido;
		return this;
	}

	boolean rapido() {
		return modoRapido.equals("auto") ? RAPIDO_POR_PADRAO : modoRapido.equals("sim");
	}

	int threadsEfetivas() {
		return threads > 0 ? threads : Math.max(1, Runtime.getRuntime().availableProcessors() / 4);
	}
}

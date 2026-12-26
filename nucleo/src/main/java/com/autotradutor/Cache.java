// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import static com.autotradutor.Motor.LOGGER;

/**
 * Cache em disco das traduções do modelo: hash do texto em inglês -> português.
 * "" = o modelo falhou nesse texto (fica em inglês, não tenta de novo).
 * <p>
 * Versionado: quando o jeito de traduzir muda (ex.: entrou o glossário), VERSAO sobe e o cache antigo
 * é guardado como cache-pt.json.vN e refeito. Arquivo ilegível vira cache-pt.json.corrompido.
 * Pode ser lido e escrito de threads diferentes (jogo e tradutor).
 */
final class Cache {
	static final int VERSAO = 2;

	private final Path arquivo;
	private final Map<String, String> traducoes = new ConcurrentHashMap<>();

	Cache(Path arquivo) {
		this.arquivo = arquivo;
		if (Files.notExists(arquivo)) return;
		try {
			JsonObject j = JsonParser.parseString(Files.readString(arquivo)).getAsJsonObject();
			int versao = j.has("versao") ? j.get("versao").getAsInt() : 0;
			if (versao != VERSAO) {
				Path velho = irmao(".v" + versao);
				Files.move(arquivo, velho, StandardCopyOption.REPLACE_EXISTING);
				LOGGER.info("Cache de uma versão antiga do mod (v{}): guardado como {} e será refeito.", versao, velho.getFileName());
				return;
			}
			for (Map.Entry<String, JsonElement> e : j.getAsJsonObject("traducoes").entrySet()) {
				traducoes.put(e.getKey(), e.getValue().getAsString());
			}
		} catch (IOException | JsonParseException | IllegalStateException | ClassCastException | UnsupportedOperationException e) {
			traducoes.clear();
			try {
				Path ruim = irmao(".corrompido");
				Files.move(arquivo, ruim, StandardCopyOption.REPLACE_EXISTING);
				LOGGER.error("Cache ilegível ({}): guardado como {} e começando do zero.", e.getMessage(), ruim.getFileName());
			} catch (IOException ex) {
				LOGGER.error("Cache ilegível e não consegui guardar uma cópia: {}", ex.getMessage());
			}
		}
	}

	private Path irmao(String sufixo) {
		return arquivo.resolveSibling(arquivo.getFileName() + sufixo);
	}

	/** Tradução guardada; "" = rejeitada antes; null = nunca vista. */
	String get(String ingles) {
		return traducoes.get(hash(ingles));
	}

	void put(String ingles, String pt) {
		traducoes.put(hash(ingles), pt);
	}

	int tamanho() {
		return traducoes.size();
	}

	/** Grava num arquivo temporário e troca de uma vez: o cache nunca fica pela metade se o jogo fechar. */
	synchronized void salvar() {
		JsonObject j = new JsonObject();
		j.addProperty("versao", VERSAO);
		JsonObject t = new JsonObject();
		new TreeMap<>(traducoes).forEach(t::addProperty);
		j.add("traducoes", t);
		try {
			Files.createDirectories(arquivo.getParent());
			Path tmp = irmao(".tmp");
			Files.writeString(tmp, Config.GSON.toJson(j));
			Files.move(tmp, arquivo, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			LOGGER.error("Não consegui gravar o cache: {}", e.getMessage());
		}
	}

	/** SHA-256 do texto, 128 bits em hexadecimal. */
	static String hash(String s) {
		try {
			byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
			StringBuilder sb = new StringBuilder(32);
			for (int i = 0; i < 16; i++) sb.append(String.format("%02x", d[i]));
			return sb.toString();
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}

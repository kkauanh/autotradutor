// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tokenizador SentencePiece (unigram) do Marian, em Java puro.
 * Transforma texto em números (ids) que o modelo entende, e ids de volta em texto.
 * O arquivo tokenizer.json é gerado junto com o modelo ONNX.
 */
final class Tokenizador {
	private final Map<String, Float> pecas = new HashMap<>();
	private final Map<String, Integer> vocab = new HashMap<>();
	private final String[] porId;
	private final int maxPeca;
	private final float unkScore;
	final int pad, eos, unk, lang;

	Tokenizador(Path arquivo) throws IOException {
		JsonObject j = JsonParser.parseString(Files.readString(arquivo)).getAsJsonObject();
		int max = 0;
		for (JsonElement e : j.getAsJsonArray("source_pieces")) {
			JsonArray p = e.getAsJsonArray();
			String peca = p.get(0).getAsString();
			pecas.put(peca, p.get(1).getAsFloat());
			max = Math.max(max, peca.length());
		}
		maxPeca = max;
		int maiorId = 0;
		for (Map.Entry<String, JsonElement> e : j.getAsJsonObject("vocab").entrySet()) {
			int id = e.getValue().getAsInt();
			vocab.put(e.getKey(), id);
			maiorId = Math.max(maiorId, id);
		}
		porId = new String[maiorId + 1];
		vocab.forEach((k, v) -> porId[v] = k);
		unkScore = j.get("unk_score").getAsFloat();
		pad = j.get("pad").getAsInt();
		eos = j.get("eos").getAsInt();
		unk = j.get("unk").getAsInt();
		lang = j.get("lang").getAsInt();
	}

	/** Texto -> ids, no formato ">>pob<< texto </s>". */
	int[] codificar(String texto) {
		// Normalização "nmt_nfkc" do SentencePiece: NFKC, espaços repetidos viram um só.
		String t = Normalizer.normalize(texto, Normalizer.Form.NFKC).replaceAll("[\\s\\p{Z}]+", " ").strip();
		List<Integer> ids = new ArrayList<>();
		ids.add(lang);
		if (!t.isEmpty()) {
			// Como o MarianTokenizer: a peça (mesmo a que o SentencePiece não conhece, ex.: "ç") é procurada no vocabulário.
			for (String peca : segmentar("▁" + t.replace(' ', '▁'))) {
				ids.add(vocab.getOrDefault(peca, unk));
			}
		}
		ids.add(eos);
		return ids.stream().mapToInt(Integer::intValue).toArray();
	}

	/** Viterbi do unigram: escolhe a divisão em peças com maior pontuação total. Desconhecidos seguidos viram uma peça só. */
	private List<String> segmentar(String s) {
		int n = s.length();
		double[] melhor = new double[n + 1];
		int[] inicio = new int[n + 1];
		boolean[] desconhecido = new boolean[n + 1];
		java.util.Arrays.fill(melhor, Double.NEGATIVE_INFINITY);
		melhor[0] = 0;
		for (int i = 0; i < n; i++) {
			if (melhor[i] == Double.NEGATIVE_INFINITY) continue;
			if (Character.isLowSurrogate(s.charAt(i))) continue;
			boolean achou = false;
			for (int fim = i + 1; fim <= Math.min(n, i + maxPeca); fim++) {
				Float sc = pecas.get(s.substring(i, fim));
				if (sc == null) continue;
				achou = achou || fim == i + Character.charCount(s.codePointAt(i));
				if (melhor[i] + sc > melhor[fim]) {
					melhor[fim] = melhor[i] + sc;
					inicio[fim] = i;
					desconhecido[fim] = false;
				}
			}
			if (!achou) { // nenhum caractere conhecido aqui: vira <unk>
				int fim = i + Character.charCount(s.codePointAt(i));
				if (melhor[i] + unkScore > melhor[fim]) {
					melhor[fim] = melhor[i] + unkScore;
					inicio[fim] = i;
					desconhecido[fim] = true;
				}
			}
		}
		List<String> out = new ArrayList<>();
		boolean anteriorDesconhecido = false;
		for (int fim = n; fim > 0; fim = inicio[fim]) {
			String peca = s.substring(inicio[fim], fim);
			// O SentencePiece junta desconhecidos seguidos numa peça só (o texto deles, que depois vira <unk> ou não).
			if (desconhecido[fim] && anteriorDesconhecido) out.set(out.size() - 1, peca + out.get(out.size() - 1));
			else out.add(peca);
			anteriorDesconhecido = desconhecido[fim];
		}
		java.util.Collections.reverse(out);
		return out;
	}

	/** Ids -> texto, pulando tokens especiais. */
	String decodificar(int[] ids) {
		StringBuilder sb = new StringBuilder();
		for (int id : ids) {
			if (id == pad || id == eos || id == unk || id < 0 || id >= porId.length) continue;
			String p = porId[id];
			if (p == null || (p.startsWith(">>") && p.endsWith("<<"))) continue;
			sb.append(p);
		}
		return sb.toString().replace('▁', ' ').strip();
	}
}

// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Prova de paridade do modo rápido (KV-cache): traduz a mesma amostra nos dois modos como o jogo traduz
 * (marcadores, parágrafos; normal um por vez, rápido em lotes, na ordem do mais curto ao mais longo),
 * e lista os textos em que o resultado mudou.
 * Com -Preferencia=PASTA (o modelo original sem compressão, fp32, no formato antigo), diz também quantos textos
 * de cada modo saem iguais ao original: a medida de qual dos dois int8 está mais perto da qualidade cheia.
 * Uso: gradlew :nucleo:paridadeKV -Pamostra=textos.json [-Pmodelo=PASTA] [-Psaida=diferencas.json] [-Pthreads=3]
 *      [-Preferencia=PASTA_FP32]
 * Não faz parte dos testes automáticos (leva minutos).
 */
public final class ParidadeKV {
	public static void main(String[] args) throws Exception {
		List<String> textos = Arrays.asList(Config.GSON.fromJson(Files.readString(Path.of(args[0])), String[].class));
		Path modelo = Path.of(args[1]);
		Path saida = Path.of(args[2]);
		int threads = Integer.parseInt(args[3]);
		Glossario gl = new Glossario(Map.of(), Map.of());
		if (!Tradutor.temRapido(modelo)) throw new IllegalStateException("faltam cruzado.onnx/decoder-kv.onnx em " + modelo);

		List<String> normal = traduzirTudo(Tradutor.abrir(modelo, "http://nao-baixar/", threads, false), gl, textos, "normal");
		List<String> rapido = traduzirTudo(Tradutor.abrir(modelo, "http://nao-baixar/", threads, true), gl, textos, "rápido");

		List<String> ref = args.length > 4 && !args[4].isBlank()
				? traduzirTudo(Tradutor.abrir(Path.of(args[4]), "http://nao-baixar/", threads, false), gl, textos, "original fp32") : null;

		List<Map<String, String>> difs = new ArrayList<>();
		for (int i = 0; i < textos.size(); i++) {
			if (!String.valueOf(normal.get(i)).equals(String.valueOf(rapido.get(i)))) {
				Map<String, String> d = new LinkedHashMap<>();
				d.put("ingles", textos.get(i));
				d.put("hoje", normal.get(i));
				d.put("kv", rapido.get(i));
				if (ref != null) d.put("original_fp32", ref.get(i));
				difs.add(d);
			}
		}
		Files.writeString(saida, Config.GSON.toJson(difs));
		System.out.printf("PARIDADE: %d de %d iguais (%.2f%%); %d diferentes -> %s%n", textos.size() - difs.size(), textos.size(),
				100.0 * (textos.size() - difs.size()) / textos.size(), difs.size(), saida.toAbsolutePath());
		long emInglesNormal = normal.stream().filter(java.util.Objects::isNull).count();
		long emInglesRapido = rapido.stream().filter(java.util.Objects::isNull).count();
		System.out.printf("MANTIDOS EM INGLÊS: normal %d | rápido %d (de %d)%n", emInglesNormal, emInglesRapido, textos.size());
		if (ref != null) {
			int iguaisHoje = 0, iguaisKv = 0, soHoje = 0, soKv = 0;
			for (int i = 0; i < textos.size(); i++) {
				boolean h = String.valueOf(normal.get(i)).equals(String.valueOf(ref.get(i)));
				boolean k = String.valueOf(rapido.get(i)).equals(String.valueOf(ref.get(i)));
				if (h) iguaisHoje++;
				if (k) iguaisKv++;
				if (h && !k) soHoje++;
				if (k && !h) soKv++;
			}
			System.out.printf("IGUAIS AO ORIGINAL fp32: hoje %d (%.1f%%) | kv %d (%.1f%%)%n", iguaisHoje, 100.0 * iguaisHoje / textos.size(),
					iguaisKv, 100.0 * iguaisKv / textos.size());
			System.out.printf("Nas diferenças: só hoje acertou o original em %d, só o kv em %d, nenhum dos dois em %d%n",
					soHoje, soKv, difs.size() - soHoje - soKv);
		}
	}

	private static List<String> traduzirTudo(Tradutor tr, Glossario gl, List<String> textos, String nome) throws Exception {
		try (tr) {
			List<String> r = new ArrayList<>();
			long t0 = System.nanoTime();
			int lote = tr.textosPorChamada(); // como o jogo: o modo rápido traduz vários de uma vez
			for (int i = 0; i < textos.size(); i += lote) {
				r.addAll(Motor.traduzirLote(tr, gl, textos.subList(i, Math.min(textos.size(), i + lote))));
				if ((i / lote + 1) * lote % 250 < lote) System.out.printf("  %s: %d/%d%n", nome, Math.min(textos.size(), i + lote), textos.size());
			}
			double seg = (System.nanoTime() - t0) / 1e9;
			System.out.printf("Modo %s: %d textos em %.1f s (%.1f textos/s, %d por chamada)%n", nome, textos.size(), seg, textos.size() / seg, lote);
			return r;
		}
	}
}

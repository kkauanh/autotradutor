// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import com.google.gson.reflect.TypeToken;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Medição da tradução das missões do FTB Quests, fora do jogo e sem mexer em nada: lê os .snbt (só leitura),
 * pega título, subtítulo e cada linha de descrição, e traduz como o jogo vai traduzir (marcadores X0/X1, tradução
 * oficial do Minecraft quando o texto é idêntico, modelo + glossário, modo rápido, vários textos em paralelo).
 * Diz quantos ficam em inglês e confere, texto a texto, se todo marcador (&7, \&, {image:...}, links, %s...) voltou.
 * Uso: gradlew :nucleo:medirMissoes -Pquests=PASTA_config/ftbquests/quests [-Pmodelo=PASTA] [-Pvanilla=PASTA com
 *      en_us.json e pt_br.json] [-Psaida=missoes.json] [-Pparalelo=4] [-Pthreads=3] [-Pmodo=rapido|normal]
 */
public final class MedirMissoes {
	private static final Pattern CAMPO = Pattern.compile("\\b(title|subtitle|description)\\s*:\\s*");

	public static void main(String[] args) throws Exception {
		Path quests = Path.of(args[0]);
		Path modelo = Path.of(args[1]);
		Path vanilla = args[2].isBlank() ? null : Path.of(args[2]);
		Path saida = Path.of(args[3]);
		int paralelo = Integer.parseInt(args[4]);
		int threads = Integer.parseInt(args[5]);
		boolean rapido = !args[6].equals("normal");

		// 1. Textos das missões (únicos), como o FTB entrega ao jogo (já sem os escapes do SNBT).
		Set<String> todos = new LinkedHashSet<>();
		List<Path> arquivos;
		try (Stream<Path> s = Files.walk(quests)) {
			arquivos = s.filter(p -> p.toString().endsWith(".snbt")).sorted().toList();
		}
		for (Path a : arquivos) todos.addAll(extrair(Files.readString(a)));
		List<String> json = new ArrayList<>(), semTexto = new ArrayList<>(), traduziveis = new ArrayList<>();
		for (String t : todos) {
			if (Missoes.linhaJson(t)) json.add(t);
			else if (!Missoes.traduzivel(t)) semTexto.add(t);
			else traduziveis.add(t);
		}
		System.out.printf("Missões: %d arquivos, %d textos únicos | %d para traduzir | %d linhas JSON (ficam em inglês) | %d só marcadores/vazias%n",
				arquivos.size(), todos.size(), traduziveis.size(), json.size(), semTexto.size());

		// 2. Tradução oficial do Minecraft (texto idêntico) e glossário, como no jogo.
		Map<String, String> vEn = Map.of(), vPt = Map.of();
		if (vanilla != null) {
			var tipo = new TypeToken<Map<String, String>>() {}.getType();
			vEn = Config.GSON.fromJson(Files.readString(vanilla.resolve("en_us.json")), tipo);
			vPt = Config.GSON.fromJson(Files.readString(vanilla.resolve("pt_br.json")), tipo);
		}
		Vanilla v = new Vanilla(vEn, vPt);
		Glossario gl = new Glossario(vEn, vPt);
		Map<String, String> resultado = new java.util.concurrent.ConcurrentHashMap<>();
		Map<String, Boolean> doModelo = new java.util.concurrent.ConcurrentHashMap<>();
		List<String> paraModelo = new ArrayList<>();
		for (String t : traduziveis) {
			String oficial = v.traduzir(t);
			if (oficial == null) oficial = gl.compor(t);
			if (oficial != null) resultado.put(t, oficial);
			else paraModelo.add(t);
		}
		System.out.printf("Tradução oficial do Minecraft/moldes: %d | para o modelo: %d%n", traduziveis.size() - paraModelo.size(), paraModelo.size());

		// 3. Modelo: curtos primeiro, lotes do tamanho que o jogo usa, vários trabalhadores (força total).
		paraModelo.sort(java.util.Comparator.comparingInt(String::length).thenComparing(java.util.Comparator.naturalOrder()));
		List<String> emIngles = Collections.synchronizedList(new ArrayList<>());
		long t0 = System.nanoTime();
		try (Tradutor tr = Tradutor.abrir(modelo, "http://nao-baixar/", threads, rapido)) {
			int lote = tr.textosPorChamada();
			ConcurrentLinkedQueue<List<String>> fila = new ConcurrentLinkedQueue<>();
			for (int i = 0; i < paraModelo.size(); i += lote) fila.add(paraModelo.subList(i, Math.min(paraModelo.size(), i + lote)));
			AtomicInteger feitos = new AtomicInteger();
			List<Thread> ts = new ArrayList<>();
			for (int w = 0; w < paralelo; w++) {
				Thread th = new Thread(() -> {
					List<String> l;
					while ((l = fila.poll()) != null) {
						try {
							List<String> r = Motor.traduzirLote(tr, gl, l);
							for (int i = 0; i < l.size(); i++) {
								if (r.get(i) == null) emIngles.add(l.get(i));
								else { resultado.put(l.get(i), r.get(i)); doModelo.put(l.get(i), true); }
							}
						} catch (Exception e) {
							throw new RuntimeException(e);
						}
						int f = feitos.addAndGet(l.size());
						if (f / 250 != (f - l.size()) / 250) {
							System.out.printf("  %d/%d (%.1f textos/s)%n", f, paraModelo.size(), f / ((System.nanoTime() - t0) / 1e9));
						}
					}
				});
				th.start();
				ts.add(th);
			}
			for (Thread th : ts) th.join();
		}
		double seg = (System.nanoTime() - t0) / 1e9;

		// 4. Conferência independente: cada marcador do inglês (com repetição) tem de estar na tradução.
		int marcTotal = 0, marcTraduzidos = 0, marcOk = 0, textosComMarc = 0, textosComMarcOk = 0, quebrados = 0;
		Map<Integer, int[]> porQtd = new TreeMap<>();    // nº de marcadores -> {total, em inglês}
		Map<String, int[]> porTamanho = new LinkedHashMap<>();
		for (String faixa : List.of("até 40", "41-100", "101-200", "mais de 200")) porTamanho.put(faixa, new int[2]);
		Set<String> ingles = new java.util.HashSet<>(emIngles);
		for (String t : traduziveis) {
			int n = contar(t);
			boolean ficou = ingles.contains(t);
			marcTotal += n;
			int[] q = porQtd.computeIfAbsent(Math.min(n, 4), k -> new int[2]);
			q[0]++;
			int[] tm = porTamanho.get(t.length() <= 40 ? "até 40" : t.length() <= 100 ? "41-100" : t.length() <= 200 ? "101-200" : "mais de 200");
			tm[0]++;
			if (n > 0) textosComMarc++;
			if (ficou) { q[1]++; tm[1]++; continue; }
			String pt = resultado.get(t);
			marcTraduzidos += n;
			if (Marcadores.mesmosMarcadores(t, pt)) {
				marcOk += n;
				if (n > 0) textosComMarcOk++;
			} else {
				quebrados++;
				System.out.println("MARCADOR PERDIDO: " + t + "  ->  " + pt);
			}
		}

		int n = traduziveis.size();
		System.out.println();
		System.out.printf("RESULTADO (%s, %d trabalhadores x %d threads): %d textos do modelo em %.0f s (%.1f textos/s)%n",
				rapido ? "modo rápido" : "modo normal", paralelo, threads, paraModelo.size(), seg, paraModelo.size() / seg);
		System.out.printf("EM INGLÊS: %d de %d textos traduzíveis (%.1f%%)%n", emIngles.size(), n, 100.0 * emIngles.size() / n);
		System.out.printf("EM INGLÊS contando as %d linhas JSON: %d de %d (%.1f%%)%n", json.size(), emIngles.size() + json.size(),
				n + json.size(), 100.0 * (emIngles.size() + json.size()) / (n + json.size()));
		System.out.printf("MARCADORES PRESERVADOS nos textos traduzidos: %d de %d (%.1f%%); textos com marcador quebrado: %d%n",
				marcOk, marcTraduzidos, marcTraduzidos == 0 ? 100.0 : 100.0 * marcOk / marcTraduzidos, quebrados);
		System.out.printf("Textos com marcadores: %d; traduzidos %d (%.1f%%); marcadores no total: %d%n", textosComMarc, textosComMarcOk,
				100.0 * textosComMarcOk / Math.max(1, textosComMarc), marcTotal);
		porQtd.forEach((k, q) -> System.out.printf("  %s marcador(es): %d textos, %d em inglês (%.1f%%)%n", k == 4 ? "4+" : k, q[0], q[1], 100.0 * q[1] / q[0]));
		porTamanho.forEach((k, q) -> System.out.printf("  %s caracteres: %d textos, %d em inglês (%.1f%%)%n", k, q[0], q[1], q[0] == 0 ? 0 : 100.0 * q[1] / q[0]));

		// 5. Arquivo para conferir à mão: tudo o que ficou em inglês e uma amostra das traduções.
		List<String> amostra = new ArrayList<>(doModelo.keySet());
		Collections.sort(amostra);
		Collections.shuffle(amostra, new Random(42));
		Map<String, Object> out = new LinkedHashMap<>();
		List<String> ei = new ArrayList<>(emIngles);
		Collections.sort(ei);
		out.put("em_ingles", ei);
		out.put("linhas_json", json);
		Map<String, String> am = new LinkedHashMap<>();
		for (String t : amostra.subList(0, Math.min(60, amostra.size()))) am.put(t, resultado.get(t));
		out.put("amostra_traducoes", am);
		Files.writeString(saida, Config.GSON.toJson(out));
		System.out.println("Detalhes: " + saida.toAbsolutePath());
	}

	private static int contar(String s) {
		Matcher m = Marcadores.MARCADOR.matcher(s);
		int n = 0;
		while (m.find()) n++;
		return n;
	}

	/** title: "...", subtitle: "..." e description: ["...", "..."] de um .snbt (strings com escapes do SNBT). */
	static List<String> extrair(String snbt) {
		List<String> r = new ArrayList<>();
		Matcher m = CAMPO.matcher(snbt);
		int i = 0;
		while (m.find(i)) {
			i = m.end();
			if (i >= snbt.length()) break;
			if (snbt.charAt(i) == '"') {
				int[] fim = new int[1];
				r.add(lerString(snbt, i, fim));
				i = fim[0];
			} else if (snbt.charAt(i) == '[' && m.group(1).equals("description")) {
				i++;
				while (i < snbt.length()) {
					char c = snbt.charAt(i);
					if (c == ']') { i++; break; }
					if (c == '"') {
						int[] fim = new int[1];
						r.add(lerString(snbt, i, fim));
						i = fim[0];
					} else {
						i++;
					}
				}
			}
		}
		return r;
	}

	private static String lerString(String s, int aspas, int[] fim) {
		StringBuilder sb = new StringBuilder();
		int i = aspas + 1;
		while (i < s.length()) {
			char c = s.charAt(i);
			if (c == '\\' && i + 1 < s.length()) { sb.append(s.charAt(i + 1)); i += 2; continue; }
			if (c == '"') break;
			sb.append(c);
			i++;
		}
		fim[0] = i + 1;
		return sb.toString();
	}
}

// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Mede a velocidade real do tradutor com N textos em paralelo (uma sessão do modelo compartilhada)
 * e T threads por texto, e L textos por chamada do modelo (lote).
 * Uso: gradlew :nucleo:medirVelocidade -Pamostra=ARQUIVO.json [-Pgrade=PxT ou PxTxL, separados por vírgula]
 *      [-Pmodo=normal|rapido] (padrão: rápido se cruzado.onnx e decoder-kv.onnx estiverem na pasta)
 * A amostra é uma lista JSON de textos em inglês. Não faz parte dos testes automáticos.
 */
public final class MedirVelocidade {
	public static void main(String[] args) throws Exception {
		List<String> textos = Arrays.asList(Config.GSON.fromJson(Files.readString(Path.of(args[0])), String[].class));
		Path modelo = Path.of(args[1]);
		String grade = args.length > 2 && !args[2].isBlank() ? args[2]
				: "1x3,1x6,1x12,2x1,3x1,2x3,4x1,4x2,6x1,6x2,8x1,10x1,11x1,12x1";
		boolean rapido = args.length > 3 && !args[3].isBlank() ? args[3].equals("rapido") : Tradutor.temRapido(modelo);
		Glossario gl = new Glossario(Map.of(), Map.of());
		int cpus = Runtime.getRuntime().availableProcessors();
		System.out.printf("Amostra: %d textos (média %d caracteres) | CPU: %d threads | modo %s%n", textos.size(),
				textos.stream().mapToInt(String::length).sum() / textos.size(), cpus, rapido ? "rápido (KV-cache)" : "normal");
		System.out.println("paralelo x threads x lote | textos/s | tempo | núcleos em uso | RAM do processo");

		int threadsAbertas = -1;
		Tradutor tr = null;
		for (String g : grade.split(",")) {
			String[] gx = g.strip().split("x");
			int paralelo = Integer.parseInt(gx[0]), threads = Integer.parseInt(gx[1]), lote = gx.length > 2 ? Integer.parseInt(gx[2]) : 1;
			if (threads != threadsAbertas) {
				if (tr != null) tr.close();
				tr = Tradutor.abrir(modelo, "http://nao-baixar/", threads, rapido);
				threadsAbertas = threads;
				for (String t : textos.subList(0, 10)) Motor.traduzirUm(tr, gl, t); // aquecimento
			}
			Tradutor t = tr;
			AtomicInteger proximo = new AtomicInteger();
			ExecutorService pool = Executors.newFixedThreadPool(paralelo);
			long cpu0 = cpuDoProcesso(), t0 = System.nanoTime();
			List<Future<?>> fs = new ArrayList<>();
			for (int i = 0; i < paralelo; i++) {
				fs.add(pool.submit(() -> {
					for (int k; (k = proximo.getAndAdd(lote)) < textos.size(); ) {
						Motor.traduzirLote(t, gl, textos.subList(k, Math.min(textos.size(), k + lote)));
					}
					return null;
				}));
			}
			for (Future<?> f : fs) f.get();
			pool.shutdown();
			double seg = (System.nanoTime() - t0) / 1e9, nucleos = (cpuDoProcesso() - cpu0) / 1e9 / seg;
			System.out.printf("%2d x %-2d x %-2d | %6.1f | %5.1f s | %4.1f | %4d MB%n", paralelo, threads, lote, textos.size() / seg, seg, nucleos, rssMb());
		}
		if (tr != null) tr.close();
	}

	private static long cpuDoProcesso() {
		return ((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean()).getProcessCpuTime();
	}

	private static long rssMb() throws Exception {
		for (String l : Files.readAllLines(Path.of("/proc/self/status"))) {
			if (l.startsWith("VmRSS:")) return Long.parseLong(l.replaceAll("\\D", "")) / 1024;
		}
		return -1;
	}
}

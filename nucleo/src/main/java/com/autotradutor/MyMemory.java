// AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
// SPDX-License-Identifier: LGPL-3.0-only
// Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
package com.autotradutor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Cliente mínimo da API gratuita do MyMemory (sem login): https://mymemory.translated.net/doc/spec.php */
final class MyMemory {
	record Match(String traducao, String autor) {
		boolean automatica() {
			return "MT!".equals(autor);
		}
	}

	record Resposta(String topo, List<Match> matches) {}

	/** Cota do dia acabou (ou o serviço recusou): parar e tentar outro dia. */
	static final class SemCota extends IOException {
		SemCota(String msg) {
			super(msg);
		}
	}

	private final HttpClient http = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();

	Resposta consultar(String ingles, String email) throws IOException, InterruptedException {
		String url = "https://api.mymemory.translated.net/get?q=" + enc(ingles) + "&langpair=" + enc("en|pt-BR")
				+ (email == null || email.isBlank() ? "" : "&de=" + enc(email));
		HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).GET().build(),
				HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		if (r.statusCode() == 429 || r.statusCode() == 403) throw new SemCota("HTTP " + r.statusCode());
		if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode());

		JsonObject j = JsonParser.parseString(r.body()).getAsJsonObject();
		String status = j.has("responseStatus") ? j.get("responseStatus").getAsString() : "200";
		boolean semCota = j.has("quotaFinished") && !j.get("quotaFinished").isJsonNull() && j.get("quotaFinished").getAsBoolean();
		String topo = desescapar(j.getAsJsonObject("responseData").get("translatedText").getAsString());
		if (semCota || status.equals("429") || status.equals("403") || topo.startsWith("MYMEMORY WARNING")) {
			throw new SemCota("cota do dia esgotada");
		}
		if (!status.equals("200")) throw new IOException("MyMemory respondeu " + status);

		List<Match> matches = new ArrayList<>();
		if (j.has("matches") && j.get("matches").isJsonArray()) {
			for (JsonElement e : j.getAsJsonArray("matches")) {
				JsonObject m = e.getAsJsonObject();
				if (!m.has("translation") || m.get("translation").isJsonNull()) continue;
				String autor = m.has("created-by") && !m.get("created-by").isJsonNull() ? m.get("created-by").getAsString() : "";
				matches.add(new Match(desescapar(m.get("translation").getAsString()), autor));
			}
		}
		return new Resposta(topo, matches);
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

	/** O MyMemory às vezes devolve entidades HTML (&#39;, &quot;...). */
	static String desescapar(String s) {
		return s.replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").strip();
	}
}

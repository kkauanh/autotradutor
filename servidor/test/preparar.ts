import { applyD1Migrations, env } from "cloudflare:test";
import { beforeEach } from "vitest";

await applyD1Migrations(env.DB, (env as any).TEST_MIGRATIONS);

// Cada teste começa com as tabelas vazias (o simulador não isola o banco entre testes).
beforeEach(async () => {
	await env.DB.batch(
		["sugestoes", "votos", "denuncias", "banidos", "limites", "publicacao"].map((t) => env.DB.prepare(`DELETE FROM ${t}`)),
	);
});

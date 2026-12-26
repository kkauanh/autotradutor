#!/usr/bin/env python3
# AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
# SPDX-License-Identifier: LGPL-3.0-only
# Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
"""Abre um Forge 1.20.1 de PRODUÇÃO (instalador oficial) com os mods de forge-1.20.1/run-jar/mods.

Uso: testar-forge.py VERSÃO_DO_FORGE JAVA17   (ex.: 1.20.1-47.4.32 ~/.gradle/jdks/.../bin/java)
Instala uma vez em forge-1.20.1/run-jar/instalacao/ (fora do Git; não toca em nenhum launcher do usuário), baixa só dos
sites oficiais (Forge e Mojang, conferindo o sha1) e entra offline, com um nome de teste.
"""
import concurrent.futures, hashlib, json, os, pathlib, subprocess, sys, urllib.request

forge, java = sys.argv[1], sys.argv[2]
raiz = pathlib.Path(__file__).resolve().parent.parent
jogo = raiz / "forge-1.20.1/run-jar"
inst = jogo / "instalacao"
libs = inst / "libraries"
inst.mkdir(parents=True, exist_ok=True)


def baixar(url, destino, sha1=None):
    destino = pathlib.Path(destino)
    if destino.exists() and (not sha1 or hashlib.sha1(destino.read_bytes()).hexdigest() == sha1):
        return
    destino.parent.mkdir(parents=True, exist_ok=True)
    dados = urllib.request.urlopen(url, timeout=60).read()
    if sha1 and hashlib.sha1(dados).hexdigest() != sha1:
        raise SystemExit(f"sha1 não confere: {url}")
    destino.write_bytes(dados)


mc = forge.split("-")[0]
nome = f"{mc}-forge-{forge.split('-')[1]}"
perfil = inst / f"versions/{nome}/{nome}.json"
if not perfil.exists():
    instalador = inst / f"forge-{forge}-installer.jar"
    base = f"https://maven.minecraftforge.net/net/minecraftforge/forge/{forge}/forge-{forge}-installer.jar"
    sha1 = subprocess.run(["curl", "-fsS", base + ".sha1"], check=True, capture_output=True, text=True).stdout.strip()
    subprocess.run(["curl", "-fsS", "-o", instalador, base], check=True)
    if hashlib.sha1(instalador.read_bytes()).hexdigest() != sha1:
        instalador.unlink()
        raise SystemExit("sha1 do instalador do Forge não confere")
    (inst / "launcher_profiles.json").write_text('{"profiles":{}}')
    subprocess.run([java, "-jar", instalador, "--installClient", inst], cwd=inst, check=True)

f = json.loads(perfil.read_text())
base_mc = inst / f"versions/{mc}/{mc}.json"
if not base_mc.exists():
    lista = json.load(urllib.request.urlopen("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json", timeout=60))
    m = next(x for x in lista["versions"] if x["id"] == mc)
    baixar(m["url"], base_mc, m["sha1"])
v = json.loads(base_mc.read_text())
baixar(v["downloads"]["client"]["url"], inst / f"versions/{mc}/{mc}.jar", v["downloads"]["client"]["sha1"])


def vale(regras):
    ok = not regras
    for r in regras or []:
        if "features" in r:
            return False
        if r.get("os", {}).get("name", "linux") == "linux" and "arch" not in r.get("os", {}):
            ok = r["action"] == "allow"
    return ok


cp, tarefas, vistos = [], [], set()
for lib in f["libraries"] + v["libraries"]:
    if not vale(lib.get("rules")):
        continue
    partes = lib["name"].split(":")
    chave = (partes[0], partes[1], partes[3] if len(partes) > 3 else "")
    if chave in vistos:  # o Forge vem primeiro e ganha do vanilla
        continue
    vistos.add(chave)
    a = lib["downloads"]["artifact"]
    if a.get("url"):
        tarefas.append((a["url"], libs / a["path"], a["sha1"]))
    cp.append(str(libs / a["path"]))

indice = v["assetIndex"]
arq = inst / f"assets/indexes/{indice['id']}.json"
baixar(indice["url"], arq, indice["sha1"])
objetos = inst / "assets/objects"
loom = pathlib.Path.home() / ".gradle/caches/fabric-loom/assets/objects"  # os testes da Fabric já baixaram
for o in json.loads(arq.read_text())["objects"].values():
    h = o["hash"]
    d = objetos / h[:2] / h
    if d.exists():
        continue
    if (loom / h[:2] / h).exists():
        d.parent.mkdir(parents=True, exist_ok=True)
        os.symlink(loom / h[:2] / h, d)
    else:
        tarefas.append((f"https://resources.download.minecraft.net/{h[:2]}/{h}", d, h))
with concurrent.futures.ThreadPoolExecutor(8) as ex:
    list(ex.map(lambda t: baixar(*t), tarefas))

# Como o launcher oficial: o jogo original entra com o nome da versão do Forge (é o nome que o Forge manda ignorar).
jar = inst / f"versions/{nome}/{nome}.jar"
if not jar.exists():
    os.link(inst / f"versions/{mc}/{mc}.jar", jar)
cp.append(str(jar))
troca = {"library_directory": libs, "classpath_separator": ":", "version_name": nome, "natives_directory": inst / "natives",
         "launcher_name": "autotradutor-teste", "launcher_version": "1", "classpath": ":".join(cp),
         "auth_player_name": "Teste", "game_directory": jogo, "assets_root": inst / "assets",
         "assets_index_name": indice["id"], "auth_uuid": "00000000000000000000000000000000", "auth_access_token": "0",
         "clientid": "", "auth_xuid": "", "user_type": "legacy", "version_type": "release"}


def args(lista):
    for a in lista:
        if isinstance(a, dict):
            if not vale(a.get("rules")):
                continue
            a = a["value"]
        for s in [a] if isinstance(a, str) else a:
            for k, val in troca.items():
                s = s.replace("${" + k + "}", str(val))
            yield s


comando = [java, "-Xmx2G", *args(v["arguments"]["jvm"]), *args(f["arguments"].get("jvm", [])), f["mainClass"],
           *args(v["arguments"]["game"]), *args(f["arguments"]["game"]), "--width", "854", "--height", "480"]
sys.exit(subprocess.run(comando, cwd=jogo).returncode)

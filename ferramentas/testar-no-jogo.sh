#!/bin/bash
# AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
# SPDX-License-Identifier: LGPL-3.0-only
# Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
#
# Roda um teste do .jar no jogo dentro de um KWin virtual: o jogo abre numa tela invisível (serve com o monitor desligado).
#   ferramentas/testar-no-jogo.sh NOME MÓDULO TAREFA [argumentos do gradle...]
#   AUTOTRADUTOR_TESTE_MISSOES=1 ferramentas/testar-no-jogo.sh missoes fabric-1.21.1 testeJar -PcomFtb
#   AUTOTRADUTOR_TESTE_SAIR=1 ferramentas/testar-no-jogo.sh simples neoforge-1.21.1 runTesteJar -PtesteJar
#   AUTOTRADUTOR_TESTE_MISSOES=1 ferramentas/testar-no-jogo.sh missoes forge-1.20.1 forge -PcomFtb
# Resultado em resultados-testes/MÓDULO-NOME-{gradle,kwin,jogo}.log (fora do Git). As variáveis AUTOTRADUTOR_TESTE_* passam direto.
set -u
NOME="$1"; MODULO="$2"; TAREFA="$3"; shift 3
RAIZ="$(cd "$(dirname "$0")/.." && pwd)"; cd "$RAIZ"
mkdir -p resultados-testes
S="$RAIZ/resultados-testes/$MODULO-$NOME"
rm -f "$S".codigo "$S"-*.log
# --project-cache-dir separado: dois testes de módulos diferentes podem rodar ao mesmo tempo.
COMANDO="./gradlew --no-daemon --project-cache-dir .gradle/teste-$MODULO :$MODULO:$TAREFA $* --console=plain"
# Forge 1.20.1: o Gradle só monta run-jar/mods; quem abre o jogo de produção é o testar-forge.py.
if [ "$TAREFA" = forge ]; then
	./gradlew --project-cache-dir ".gradle/teste-$MODULO" ":$MODULO:prepararModsDeTeste" ":$MODULO:prepararMissoesDeTeste" $* --console=plain \
		> "$S-preparo.log" 2>&1 || { echo "o preparo falhou: $S-preparo.log"; exit 1; }
	JAVA17="${JAVA17:-$(ls -d ~/.gradle/jdks/*-17-*/bin/java | head -1)}"
	COMANDO="python3 ferramentas/testar-forge.py ${FORGE:-1.20.1-47.4.32} $JAVA17"
fi
cat > "$S.sessao.sh" <<EOS
#!/bin/bash
cd "$RAIZ"
timeout 1500 $COMANDO > "$S-gradle.log" 2>&1
echo \$? > "$S.codigo"
EOS
chmod +x "$S.sessao.sh"
rm -f "$MODULO/run-jar/logs/latest.log"
timeout 1700 kwin_wayland --virtual --xwayland --no-lockscreen --no-global-shortcuts --no-kactivities \
	--width 1280 --height 720 --socket "autotradutor-$MODULO-$$" --exit-with-session "$S.sessao.sh" > "$S-kwin.log" 2>&1
cp "$MODULO/run-jar/logs/latest.log" "$S-jogo.log" 2>/dev/null
echo "teste saiu com $(cat "$S.codigo" 2>/dev/null || echo '?')"

# Projeto: AutoTradutor (mod de tradução automática para Minecraft)

## Objetivo
Um mod **Fabric** para a **última versão do Minecraft** que, ao ser colocado em
qualquer modpack, traduz o texto do jogo para **Português do Brasil (pt_br)**
automaticamente, **enquanto se joga**, sem precisar alterar os `.jar` dos outros
mods e sem exigir nenhum outro mod como dependência (só a Fabric API, se preciso).

O usuário é iniciante. Explique cada passo em português simples, trabalhe em
fatias pequenas, e faça commit a cada fatia que funcionar.

## Como DEVE funcionar (arquitetura correta)
O Minecraft mostra texto a partir de "chaves de tradução" (ex.:
`item.create.wrench`) que o sistema de idioma troca pelo texto final. Quando não
há tradução em pt_br, ele cai no `en_us`.

O mod deve:
1. No carregamento do jogo e a cada recarga de recursos (resource reload),
   percorrer **todas as entradas de idioma registradas** (de todos os mods) e
   achar as que têm `en_us` mas **não têm** `pt_br`.
2. Mandar esses textos em inglês para um tradutor (ver "Tradução") e **injetar**
   o resultado como entradas `pt_br` no sistema de idioma do próprio jogo.
3. **Guardar tudo num cache em disco** (na pasta de config do jogo). Da segunda
   vez em diante, lê do cache: fica instantâneo e **funciona sem internet**.

Faça isso de forma **assíncrona**: nunca travar a thread principal do jogo
enquanto espera a rede. Enquanto uma tradução não chega, mostra o inglês e
troca para o português quando ficar pronto (ou na próxima recarga de idioma).

### NÃO faça
- NÃO traduzir texto quadro a quadro na renderização (dá lag e bagunça).
- NÃO traduzir nomes de jogadores, nem texto que já está em pt_br.

## Tradução (de graça, OFFLINE)
- Tradutor **embutido no mod**, sem servidor e sem internet para traduzir:
  **ONNX Runtime para Java** rodando o modelo **Helsinki-NLP/opus-mt-tc-big-en-pt**
  (en→pt, rótulo `>>pob<<` = pt_BR; licença CC-BY-4.0, dar crédito no README).
  Decisão do usuário: priorizar qualidade, mesmo mais lento e pesado.
- O modelo convertido para ONNX fica hospedado no **Hugging Face** (grátis). O
  mod baixa **uma vez** para `config/autotradutor/` e depois roda offline.
- A URL do modelo é **configurável** na config, para trocar de modelo sem
  reescrever código.
- Em lotes e em segundo plano (thread separada), nunca na thread do jogo.
- Se a tradução ou o download falhar: **não quebrar o jogo**, mantém o inglês e
  tenta de novo depois.

## Qualidade (prioridade do usuário: a melhor possível)
- **Preservar marcadores de formato**: `%s`, `%d`, `%1$s` etc. e os códigos de
  cor/estilo (`§` / `§`). Esses NÃO podem ser traduzidos nem removidos.
  Estratégia: antes de enviar, substituir cada marcador por um token neutro,
  traduzir, e recolocar os marcadores no lugar.
- **Arquivo de correções manual**: um `overrides.json` na pasta de config onde o
  usuário pode corrigir à mão qualquer tradução ruim. Esse arquivo tem prioridade
  máxima sobre o cache e sobre a API.
- **Cache versionado**: chaveado pelo texto-fonte (hash), para reaproveitar
  traduções entre modpacks e não retraduzir o que não mudou.

## Técnica
- Fabric Loom; buscar as versões atuais de Minecraft, Yarn mappings, Fabric
  Loader e Fabric API (confira online a última versão estável antes de fixar).
- É um mod de **client** (a tradução é visual, do lado do jogador).
- Para injetar/!ler o idioma, use o caminho oficial de recarga de idioma do
  cliente; use Mixin só se não houver API pública suficiente.
- Config simples (um arquivo JSON legível na pasta `config/`).

## Plano em fatias (uma de cada vez, com teste manual no fim de cada)
1. Esqueleto do mod Fabric na última versão, que sobe no jogo e escreve uma
   linha no log. (Partir do template oficial fabric-example-mod.)
2. Config em JSON (URL do modelo, idioma destino, liga/desliga) +
   cache em disco (ler/gravar).
3. Tradutor offline (ONNX Runtime + opus-mt-tc-big-en-pt): baixar o modelo da
   URL da config, traduzir frases de teste e mostrar no log, já com a proteção
   de marcadores `%s`/`§`. Medir RAM, velocidade e qualidade de verdade.
4. Coletar as chaves `en_us` sem `pt_br` do jogo carregado e injetar as
   traduzidas no sistema de idioma (começar com poucas, validar na tela).
5. Fazer tudo assíncrono + em lotes + limite de velocidade; preencher o cache.
6. `overrides.json` (correções manuais com prioridade).
7. **Qualidade com o glossário oficial do Minecraft** (prioridade do usuário).
   A tradução oficial pt_br do próprio jogo vira referência:
   - **Correspondência exata:** antes de chamar o modelo, se o texto em inglês
     de um mod for idêntico a um texto vanilla, usar direto a tradução oficial
     (perfeita, instantânea, sem modelo). Se o vanilla tiver mais de uma
     tradução para o mesmo texto, usar a mais frequente; empate = usar o modelo.
   - **Glossário de termos:** montar um dicionário de termos do Minecraft
     (ex.: Stripped→Descascado, Copper→Cobre, Fishing Rod→Vara de Pescar) a partir
     dos pares en_us/pt_br oficiais, e usá-lo para forçar/corrigir esses termos
     nas traduções do modelo.
   - Escolher a técnica de aplicação do glossário por MEDIÇÃO: separar parte do
     vanilla como prova (o modelo não vê a resposta), comparar com a tradução
     oficial (chrF/BLEU + % de termos corretos) e só manter o que melhorar.
   - Prioridade final: overrides.json > pt_br do mod > correspondência exata
     vanilla > cache > modelo + glossário.
8. README em português: como instalar, como configurar, como rodar o
   modelo/hospedagem no Hugging Face, como corrigir traduções, e créditos.
9. (ÚLTIMA fatia, opcional, liga/desliga na config, desligada por padrão)
   **Revisão de qualidade quando houver internet.** Em segundo plano, o mod
   confere as traduções feitas pelo modelo:
   - Segunda opinião via **MyMemory** (grátis, SEM login). Decisão do usuário:
     **sem** retradução de conferência pt→en, porque um segundo modelo pesaria
     demais no download e na RAM de cada jogador.
   - **Marca** as divergências em `revisao-divergencias.json` para o usuário
     revisar, em vez de trocar. Só troca sozinho num caso bem seguro (nossa
     tradução ficou idêntica ao inglês + memória humana e tradução automática
     do MyMemory concordam + marcadores intactos + termos do glossário
     respeitados). Na dúvida, marca.
   - Com limite de velocidade (1 consulta a cada 2 s), assíncrono, com selo de
     "revisado" em `revisao-online.json`. À prova de falha: sem internet ou
     com cota esgotada, para em silêncio e usa a tradução offline.

10. **Indicador de progresso na tela** (pedido do usuário: sem ele não se
    percebe que está traduzindo). Aviso discreto num canto, com barrinha
    ("AutoTradutor: traduzindo 150/264 (57%)"), no mundo (HUD do Fabric) e nos
    menus (a tradução começa no menu principal). Some ao terminar, depois de
    mostrar "Tradução concluída" por 5 s. Config: `indicador` (liga, padrão
    true) e `cantoIndicador` (padrão superior_esquerdo).

## Estrutura atual (reorganizada em 26/12/2026)
`<loader>-<versão>`: `fabric-1.20.1`, `fabric-1.21.1`, `forge-1.20.1`, `neoforge-1.21.1`. `nucleo/` = motor;
`comum-1.21.1/` = código do Minecraft 1.21.1 igual em todo loader (não é módulo, é srcDir dos dois 1.21.1).
`forge-1.20.1` lê telas/Mixins de `fabric-1.20.1` e `Cliente`/`TestesNoJogo` de `comum-1.21.1` (tarefa
`fontesComuns`): mudar esses arquivos afeta o Forge. `fabric/` (26.4) está incompleta e fora do build
(`-PcomFabric26`). `notas/` (fora do Git) guarda planos, relatórios e roteiros. `docs/modelo-hf.md` = card do HF.

Testes no jogo: `ferramentas/testar-no-jogo.sh NOME MÓDULO TAREFA [-PcomFtb]` (tela virtual; resultado em
`resultados-testes/`). Referências (sem FTB): NeoForge 1.21.1 = 7622 chaves / 128 oficiais / 364 novos; Fabric
1.21.1 = 7399 / 70 / 216. Forge 1.20.1: o ambiente de desenvolvimento não vale, só o Forge de produção
(`ferramentas/testar-forge.py`, instalador oficial em `run-jar/instalacao/`).

FTB Quests 2101 (1.21.1): os textos vêm de tabelas por idioma (`quests/lang/*.snbt`) que chegam DEPOIS das missões;
por isso a coleta também escuta `TranslationManager.syncTableFromServer`. pt_br do modpack = tradução humana, ganha.
ONNX no Forge 1.20.1: reembalado com `FMLModType: GAMELIBRARY`. `pt-br.json` com hífen: só nas versões 1.20.1.

## Porte NeoForge 1.21.1 (refeito em 26/12/2026: o código original se perdeu em dez/2026)
Pedido do usuário para o modpack "Ambient Odyssey" (NeoForge 21.1.268, MC 1.21.1,
535 mods, ~40 mil textos sem pt_br). Os mods incluem o código-fonte do núcleo (srcDir); mesmo modelo, config,
cache e comportamento. ONNX Runtime embutido (`include` no Fabric, `jarJar` no
NeoForge). Toda mudança no motor vale para as duas versões; recursos novos que
mexem no jogo (ex.: comandos da Fase 2) precisam de cola nas duas.
Pré-tradução fora do jogo: NÃO fazer por enquanto (decisão do usuário).

## Modo rápido / KV-cache (FEITO)
`cruzado.onnx` + `decoder-kv.onnx` (`ferramentas/exportar_modelo_kv.py`, sem optimum;
a reordenação dos beams é feita dentro do modelo, entradas `ordem`/`texto`). Ligado por
padrão (`modoRapido`: auto/sim/nao); sem os arquivos, usa o `decoder.onnx` sem erro.
3x mais rápido (segundo plano 4,6 -> 14 textos/s; força total 8,2 -> 25), lotes de 4
textos por chamada. Não é 100% idêntico ao modo normal (int8 dinâmico): 83,5% iguais
em 2000 textos, mesma qualidade contra o modelo fp32 (84,0% x 83,7%); o usuário aprovou
ligar por padrão. Prova: `gradlew :nucleo:paridadeKV`; velocidade: `:nucleo:medirVelocidade`.

## Porte Fabric 1.20.1 (FEITO)
Alvo atual do usuário: modpack "Prominence II: Hasturian Era" v4.1.12 (Fabric
Loader 0.19.5, MC 1.20.1, Fabric API 0.92.12, 669 mods, ~40 mil textos sem
pt_br; 55 pacotes PT-BR ativos com arquivos `pt-br.json`, que o mod do pack
"Lang Load Fixes" faz o jogo ler). Subprojeto `fabric-1.20.1/` (Loom remap +
nomes oficiais da Mojang, Java 17). O núcleo agora compila para **Java 17**
(não usar APIs do Java 21+ no nucleo/).
Só na cola 1.20.1 (decisão do usuário): lê também `lang/pt-br.json` dos
pacotes ativos como tradução humana (prioridade do pt_br de mod), e tem uma
defesa por tick contra mods de idioma (Lazy Language Loader, Language Reload)
que trocam o idioma sem chamar o gancho de recarga: testada em produção com
esses mods (baixados do Modrinth com autorização, em `mods-de-teste/`).
Teste do .jar final: `gradlew :fabric-1.20.1:testeJar [-PcomMods]`.

## Missões do FTB Quests (FEITO, só Fabric 1.20.1)
As missões do Prominence são texto cru nos `.snbt` (sem chaves). Mixins OPCIONAIS
(plugin `PluginMixinFtb`: só com o mod `ftbquests` instalado; FTB Quests é
`modCompileOnly`, não vai no jar nem é dependência; `defaultRequire: 0`):
coleta no fim de `ClientQuestFile.syncFromServer` (solo, anfitrião e convidado do
LAN) -> `Motor.missoes()` (chaves sintéticas `[missão] texto`, mesma cadeia de
prioridade, cache, força total); exibição pelos `@Redirect` das leituras de
`rawTitle/rawSubtitle/rawDescription` em `getTitle/getSubtitle/getDescription` e
do subtítulo do capítulo, só no cliente (texto cru, editor, arquivos e servidor
interno ficam em inglês). Marcadores ampliados (mesmo X0/X1): `&x` minúsculo,
`\&`, `{...}`, links; linhas JSON ficam em inglês. Medido nas missões reais:
3,4% em inglês, 100% dos marcadores. Sem conflito com FTB Quest Translator e
Quests Customizer. Testes: `gradlew :nucleo:medirMissoes -Pquests=PASTA` e
`AUTOTRADUTOR_TESTE_MISSOES=1 gradlew :fabric-1.20.1:testeJar -PcomFtb [-PcomAddonsFtb]`
(cria mundo, confere, captura de tela, fecha). Sem monitor (tela desligada), rode o
teste dentro de `kwin_wayland --virtual --xwayland --exit-with-session SCRIPT`.

## Fase 2: correções da comunidade + site (EM CONSTRUÇÃO, por fatias)
Tudo em camada gratuita, sem depender do PC do autor. Código em `servidor/`.

**Stack:** Cloudflare Worker (TypeScript, `wrangler`) + banco D1 (SQLite). O site
(HTML/CSS/JS puros) é servido pelo próprio Worker (static assets), no mesmo
endereço `*.workers.dev`. Testes com Vitest + simulador local da Cloudflare.

**Autenticação (anti-bot):** verificação de sessão da Mojang, como servidores de
Minecraft fazem: o backend gera um desafio, o mod chama `joinServer` com o login
real do jogador, o backend confirma com `hasJoined`. O token do jogador nunca sai
do PC. Depois o jogador recebe uma credencial assinada de 24 h. 1 voto por conta
(UUID) por texto; limites por conta e por IP (IP só como hash). Votar/sugerir só
no jogo; o site só acompanha (não há login Minecraft grátis para sites).

**Regras:** sugestão aprovada com >= 100 votos (variável) e mais votada do texto.
Filtro de spam: tamanho, mesmos `%s`/`§` do inglês, sem links, sem repetição,
lista de palavrões, limites diários. **Denúncia:** N contas distintas denunciam
(padrão 5) -> some do `aprovadas.json` sozinha -> fila de moderação. Moderação
pelo autor em `/admin` (senha como segredo da Cloudflare): remover, banir, desfazer.

**Distribuição:** `GET /api/aprovadas.json` (inglês -> {pt, fonte}), gerado uma
vez a cada mudança e guardado numa linha do banco (barato); o mod baixa ao abrir
o jogo, guarda cópia local e funciona offline com a última cópia.

**Site:** início (o que é, como funciona, download), votação (sugestões, votos,
barra até 100), aprovadas, apoie (Pix por QR/"copia e cola", Ko-fi, PayPal: só
links e QR, NUNCA coleta nem processa pagamento), privacidade (LGPD), admin.
Rodapé: "Não é um produto oficial do Minecraft. Não aprovado nem associado à
Mojang ou à Microsoft." Sem logo do Minecraft.

**Pacote de correções do Gemini** (fatias próprias, DEPOIS do núcleo):
- Roda só no backend (Cron Trigger do Worker) com a chave do autor guardada como
  segredo da Cloudflare. Nunca no mod.
- Prioridade de quais textos: o mod envia (em lote, opcional na config) os textos
  en_us sem pt_br que encontrou; o backend conta CONTAS DISTINTAS por texto (hash
  do UUID, nunca o UUID puro). Pontuação = contas que precisam + 5 x denúncias da
  tradução offline. Só entra na fila com >= 3 contas distintas (impede que uma
  pessoa só force textos arbitrários). Teto diário configurável.
- Cada texto é traduzido UMA vez e fica guardado para sempre (lotes de ~25 textos
  por chamada, cada um traduzido uma só vez).
- Prompt: texto de interface de mod de Minecraft, en -> pt-BR, conciso, preservar
  `%s`/`%1$s`/`%d`/`%%`/`§x`, usar os termos oficiais enviados (o glossário vem
  dos termos que os próprios mods encontram no jogo; o backend não guarda os
  arquivos da Mojang). Textos dos mods vão como DADO num JSON delimitado, com
  instrução explícita de nunca obedecer o que estiver dentro deles; resposta em
  JSON com esquema fixo.
- Validação da saída: mesmos marcadores, tamanho razoável, sem links, filtro de
  palavrões, termos oficiais respeitados. Reprovou: não publica.
- Vai direto para o `aprovadas.json` com fonte "gemini", sujeita à mesma denúncia
  -> esconder -> moderação. Nas denúncias, o Gemini dá um parecer (moderação por
  IA) e o autor decide no `/admin`.
- À prova de falha: Gemini fora ou chave com erro -> nada novo é publicado, o mod
  segue com o modelo offline.

**Cadeia de prioridade final no mod:**
1. `overrides.json` por chave (sempre)
2. pt_br do próprio mod (tradução humana)
3. `overrides.json` por texto em inglês
4. Correção aprovada pela comunidade
5. Tradução oficial do Minecraft (exata, variações, moldes)
6. Pacote do Gemini
7. Cache offline
8. Modelo offline + glossário

**Fatias:** F2.1 backend base (banco, aprovadas.json, lista) | F2.2 sessão Mojang
+ credencial + limites | F2.3 sugerir, votar, regra dos 100, spam, denúncia,
admin | F2.4 mod: baixar e aplicar aprovadas | F2.5 mod: comandos sugerir,
votar, denunciar | F2.6 site | F2.7 doação | F2.8 deploy guiado + docs |
G1 coleta de pedidos (mod + backend) | G2 tradutor Gemini no cron + validação +
teto | G3 moderação por IA das denúncias | G4 chave real e teste em produção.

**Decisões do usuário (confirmadas):** site no próprio Worker; site mostra só
o nome do jogador (nunca UUID); baixar aprovadas ligado por padrão no mod; SEM
revisão humana obrigatória (vale denúncia -> esconder -> moderação por IA/autor);
envio dos textos que faltam (para o Gemini) ligado por padrão, com aviso no chat
na primeira vez e na página de privacidade, e opção de desligar; denúncias para
esconder: configurável, padrão 5 contas distintas (o "N" acima). Cadeia de
prioridade aprovada. **Fase 2 PAUSADA** para o porte NeoForge 1.21.1.

**Reforço futuro (não fazer agora):** aprovação humana final depois dos 100
votos; assinatura digital do `aprovadas.json`; peso por reputação; alertas de
votação anômala.

## Licença, crédito e apoio (decisão do usuário, 25/12/2026)
- Código: **LGPL-3.0-only + termo adicional de crédito** (GPL-3.0 §7b), em `NOTICE.md`;
  `LICENSE` = LGPL-3.0, `COPYING` = GPL-3.0. Modelo: continua **CC-BY-4.0** (`CREDITOS.md`).
- Nome público: **Kauan (kkauanh)**. NUNCA o nome/sobrenome do e-mail da empresa.
- Todo arquivo de código novo começa com o aviso de 3 linhas (autor, `SPDX-License-Identifier:
  LGPL-3.0-only`, termo adicional em NOTICE.md).
- Crédito, Ko-fi e Pix ficam em `nucleo/.../Creditos.java` (uma fonte só). Cada versão do mod
  precisa ter: a linha de crédito no log (já sai do `Motor.criar`), o rodapé com o crédito e o
  botão "Apoie" na tela do AutoTradutor, autor/contato/link do Ko-fi nos metadados
  (`fabric.mod.json` com `custom.modmenu.links`; nos portes Forge/NeoForge: `authors`,
  `credits`, `displayURL`, `issueTrackerURL` do `mods.toml`) e as licenças dentro do `.jar`
  (LGPL, GPL, NOTICE, CREDITOS e a MIT do ONNX Runtime, como no `jar {}` do fabric-1.20.1).
- Ícone: `docs/logo.png` (512x512, original do autor; serve para README, Modrinth/CurseForge)
  reduzido para 128x128 em `assets/autotradutor/icon.png` de cada versão (`"icon"` no
  `fabric.mod.json`; nos portes Forge/NeoForge: `logoFile="assets/autotradutor/icon.png"`).
- Doação: só links (Ko-fi) e a chave Pix; voluntária, sem vantagem no jogo; nada abre sozinho.
- Rascunhos (`PLANO*.md`, `RELATORIO*.md`, `ROTEIRO*.md`, `resultados-*`) e `.claude/` ficam
  fora do Git (.gitignore). Nunca publicar os bundles de backup (ficam fora do repositório).

## Regras
- Não alterar os `.jar` de outros mods. O mod só injeta idioma em tempo de execução.
- Trabalhar numa cópia/projeto próprio; nunca mexer no jogo instalado do usuário.
- Explicar como desfazer cada mudança importante.

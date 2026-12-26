<img src="docs/logo.png" alt="Ícone do AutoTradutor" width="128" align="right">

# AutoTradutor

**Traduz para português do Brasil os mods que não têm tradução: sozinho, enquanto você joga e
sem internet.** Por **Kauan (kkauanh)**.

![Minecraft 1.20.1 e 1.21.1](https://img.shields.io/badge/Minecraft-1.20.1%20%7C%201.21.1-62B47A)
![Fabric, NeoForge e Forge](https://img.shields.io/badge/loader-Fabric%20%7C%20NeoForge%20%7C%20Forge-DBD0B4)
![Licença LGPL-3.0](https://img.shields.io/badge/licen%C3%A7a-LGPL--3.0-blue)

> **English summary:** AutoTradutor is a client-side Minecraft mod that automatically translates
> untranslated mod text (and FTB Quests chapters) into Brazilian Portuguese while you play. It
> runs an offline neural translation model (OPUS-MT, via ONNX Runtime) on your own PC, so after a
> one-time ~335 MB download it needs no internet and no server. It never modifies other mods' jars.

- **Não mexe nos `.jar` de outros mods:** só acrescenta as traduções enquanto o jogo roda.
- **Offline:** o tradutor roda no seu PC. A internet só é usada uma vez, para baixar o modelo.
- **Em segundo plano:** o jogo não trava. Os textos aparecem em inglês e viram português
  conforme ficam prontos.
- **Cache:** da segunda vez em diante é instantâneo.
- **Missões do FTB Quests** também são traduzidas (veja abaixo).
- **Respeita o que já existe:** traduções feitas por pessoas (do próprio mod ou de pacotes de
  tradução) e a tradução oficial do Minecraft têm prioridade sobre o modelo.
- **Só no cliente:** o servidor não precisa ter o mod.

## Versões

| Minecraft | Loader | Situação | Arquivo |
|---|---|---|---|
| **1.20.1** | **Fabric** (Loader 0.14.21+ e Fabric API) | ✅ Pronta | `autotradutor-fabric-1.20.1-<versão>.jar` |
| 1.21.1 | NeoForge (21.1+) | 🧪 Nova: passou nos testes automáticos, falta testar em modpacks grandes | `autotradutor-neoforge-1.21.1-<versão>.jar` |
| 1.21.1 | Fabric (Loader 0.16+ e Fabric API) | 🧪 Nova: idem | `autotradutor-fabric-1.21.1-<versão>.jar` |
| 1.20.1 | Forge (47.1+) | 🧪 Experimental: idem | `autotradutor-forge-1.20.1-<versão>.jar` |

Pegue o arquivo do **seu** loader e da **sua** versão do Minecraft: um não funciona no lugar do outro.

Requisitos: **Java 17** no 1.20.1 e **Java 21** no 1.21.1 (o launcher já cuida disso), ~335 MB de
disco para o modelo e ~0,7 GB de RAM a mais **só enquanto traduz**.

## Como instalar

1. Tenha um perfil do Minecraft com um dos loaders da tabela (CurseForge, Prism, Modrinth App e o
   launcher oficial servem). No Fabric, instale também a **Fabric API**.
2. Coloque o `.jar` do AutoTradutor na pasta `mods`.
3. No jogo: **Opções → Idioma → Português (Brasil)**. O mod só age com esse idioma.
4. Na primeira vez, o mod baixa o modelo de tradução (**~335 MB**) do Hugging Face para
   `config/autotradutor/modelo/`. Depois disso, **não precisa mais de internet**.

**O que esperar:**
- Um aviso discreto num canto da tela mostra o andamento:
  `AutoTradutor: traduzindo 150/264 (56%)`. Ele aparece também no menu principal (onde a
  tradução costuma começar) e some depois de mostrar "Tradução concluída".
- Num modpack grande (centenas de mods), a **primeira** vez pode levar de minutos a algumas horas,
  rodando por trás enquanto você joga. Para acelerar, use a força total (abaixo). Das vezes
  seguintes, vem tudo do cache.
- No log do jogo (`logs/latest.log`), as linhas do mod começam com `(autotradutor)`.

## Força total e comandos

O botão **AutoTradutor**, no menu principal e no menu de pausa, abre a tela do mod:

- **Segundo plano** (padrão): dá para jogar enquanto traduz. Usa uma parte do processador.
- **Força total:** usa o processador todo e traduz umas 2 vezes mais rápido, mas o jogo fica
  parado enquanto a tela estiver aberta. Esc (ou o botão) volta ao segundo plano na hora.

Medido num Ryzen 5 5600G: ~14 textos por segundo no segundo plano e ~25 na força total.

Comandos (valem em mundo local e em servidor):

| Comando | O que faz |
|---|---|
| `/autotradutor` ou `/autotradutor status` | Mostra quanto falta |
| `/autotradutor turbo` | Abre a tela já em força total |
| `/autotradutor normal` | Volta ao segundo plano |

## Missões do FTB Quests

Se o modpack usa o **FTB Quests**, o livro de missões também é traduzido: títulos, subtítulos e
descrições das missões e dos capítulos. Não é preciso configurar nada. O FTB Quests não é
exigido: sem ele, essa parte simplesmente não liga.

- **Funciona em mundo solo, para quem abre o LAN e para quem entra no LAN.** Cada PC traduz no
  seu próprio jogo. Para economizar tempo no segundo PC, dá para copiar o arquivo
  `config/autotradutor/cache-pt.json` de um para o outro.
- **Os códigos de cor e formatação** (`&6`, `&r`, `\&`, `{@pagebreak}`, imagens, links) são
  preservados.
- **Fica em inglês, de propósito:** linhas escritas em JSON (textos clicáveis), o editor de
  missões e os arquivos `.snbt` (o mod nunca altera os arquivos do modpack).
- **Medido nas missões reais de um modpack grande:** 3,4% dos textos ficaram em inglês e 100% dos
  códigos de formatação foram preservados.
- Testado junto com os addons **FTB Quest Translator** e **Quests Customizer**, sem conflito.

## De onde vem cada tradução

Para cada texto, o mod usa a primeira fonte que tiver resposta:

1. **`overrides.json` por chave**: as suas correções (sempre ganham).
2. **Tradução em pt_br do próprio mod**, se ele tiver uma. No 1.20.1, também os pacotes de
   tradução ativados que usam `pt-br.json` (com hífen).
3. **`overrides.json` pelo texto em inglês**.
4. **Tradução oficial do Minecraft**, quando o texto é igual a um texto do jogo (também com
   maiúsculas diferentes e plural simples, ex.: "Fishing Rods" → "Varas de Pesca"), ou um nome
   montado por molde oficial (ex.: "X Stairs" → "Escadas de X").
5. **Cache** de traduções já feitas.
6. **Modelo de tradução** (offline), ajudado pelo **glossário oficial do Minecraft**, que força
   os termos do jogo (Copper → Cobre, Minecart → Carrinho de Mina...).

Os marcadores dos textos (`%s`, `%1$s`, `§a`...) são preservados. Se uma tradução perder um
marcador, o texto fica em inglês (melhor do que quebrar).

## Como corrigir uma tradução ruim

1. Abra `config/autotradutor/traducoes-automaticas.json`. Ele lista tudo o que o modelo traduziu,
   com a chave, o inglês e o português:
   ```json
   "tag.item.c.tools.wrench": { "en": "Wrenches", "pt": "Feridas" }
   ```
2. Abra `config/autotradutor/overrides.json` e escreva a correção, usando **a chave** ou **o
   texto em inglês**, exatamente como aparece na lista:
   ```json
   {
     "tag.item.c.tools.wrench": "Chaves Inglesas",
     "&6Kill the Wither": "&6Derrote o Wither"
   }
   ```
   - Pela **chave**: vale só para essa chave, e funciona até por cima de uma tradução pt_br que o
     mod já tenha.
   - Pelo **texto em inglês**: vale para todos os textos iguais (sem pt_br). Nas missões, copie o
     texto com os códigos de cor (o `&6` do exemplo).
3. No jogo, aperte **F3+T** (recarregar recursos). Não precisa reiniciar.

Editar `traducoes-automaticas.json` não muda nada: ele é só para consulta.

## Configuração

Arquivo `config/autotradutor/config.json` (criado na primeira vez). Se tiver um erro de
digitação, o mod avisa no log, usa os valores padrão e **não apaga** o que você escreveu.

| Campo | Padrão | O que faz |
|---|---|---|
| `ativo` | `true` | `false` desliga o mod. |
| `modeloUrl` | Hugging Face do projeto | Pasta de onde baixar o modelo. Troque para usar outro modelo ou a sua cópia. |
| `modoRapido` | `auto` (ligado) | Tradutor com KV-cache, ~3x mais rápido com a mesma qualidade. `sim`, `nao` ou `auto`. Sem os arquivos do modo rápido, usa o modo normal sem erro. |
| `threads` | `0` | Núcleos do processador para o tradutor no segundo plano. `0` = automático (um quarto dos núcleos). |
| `turboParalelo` | `0` | Na força total, quantos textos ao mesmo tempo. `0` = automático. |
| `indicador` | `true` | Mostra o aviso de progresso num canto da tela. |
| `cantoIndicador` | `superior_esquerdo` | `superior_esquerdo`, `superior_direito`, `inferior_esquerdo` ou `inferior_direito`. |
| `idiomaDestino` | `pt` | Usado no nome do arquivo de cache (`cache-pt.json`). |
| `revisaoOnline` | `false` | Liga a revisão online pelo MyMemory (veja abaixo). |
| `emailMyMemory` | vazio | Opcional, para a revisão online: aumenta a cota grátis do MyMemory. |

### Arquivos em `config/autotradutor/`

| Arquivo | Para que serve |
|---|---|
| `config.json` | Configuração. |
| `overrides.json` | As suas correções. |
| `traducoes-automaticas.json` | Lista do que o modelo traduziu (consulta). |
| `cache-pt.json` | Cache. Apague para traduzir tudo de novo. |
| `modelo/` | O modelo de tradução. Apague para baixar de novo. |
| `revisao-divergencias.json`, `revisao-online.json` | Só com a revisão online ligada. |

### Revisão online (opcional, desligada por padrão)

Com `"revisaoOnline": true`, quando houver internet o mod pede uma segunda opinião ao
[MyMemory](https://mymemory.translated.net/) (grátis, sem login) para cada texto que o modelo
traduziu, devagar (uma consulta a cada 2 segundos).
- Ele **não troca** a tradução por conta própria: as divergências vão para
  `revisao-divergencias.json`, para você decidir. Só troca sozinho num caso muito seguro (o
  modelo deixou o texto em inglês e duas fontes do MyMemory concordam).
- Sem internet ou com a cota esgotada, para em silêncio. As traduções offline continuam valendo.

## Privacidade

- **O que sai do seu PC:** só o download do modelo (do Hugging Face, uma vez) e, **se você ligar**
  a revisão online, os textos em inglês dos mods (e o e-mail, se você preencher
  `emailMyMemory`), enviados ao MyMemory.
- **Nada pessoal é enviado.** O mod não tem telemetria, não lê o seu login e não manda nada para
  o autor.

## Qualidade, em números

Medido contra a tradução oficial (feita por pessoas) do Minecraft, em textos que o modelo nunca
viu:

| | Sem glossário | Com glossário |
|---|---|---|
| Termos do jogo traduzidos certo | 63,6% | 84,4% |
| Nomes de itens e blocos idênticos aos oficiais | 39 de 385 | 85 de 385 |

Frases comuns e instruções saem boas. Os pontos fracos são nomes muito específicos de mods,
palavras ambíguas (ex.: "Wither" às vezes vira "cernelha") e sons de animais. Para esses, use o
`overrides.json`. Quando o modelo perde um marcador ou não consegue escrever uma letra, o texto
fica em inglês.

## Perguntas frequentes

- **Dá lag?** No segundo plano, o tradutor usa só uma parte do processador e nunca roda na thread
  do jogo. A força total, sim, deixa o jogo parado, mas só enquanto você estiver na tela dela.
- **Quanta RAM?** Uns 0,7 GB a mais enquanto traduz.
- **Precisa instalar no servidor?** Não. É só do cliente. Cada jogador traduz no próprio PC.
- **Funciona em LAN?** Sim, inclusive as missões do FTB Quests, para quem abre e para quem entra.
- **E se o modpack já tiver tradução?** Ela é usada. O mod só traduz o que falta.
- **Como desinstalar?** Tire o `.jar` da pasta `mods` e, se quiser, apague a pasta
  `config/autotradutor/`.

## Para desenvolvedores

```
./gradlew build                     # compila tudo; cada .jar fica em <módulo>/build/libs/
./gradlew :fabric-1.20.1:build      # só um módulo (fabric-1.20.1, fabric-1.21.1, forge-1.20.1, neoforge-1.21.1)
./gradlew :nucleo:test              # testes do motor (não abrem o jogo)
./gradlew :fabric-1.20.1:runClient  # Minecraft 1.20.1 de desenvolvimento com o mod
./gradlew :fabric-1.20.1:testeJar [-PcomMods] [-PcomFtb [-PcomAddonsFtb]]
                                    # o .jar final num Minecraft 1.20.1 de produção
```

- Testes automáticos do `.jar` (o jogo fecha sozinho e o resultado fica no log):
  `AUTOTRADUTOR_TESTE_SAIR=1` (espera a tradução terminar), `AUTOTRADUTOR_TESTE_MISSOES=1` com
  `-PcomFtb` (cria um mundo, confere as missões e tira uma captura de tela) e
  `AUTOTRADUTOR_TESTE_TELAS=1` (captura a tela do AutoTradutor e a tela Apoie).
- `ferramentas/testar-no-jogo.sh NOME MÓDULO TAREFA` roda esses testes em qualquer versão, dentro
  de uma tela virtual (serve com o monitor desligado). Exemplos no começo do arquivo.
- Medições: `:nucleo:medirMissoes -Pquests=PASTA` (missões de um modpack),
  `:nucleo:paridadeKV` (modo rápido x normal) e `:nucleo:medirVelocidade`.

Estrutura:
- `nucleo/`: o motor, em Java 17 puro, sem Minecraft. Igual em todas as versões.
  - `Motor` recebe os textos, decide (`Plano`), traduz em segundo plano e devolve.
  - `Vanilla` e `Glossario`: a tradução oficial do Minecraft.
  - `Tradutor` e `Tokenizador`: o modelo ONNX. `Marcadores`: a proteção de `%s`, `§` e `&`.
  - `Missoes`: os textos do FTB Quests. `Revisao` e `MyMemory`: a revisão online.
  - `Creditos`: o crédito do autor e os links de apoio, iguais em todas as versões.
- `fabric-1.20.1/`: a "cola" com o Minecraft 1.20.1 (Fabric, nomes oficiais da Mojang). Os
  Mixins do FTB Quests só ligam se ele estiver instalado.
- `comum-1.21.1/`: o código que mexe no Minecraft 1.21.1 e é igual em todo loader (idioma, telas,
  comandos, missões do FTB Quests). Não é um módulo: os dois abaixo o incluem.
- `fabric-1.21.1/` e `neoforge-1.21.1/`: só ligam os eventos de cada loader ao código comum.
- `forge-1.20.1/`: a cola do Forge; as telas e os Mixins são lidos de `fabric-1.20.1/`. O jogo final
  do Forge usa nomes embaralhados, então o teste que vale é o `ferramentas/testar-forge.py`.
- `fabric/` (26.4): versão antiga **incompleta**, fora do build padrão (`-PcomFabric26`).
- `servidor/`: a Fase 2 (correções da comunidade), **em construção**.
- `docs/`: o logo e o card do modelo no Hugging Face (`modelo-hf.md`).
- `ferramentas/`: testes no jogo, conversão do modelo (`exportar_modelo.py` e `exportar_modelo_kv.py`) e o
  experimento que escolheu as técnicas do glossário (`experimento_glossario.py`).

### Hospedar o modelo na sua conta do Hugging Face

1. Gere os arquivos (precisa de Python):
   ```
   pip install torch "transformers<5" sentencepiece huggingface_hub onnxruntime onnx
   python ferramentas/exportar_modelo.py modelo-hf
   python ferramentas/exportar_modelo_kv.py modelo-hf
   ```
   Isso cria `encoder.onnx`, `decoder.onnx`, `cruzado.onnx`, `decoder-kv.onnx` (int8) e
   `tokenizer.json`. Copie também `docs/modelo-hf.md` como `README.md`: ele tem os
   créditos que a licença do modelo exige.
2. No Hugging Face, crie um modelo **público** com a licença **cc-by-4.0** e envie os 6 arquivos.
3. No `config.json`, troque `modeloUrl` para
   `https://huggingface.co/SEU_USUARIO/SEU_MODELO/resolve/main/` e apague a pasta
   `config/autotradutor/modelo/`.

## Créditos e licenças

- **AutoTradutor**, por **Kauan (kkauanh)**: licença **LGPL-3.0** com um termo adicional que
  exige manter o crédito do autor visível (veja [`NOTICE.md`](NOTICE.md), [`LICENSE`](LICENSE) e
  [`COPYING`](COPYING)). Pode usar, incluir em modpacks, estudar e melhorar; versões modificadas
  precisam continuar abertas e com o crédito.
- **Modelo de tradução:** [Helsinki-NLP/opus-mt-tc-big-en-pt](https://huggingface.co/Helsinki-NLP/opus-mt-tc-big-en-pt),
  de Jörg Tiedemann, Santhosh Thottingal e equipe OPUS-MT, licença
  [CC-BY-4.0](https://creativecommons.org/licenses/by/4.0/deed.pt-br). A versão que o mod baixa
  ([Kkauanh/autotradutor-opus-mt-en-pt](https://huggingface.co/Kkauanh/autotradutor-opus-mt-en-pt))
  foi convertida para ONNX, quantizada em int8 e dividida para o modo rápido, e continua
  CC-BY-4.0. O AutoTradutor não é afiliado nem endossado pelo Helsinki-NLP. Detalhes e
  publicações em [`CREDITOS.md`](CREDITOS.md).
- **ONNX Runtime** (Microsoft, MIT): vai dentro do `.jar`; licença em
  [`terceiros/onnxruntime-LICENSE.txt`](terceiros/onnxruntime-LICENSE.txt).
- **Fabric** (FabricMC, Apache-2.0) e **FTB Quests** (FTB Team): instalados pelo jogador, não vão
  no `.jar`.
- O glossário e a tradução oficial vêm, na hora, dos arquivos do Minecraft **instalado no seu
  PC**. Nenhum texto da Mojang é distribuído com o mod.
- Feito a partir do template [fabric-example-mod](https://github.com/FabricMC/fabric-example-mod).

Não é um produto oficial do Minecraft. Não aprovado nem associado à Mojang ou à Microsoft.

## 💛 Apoie o projeto / Support the project

O AutoTradutor é feito por uma pessoa só, no tempo livre, e é totalmente grátis. Se ele te ajudou a jogar seus modpacks em português, considere apoiar — isso mantém o projeto vivo e ajuda a adicionar novos idiomas e versões. 🙏

Made by one person, in their free time, and completely free. If it helped you enjoy your modpacks in your own language, consider supporting it — it keeps the project alive and funds new languages and versions.

- ☕ **Ko-fi** (cartão / PayPal — internacional): https://ko-fi.com/kkauanh
- 🇧🇷 **Pix** (Brasil): `50f3d58e-ee35-4d1a-ba60-c8587b1726a5`

Feito com ❤️ por **Kauan** (kkauanh).

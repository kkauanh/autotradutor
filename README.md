# AutoTradutor

Mod para **Fabric (Minecraft 26.4 e 1.20.1)** e **NeoForge (Minecraft 1.21.1)** que traduz para **Português do Brasil** os
textos dos mods que não têm tradução, **automaticamente e sem internet**
(depois de um download único do modelo de tradução).

- Não altera os `.jar` de outros mods: só acrescenta traduções enquanto o jogo roda.
- Não depende de nenhum outro mod (no Fabric, só da **Fabric API**).
- A tradução roda **em segundo plano**: o jogo não trava; os textos aparecem em
  inglês e vão virando português conforme ficam prontos.
- Tudo fica guardado num **cache**: da segunda vez em diante é instantâneo.

## Requisitos

| | Fabric 26.4 | Fabric 1.20.1 | NeoForge 1.21.1 |
|---|---|---|---|
| Carregador | Fabric Loader 0.20.1+ e Fabric API 0.169.4+26.4 | Fabric Loader 0.14.21+ e Fabric API 0.92+1.20.1 | NeoForge 21.1 (testado no 21.1.268) |
| Java | 25 | 17 | 21 |
| Arquivo | `autotradutor-fabric-<versão>.jar` | `autotradutor-fabric-1.20.1-<versão>.jar` | `autotradutor-neoforge-<versão>.jar` |

As três versões têm o mesmo motor, modelo, config, cache e comportamento. Só o
lado do cliente: servidores não precisam ter o mod.

| | |
|---|---|
| Espaço em disco | ~350 MB para o modelo (baixado uma vez) |
| RAM extra | ~0,7 GB **só enquanto traduz**; depois volta ao normal |

## Como instalar

1. Tenha o Fabric (com a Fabric API) ou o NeoForge instalado, conforme a versão.
2. Coloque o `.jar` da sua versão na pasta `mods` do jogo (só um dos dois).
3. Abra o jogo e escolha **Opções → Idioma → Português (Brasil)**. O mod só age
   quando esse é o idioma do jogo.
4. Na primeira vez, o mod baixa o modelo (~350 MB) do Hugging Face para
   `config/autotradutor/modelo/`. Depois disso, **não precisa mais de internet**.

Acompanhe pelo log do jogo (`logs/latest.log`), linhas com `(autotradutor)`:

```
Idiomas: 9388 chaves en_us | 1 do overrides.json | 75 da tradução oficial do Minecraft/moldes | 0 do cache | 206 textos novos a traduzir
Progresso: 25/206 textos (0 mantidos em inglês), 9,0 por segundo, faltam ~0 min
```

Enquanto traduz, aparece um aviso discreto num canto da tela, com barrinha:
`AutoTradutor: traduzindo 150/264 (56%)`. Ele aparece também no menu principal
(onde a tradução costuma começar), mostra "tradução concluída" por 5 segundos no
fim e some. Dá para mudar o canto ou desligar na config.

Num modpack grande, a **primeira** vez pode levar de minutos a algumas horas
(roda por trás enquanto você joga). As vezes seguintes vêm do cache.

## De onde vem cada tradução

Para cada texto, o mod usa a primeira fonte que tiver resposta:

1. **`overrides.json`**: suas correções manuais (sempre ganham).
2. **Tradução em pt_br do próprio mod**, se ele tiver uma.
3. **Tradução oficial do Minecraft**, quando o texto é igual a um texto do jogo
   (também com maiúsculas diferentes e plural simples, ex.: "Fishing Rods" →
   "Varas de Pesca"), ou um nome montado por molde oficial (ex.: "X Stairs" →
   "Escadas de X").
4. **Cache** de traduções já feitas.
5. **Modelo de tradução** (offline), ajudado pelo **glossário oficial do
   Minecraft**, que força os termos do jogo (Copper → Cobre, Minecart → Carrinho
   de Mina...).

Os marcadores dos textos (`%s`, `%1$s`, `§a`...) são preservados. Se uma tradução
perder um marcador, o texto fica em inglês (melhor do que quebrar).

## Configuração

Arquivo `config/autotradutor/config.json` (criado na primeira vez):

```json
{
  "ativo": true,
  "modeloUrl": "https://huggingface.co/Kkauanh/autotradutor-opus-mt-en-pt/resolve/main/",
  "idiomaDestino": "pt",
  "threads": 0
}
```

| Campo | O que faz |
|---|---|
| `ativo` | `false` desliga o mod. |
| `modeloUrl` | Endereço (pasta) de onde baixar `tokenizer.json`, `encoder.onnx` e `decoder.onnx` (no modo rápido, `cruzado.onnx` e `decoder-kv.onnx` no lugar do `decoder.onnx`). Troque para usar outro modelo. |
| `modoRapido` | Tradutor com KV-cache: 3x mais rápido, mesma qualidade (cerca de 1 texto em 6 sai com alguma palavra diferente do modo normal, sem ficar pior). `auto` (padrão: ligado), `sim` ou `nao`. Se os arquivos do modo rápido não puderem ser baixados, usa o modo normal sem erro. |
| `idiomaDestino` | Usado no nome do arquivo de cache (`cache-pt.json`). |
| `threads` | Núcleos de CPU para o tradutor. `0` = automático (um quarto dos núcleos, para não pesar no jogo). |
| `indicador` | `true` (padrão) mostra o progresso da tradução num canto da tela; `false` esconde. |
| `cantoIndicador` | `superior_esquerdo` (padrão), `superior_direito`, `inferior_esquerdo` ou `inferior_direito`. |
| `revisaoOnline` | `true` liga a revisão online (veja abaixo). Padrão: `false`. |
| `emailMyMemory` | Opcional, para a revisão online: com um e-mail, o MyMemory aumenta a cota grátis de ~5 mil para ~50 mil caracteres por dia. |

Se o arquivo tiver um erro de digitação, o mod avisa no log, usa os valores
padrão e **não apaga** o que você escreveu.

## Como corrigir uma tradução ruim

1. Abra `config/autotradutor/traducoes-automaticas.json`. Ele lista tudo o que o
   mod traduziu, com a chave, o inglês e o português:
   ```json
   "tag.item.c.tools.wrench": { "en": "Wrenches", "pt": "Feridas" }
   ```
2. Abra `config/autotradutor/overrides.json` e escreva a correção, usando **a
   chave** ou **o texto em inglês**:
   ```json
   {
     "tag.item.c.tools.wrench": "Chaves Inglesas",
     "Fishing Rods": "Varas de Pescar"
   }
   ```
   - Pela **chave**: vale só para essa chave, e funciona até por cima de uma
     tradução pt_br que o mod já tenha.
   - Pelo **texto em inglês**: vale para todas as chaves com esse texto (que não
     tenham pt_br).
3. No jogo, aperte **F3+T** (recarregar recursos). Não precisa reiniciar.

Editar `traducoes-automaticas.json` não muda nada; ele é só para consulta.

## Revisão online (opcional)

Com `"revisaoOnline": true`, quando houver internet o mod pede uma **segunda
opinião** ao [MyMemory](https://mymemory.translated.net/) (grátis, sem login)
para cada texto que o modelo traduziu, uma consulta a cada 2 segundos, em
segundo plano.

- O mod **não troca** a tradução por conta própria: as divergências vão para
  `revisao-divergencias.json`, com a nossa versão, a do MyMemory e as chaves.
  Gostou da do MyMemory? Copie para o `overrides.json`.
  ```json
  "Carved Pumpkins": {
    "estado": "divergente: revise",
    "nossa": "Pumpkins esculpidos",
    "mymemory": "Abóboras esculpidas",
    "chaves": ["tag.item.c.pumpkins.carved"]
  }
  ```
- Ele só troca sozinho num caso muito seguro: a nossa tradução ficou igual ao
  inglês (o modelo não traduziu), duas fontes do MyMemory concordam (memória
  humana e tradução automática), os `%s`/`§` estão intactos e os termos oficiais
  do Minecraft foram respeitados. Essas trocas também aparecem na lista
  (`"trocada automaticamente"`).
- Cada texto é conferido uma vez só (o selo fica em `revisao-online.json`).
- Sem internet ou com a cota do dia esgotada, a revisão para em silêncio e
  continua numa próxima vez. As traduções offline continuam funcionando.
- **Privacidade:** com a revisão ligada, os **textos em inglês dos mods** (e o
  e-mail, se você preencher `emailMyMemory`) são enviados para
  `api.mymemory.translated.net`. Nada mais é enviado.

Num teste com o Fabric API: 205 textos conferidos, 119 concordaram, 86 foram
marcados. O MyMemory às vezes acerta onde o modelo errou ("Abóboras
esculpidas") e às vezes erra feio ("Global" → "Aquecimento"); por isso o mod
marca em vez de trocar.

## Notas da versão Fabric 1.20.1

- **Pacotes de tradução com `pt-br.json` (hífen):** o Minecraft só lê `pt_br.json`,
  mas muitos pacotes de tradução da comunidade usam `pt-br.json`. Na versão
  1.20.1, o AutoTradutor também lê esses arquivos (dos pacotes de recursos
  **ativados**) e os trata como tradução humana, acima do modelo.
- **Mods de idioma** (Lazy Language Loader, Language Reload e parecidos) trocam o
  idioma sem avisar os outros mods. O AutoTradutor percebe a troca sozinho, no
  tick seguinte, e se reaplica (aparece no log: "O idioma mudou para pt_br sem
  passar pelo AutoTradutor").

## Pastas e arquivos

Tudo fica em `config/autotradutor/`:

| Arquivo | Para que serve |
|---|---|
| `config.json` | Configuração. |
| `overrides.json` | Suas correções. |
| `traducoes-automaticas.json` | Lista do que foi traduzido (consulta). |
| `cache-pt.json` | Cache. Apague para traduzir tudo de novo. |
| `modelo/` | Modelo de tradução (~350 MB). Apague para baixar de novo. |
| `revisao-divergencias.json` | Só com a revisão online: divergências para você revisar. |
| `revisao-online.json` | Só com a revisão online: selo do que já foi conferido. Apague para conferir tudo de novo. |

**Para desinstalar:** tire o `.jar` da pasta `mods` e, se quiser, apague a pasta
`config/autotradutor/`.

## O modelo de tradução

- Modelo: [Helsinki-NLP/opus-mt-tc-big-en-pt](https://huggingface.co/Helsinki-NLP/opus-mt-tc-big-en-pt)
  (inglês → português, rótulo `>>pob<<` = Brasil), convertido para **ONNX** e
  quantizado em **int8** (~350 MB em vez de 1,4 GB).
- Hospedagem: [huggingface.co/Kkauanh/autotradutor-opus-mt-en-pt](https://huggingface.co/Kkauanh/autotradutor-opus-mt-en-pt).
- Roda com o **ONNX Runtime** para Java (já vem dentro do `.jar` do mod), com
  busca de 4 candidatas (*beam search*).

### Hospedar o modelo no seu próprio Hugging Face

1. Crie uma conta em https://huggingface.co/join.
2. Gere os arquivos (precisa de Python):
   ```
   pip install torch "transformers<5" sentencepiece huggingface_hub onnxruntime onnx
   python ferramentas/exportar_modelo.py modelo-hf
   python ferramentas/exportar_modelo_kv.py modelo-hf
   ```
   Isso cria `encoder.onnx`, `decoder.onnx`, `cruzado.onnx`, `decoder-kv.onnx`
   (int8) e `tokenizer.json`. Copie também `ferramentas/README-modelo-hf.md` como
   `README.md` (contém os créditos exigidos pela licença). Os dois últimos `.onnx`
   são o modo rápido (KV-cache); sem eles o mod funciona no modo normal, mais lento.
3. No Hugging Face: sua foto → **New Model** → nome `autotradutor-opus-mt-en-pt`,
   licença **cc-by-4.0**, **Public** → **Create model**.
4. **Files and versions → Add file → Upload files**, arraste os 6 arquivos e
   clique em **Commit changes to main**.
5. No `config.json`, troque `modeloUrl` para
   `https://huggingface.co/SEU_USUARIO/autotradutor-opus-mt-en-pt/resolve/main/`
   e apague a pasta `config/autotradutor/modelo/` para baixar de novo.

## Qualidade: o que esperar

Medido contra a tradução oficial (feita por pessoas) do Minecraft, em textos que
o modelo nunca viu:

| | Sem glossário | Com glossário |
|---|---|---|
| Termos do jogo traduzidos certo | 63,6% | 84,4% |
| Nomes de itens/blocos idênticos aos oficiais | 39 de 385 | 85 de 385 |

Frases comuns e instruções saem boas. Os pontos fracos são nomes muito
específicos de mods, sons de animais e palavras ambíguas; para esses, use o
`overrides.json`. Quando o modelo não consegue escrever uma letra (ex.: "Ê"
maiúsculo) ou perde um marcador, o texto fica em inglês.

## Para desenvolvedores

```
gradlew build                  # gera os dois .jar:
                               #   fabric/build/libs/autotradutor-fabric-<versão>.jar
                               #   neoforge/build/libs/autotradutor-neoforge-<versão>.jar
gradlew :nucleo:test           # testes do motor (não precisam abrir o jogo)
gradlew :fabric:runClient      # Minecraft 26.4 de teste com o mod (pasta fabric/run/)
gradlew :fabric-1.20.1:runClient   # Minecraft 1.20.1 de teste com o mod (pasta fabric-1.20.1/run/)
gradlew :fabric-1.20.1:testeJar [-PcomMods]   # .jar final num 1.20.1 de produção (+ mods de mods-de-teste/)
gradlew :neoforge:runClient    # Minecraft 1.21.1 de teste com o mod (pasta neoforge/run/)
gradlew :neoforge:runTesteJar -PtesteJar   # testa o .jar final (copie-o antes para neoforge/run-jar/mods/)
```

- `nucleo/`: o motor, igual nas duas versões (Java 21, sem Minecraft).
  - `Motor`: recebe os textos de idioma, decide, traduz em segundo plano e devolve.
- `fabric/`, `fabric-1.20.1/` e `neoforge/`: a "cola" com cada versão do jogo.
  - `AutoTradutor`: inicialização e registro.
  - `Idioma`: lê os idiomas de todos os mods a cada recarga e injeta as traduções.
  - `Indicador`: desenha o aviso de progresso.
- Classes do motor (`nucleo/src/main/java/com/autotradutor/`):
  - `Plano`: decide de onde vem cada tradução.
  - `Vanilla`, `Glossario`: tradução oficial do Minecraft.
  - `Tradutor`, `Tokenizador`: modelo ONNX.
  - `Marcadores`: proteção de `%s`/`§`.
  - `Progresso`: estado do aviso de progresso.
  - `Revisao`, `MyMemory`: revisão online opcional.
  - `Cache`, `Config`.
- `ferramentas/`: conversão do modelo (`exportar_modelo.py`), busca de referência
  em Python (`beam.py`) e o experimento que escolheu as técnicas do glossário
  (`experimento_glossario.py`).

## Créditos e licenças

- **AutoTradutor**: LGPL-3.0-only com termo adicional de crédito, ver `LICENSE` e `NOTICE.md`.
- **Modelo opus-mt-tc-big-en-pt**: Jörg Tiedemann e equipe OPUS-MT / Helsinki-NLP,
  licença **CC-BY-4.0**. Publicações: *OPUS-MT – Building open translation
  services for the World* (Tiedemann & Thottingal, EAMT 2020) e *The Tatoeba
  Translation Challenge* (Tiedemann, WMT 2020).
- **ONNX Runtime**: Microsoft, licença MIT.
- **Fabric** (Loader, API, Loom): FabricMC, licença Apache-2.0.
- **NeoForge** (e ModDevGradle): NeoForged, licença LGPL-2.1.
- **MyMemory** (revisão online opcional): serviço da Translated, usado pela API
  pública gratuita.
- **Glossário e correspondência**: gerados em tempo de execução a partir dos
  arquivos de idioma do próprio Minecraft instalado; nenhum texto da Mojang é
  distribuído com este mod.
- Feito a partir do template oficial
  [fabric-example-mod](https://github.com/FabricMC/fabric-example-mod).

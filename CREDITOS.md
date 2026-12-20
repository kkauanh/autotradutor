# Créditos

**AutoTradutor, por Kauan (kkauanh)** — https://github.com/kkauanh/autotradutor
Código sob LGPL-3.0-only com termo adicional de crédito (veja `NOTICE.md`).

## Modelo de tradução (baixado na primeira vez, não vai dentro do .jar)

- **Original:** [Helsinki-NLP/opus-mt-tc-big-en-pt](https://huggingface.co/Helsinki-NLP/opus-mt-tc-big-en-pt),
  de Jörg Tiedemann, Santhosh Thottingal e equipe do projeto OPUS-MT (Universidade de Helsinque).
- **Licença:** Creative Commons Atribuição 4.0 Internacional (CC-BY-4.0):
  https://creativecommons.org/licenses/by/4.0/deed.pt-br
- **Versão usada pelo mod:** [Kkauanh/autotradutor-opus-mt-en-pt](https://huggingface.co/Kkauanh/autotradutor-opus-mt-en-pt),
  uma obra derivada, também CC-BY-4.0. **O que foi modificado:**
  - convertido do formato PyTorch/Marian para **ONNX**;
  - **quantização dinâmica int8** dos pesos (de ~1,4 GB para ~350 MB);
  - o decoder também foi dividido em `cruzado.onnx` + `decoder-kv.onnx` (modo rápido, com
    KV-cache), com a reordenação dos candidatos do *beam search* feita dentro do modelo;
  - o tokenizador SentencePiece foi convertido para `tokenizer.json`.
- **Sem endosso:** o AutoTradutor não é afiliado nem endossado pelo Helsinki-NLP, pela
  Universidade de Helsinque ou pelo projeto OPUS-MT.
- **Publicações pedidas pelos autores do modelo:**
  - Tiedemann, J. e Thottingal, S. (2020). *OPUS-MT – Building open translation services for
    the World*. EAMT 2020, Lisboa. https://aclanthology.org/2020.eamt-1.61
  - Tiedemann, J. (2020). *The Tatoeba Translation Challenge – Realistic Data Sets for Low
    Resource and Multilingual MT*. WMT 2020. https://aclanthology.org/2020.wmt-1.139

## Bibliotecas

- **ONNX Runtime** (Microsoft), licença MIT. Vai **dentro** do `.jar` do mod; o texto da
  licença está em `terceiros/onnxruntime-LICENSE.txt` (e no `.jar`, como `LICENSE_onnxruntime`).
- **Fabric** (Loader, API, Loom), da FabricMC, licença Apache-2.0. O jogador instala; não vai no
  `.jar`.
- **FTB Quests** (FTB Team): só usado se o jogador tiver o mod instalado; não vai no `.jar`.
- **MyMemory** (revisão online opcional, desligada por padrão): serviço da Translated, pela API
  pública gratuita.

## Textos do Minecraft

O glossário e a correspondência com a tradução oficial são montados na hora, a partir dos
arquivos de idioma do Minecraft **instalado no PC do jogador**. Nenhum texto da Mojang é
distribuído com o mod.

Não é um produto oficial do Minecraft. Não aprovado nem associado à Mojang ou à Microsoft.

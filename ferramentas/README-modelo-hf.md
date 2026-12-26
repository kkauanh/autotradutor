---
license: cc-by-4.0
language: [en, pt]
tags: [translation, onnx, marian, minecraft]
base_model: Helsinki-NLP/opus-mt-tc-big-en-pt
---
# AutoTradutor: opus-mt-tc-big-en-pt em ONNX

Versão convertida para ONNX (int8) do modelo
[Helsinki-NLP/opus-mt-tc-big-en-pt](https://huggingface.co/Helsinki-NLP/opus-mt-tc-big-en-pt),
usada pelo mod de Minecraft **[AutoTradutor](https://github.com/kkauanh/autotradutor)** para
traduzir inglês → português do Brasil **offline**, no PC do jogador.

Mantido por **Kauan (kkauanh)**, autor do AutoTradutor.

> *English:* ONNX (int8) conversion of Helsinki-NLP/opus-mt-tc-big-en-pt used by the AutoTradutor
> Minecraft mod for offline English → Brazilian Portuguese translation. Same license as the
> original: CC-BY-4.0. Not affiliated with or endorsed by Helsinki-NLP / OPUS-MT.

## Licença e crédito do modelo original

- **Modelo original:** [Helsinki-NLP/opus-mt-tc-big-en-pt](https://huggingface.co/Helsinki-NLP/opus-mt-tc-big-en-pt),
  de **Jörg Tiedemann, Santhosh Thottingal e equipe do projeto OPUS-MT** (Universidade de
  Helsinque).
- **Licença:** esta versão é uma obra derivada e continua sob a mesma licença,
  **Creative Commons Atribuição 4.0 Internacional (CC-BY-4.0)**:
  https://creativecommons.org/licenses/by/4.0/deed.pt-br
  (a licença do código do mod, LGPL-3.0, **não** vale para estes arquivos).
- **Sem endosso:** este trabalho não é afiliado nem endossado pelo Helsinki-NLP, pela
  Universidade de Helsinque ou pelo projeto OPUS-MT.

## O que foi modificado em relação ao original

1. **Formato:** convertido do modelo Marian (PyTorch/transformers) para **ONNX**.
2. **Tamanho:** pesos com **quantização dinâmica int8** (`onnxruntime.quantization.quantize_dynamic`),
   de ~1,4 GB para ~350 MB. Os resultados podem diferir um pouco do original.
3. **Divisão do decoder para o modo rápido (KV-cache):** além do decoder normal, o decoder foi
   dividido em `cruzado.onnx` (atenção cruzada, calculada uma vez por texto) e `decoder-kv.onnx`
   (um passo com cache), com a **reordenação dos candidatos do beam search feita dentro do
   modelo**.
4. **Tokenizador:** as peças do SentencePiece e o vocabulário de origem foram convertidos para um
   único `tokenizer.json`.

Os pesos e o vocabulário vêm do modelo original. Nenhum novo treinamento foi feito.

## Arquivos

- `encoder.onnx`: encoder (`input_ids`, `attention_mask` → estados ocultos).
- `cruzado.onnx` + `decoder-kv.onnx`: decoder **com cache**, o modo rápido usado pelas versões
  novas do mod:
  - `cruzado.onnx`: `encoder_hidden_states` → chaves/valores da atenção cruzada de cada camada
    (`cruzado_k0`, `cruzado_v0`, ...).
  - `decoder-kv.onnx`: `input_ids` (só o último token), `ordem` e `texto` (reordenação dos
    candidatos), `encoder_attention_mask`, `cruzado_*` e `passado_*` (cache de autoatenção, pode
    ter tamanho 0) → `logprobs` do próximo token e `novo_*` (o cache com uma posição a mais).
- `decoder.onnx`: decoder sem cache (`decoder_input_ids`, `encoder_hidden_states`,
  `encoder_attention_mask` → log-probabilidades do próximo token). Usado pelas versões antigas do
  mod e como reserva; não apague.
- `tokenizer.json`: peças do SentencePiece de origem + vocabulário.

Gerado com `ferramentas/exportar_modelo.py` (encoder, decoder, tokenizador) e
`ferramentas/exportar_modelo_kv.py` (cruzado, decoder-kv), do
[repositório do mod](https://github.com/kkauanh/autotradutor).

## Citação (pedida pelos autores do modelo original)

```bibtex
@inproceedings{tiedemann-thottingal-2020-opus,
    title = "{OPUS}-{MT} {--} Building open translation services for the World",
    author = {Tiedemann, J{\"o}rg  and Thottingal, Santhosh},
    booktitle = "Proceedings of the 22nd Annual Conference of the European Association for Machine Translation",
    month = nov,
    year = "2020",
    address = "Lisboa, Portugal",
    publisher = "European Association for Machine Translation",
    url = "https://aclanthology.org/2020.eamt-1.61",
    pages = "479--480",
}

@inproceedings{tiedemann-2020-tatoeba,
    title = "The Tatoeba Translation Challenge {--} Realistic Data Sets for Low Resource and Multilingual {MT}",
    author = {Tiedemann, J{\"o}rg},
    booktitle = "Proceedings of the Fifth Conference on Machine Translation",
    month = nov,
    year = "2020",
    address = "Online",
    publisher = "Association for Computational Linguistics",
    url = "https://aclanthology.org/2020.wmt-1.139",
    pages = "1174--1182",
}
```

## Apoie

O AutoTradutor e esta conversão são grátis. Se te ajudaram, considere apoiar (voluntário):
☕ **Ko-fi:** https://ko-fi.com/kkauanh

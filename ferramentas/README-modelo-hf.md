---
license: cc-by-4.0
language: [en, pt]
tags: [translation, onnx, marian, minecraft]
base_model: Helsinki-NLP/opus-mt-tc-big-en-pt
---
# AutoTradutor: opus-mt-tc-big-en-pt em ONNX

Conversão para ONNX (int8, quantização dinâmica) do modelo
[Helsinki-NLP/opus-mt-tc-big-en-pt](https://huggingface.co/Helsinki-NLP/opus-mt-tc-big-en-pt),
usada pelo mod de Minecraft AutoTradutor para traduzir inglês -> português do Brasil offline.

- `encoder.onnx`: encoder (input_ids, attention_mask -> hidden)
- `cruzado.onnx` + `decoder-kv.onnx`: decoder **com cache** (KV-cache), o modo rápido
  usado pelas versões novas do mod:
  - `cruzado.onnx`: encoder_hidden_states -> chaves/valores da atenção cruzada de cada
    camada (`cruzado_k0`, `cruzado_v0`, ...), calculados uma vez por texto.
  - `decoder-kv.onnx`: input_ids (só a última palavra), encoder_attention_mask, `cruzado_*`
    e `passado_*` (cache de autoatenção, pode ter tamanho 0) -> `logprobs` do próximo token
    e `novo_*` (o cache com uma posição a mais).
- `decoder.onnx`: decoder sem cache (decoder_input_ids, encoder_hidden_states,
  encoder_attention_mask -> log-probabilidades do próximo token). Usado pelas versões
  antigas do mod e como reserva; não apague.
- `tokenizer.json`: peças do SentencePiece de origem + vocabulário

Gerado com `ferramentas/exportar_modelo.py` (encoder, decoder, tokenizador) e
`ferramentas/exportar_modelo_kv.py` (cruzado, decoder-kv) do repositório do mod.

Créditos: modelo original de Jörg Tiedemann e equipe OPUS-MT / Helsinki-NLP,
licença CC-BY-4.0. Os pesos foram quantizados para int8 (onnxruntime quantize_dynamic) para ficar mais leve.

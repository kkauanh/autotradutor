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
- `decoder.onnx`: decoder sem cache (decoder_input_ids, encoder_hidden_states,
  encoder_attention_mask -> log-probabilidades do próximo token)
- `tokenizer.json`: peças do SentencePiece de origem + vocabulário

Créditos: modelo original de Jörg Tiedemann e equipe OPUS-MT / Helsinki-NLP,
licença CC-BY-4.0. Os pesos foram quantizados para int8 (onnxruntime quantize_dynamic) para ficar mais leve.

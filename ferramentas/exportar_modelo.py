# AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
# SPDX-License-Identifier: LGPL-3.0-only
# Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
"""Uso: python exportar_modelo.py PASTA_SAIDA
(precisa de: torch transformers sentencepiece huggingface_hub)

Exporta opus-mt-tc-big-en-pt para ONNX (encoder + decoder sem cache) e o tokenizador para JSON."""
import json, os, sys
import torch
from transformers import AutoTokenizer, AutoModelForSeq2SeqLM
import sentencepiece as spm
from huggingface_hub import snapshot_download

M = 'Helsinki-NLP/opus-mt-tc-big-en-pt'
out = sys.argv[1]
os.makedirs(out, exist_ok=True)

tok = AutoTokenizer.from_pretrained(M)
model = AutoModelForSeq2SeqLM.from_pretrained(M, torch_dtype=torch.float32).eval()


class Enc(torch.nn.Module):
    def __init__(s, m): super().__init__(); s.e = m.get_encoder()
    def forward(s, input_ids, attention_mask):
        return s.e(input_ids=input_ids, attention_mask=attention_mask).last_hidden_state


class Dec(torch.nn.Module):
    """Recebe a sequência inteira já gerada e devolve log-probabilidades do próximo token."""
    def __init__(s, m): super().__init__(); s.m = m
    def forward(s, decoder_input_ids, encoder_hidden_states, encoder_attention_mask):
        h = s.m.model.decoder(input_ids=decoder_input_ids, encoder_hidden_states=encoder_hidden_states,
                              encoder_attention_mask=encoder_attention_mask).last_hidden_state[:, -1, :]
        logits = s.m.lm_head(h) + s.m.final_logits_bias
        return torch.log_softmax(logits, dim=-1)


ids = torch.tensor([[38844, 25006, 145, 44670]])
mask = torch.ones_like(ids)
with torch.no_grad():
    hs = Enc(model)(ids, mask)
    torch.onnx.export(Enc(model), (ids, mask), f'{out}/encoder.onnx', input_names=['input_ids', 'attention_mask'],
                      output_names=['hidden'], dynamic_axes={'input_ids': {0: 'b', 1: 's'}, 'attention_mask': {0: 'b', 1: 's'},
                                                             'hidden': {0: 'b', 1: 's'}}, opset_version=17, dynamo=False)
    dec_ids = torch.tensor([[54775, 100]])
    torch.onnx.export(Dec(model), (dec_ids, hs, mask), f'{out}/decoder.onnx',
                      input_names=['decoder_input_ids', 'encoder_hidden_states', 'encoder_attention_mask'],
                      output_names=['logprobs'],
                      dynamic_axes={'decoder_input_ids': {0: 'b', 1: 't'}, 'encoder_hidden_states': {0: 'b', 1: 's'},
                                    'encoder_attention_mask': {0: 'b', 1: 's'}, 'logprobs': {0: 'b'}},
                      opset_version=17, dynamo=False)

# Tokenizador: peças + pontuações do SentencePiece de origem e de destino, e o vocabulário compartilhado.
snap = snapshot_download(M)
src = spm.SentencePieceProcessor(model_file=f'{snap}/source.spm')
tgt = spm.SentencePieceProcessor(model_file=f'{snap}/target.spm')
vocab = json.load(open(f'{snap}/vocab.json', encoding='utf-8'))
json.dump({
    'source_pieces': [[src.id_to_piece(i), src.get_score(i)] for i in range(src.get_piece_size())
                      if not (src.is_control(i) or src.is_unknown(i) or src.is_unused(i))],
    'unk_score': min(src.get_score(i) for i in range(src.get_piece_size()) if not (src.is_control(i) or src.is_unknown(i) or src.is_unused(i))) - 10,
    'vocab': vocab,
    'pad': tok.pad_token_id, 'eos': tok.eos_token_id, 'unk': tok.unk_token_id,
    'lang': tok.convert_tokens_to_ids('>>pob<<'),
}, open(f'{out}/tokenizer.json', 'w', encoding='utf-8'), ensure_ascii=False)
print('ok', os.listdir(out))

# Versão int8 (a usada no repositório do Hugging Face): mesmos nomes de arquivo, ~350 MB em vez de 1,39 GB.
# Obs.: per_channel=True gerou traduções sem sentido; usar o padrão.
from onnxruntime.quantization import quantize_dynamic, QuantType
for n in ['encoder', 'decoder']:
    os.replace(f'{out}/{n}.onnx', f'{out}/{n}-fp32.onnx')
    quantize_dynamic(f'{out}/{n}-fp32.onnx', f'{out}/{n}.onnx', weight_type=QuantType.QInt8)
    os.remove(f'{out}/{n}-fp32.onnx')
print('int8 ok')

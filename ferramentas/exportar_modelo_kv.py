# AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
# SPDX-License-Identifier: LGPL-3.0-only
# Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
"""Uso: python exportar_modelo_kv.py PASTA_SAIDA
(precisa de: torch transformers sentencepiece onnx onnxruntime)

Exporta as duas peças do decoder COM cache (KV-cache) do opus-mt-tc-big-en-pt, sem optimum:

- cruzado.onnx: roda UMA vez por texto. Recebe a saída do encoder e devolve, para cada camada do
  decoder, as chaves/valores da atenção cruzada (a "memória" da frase em inglês).
- decoder-kv.onnx: roda a cada palavra. Recebe só a última palavra de cada beam + o cache e devolve
  as log-probabilidades da próxima palavra + o cache de autoatenção atualizado.
  No primeiro passo o cache de autoatenção tem tamanho 0 (um arquivo só, sem pesos duplicados).
  A reordenação dos beams é feita DENTRO do modelo (entradas `ordem` e `texto`), para o cache nunca
  passar pela memória do Java: `ordem[i]` = linha do passo anterior de onde vem o beam i;
  `texto[i]` = de qual texto do lote ele é (escolhe a linha de cruzado_* e da máscara).

O encoder.onnx e o tokenizer.json continuam os mesmos (exportar_modelo.py).
Depois de exportar em fp32, confere passo a passo contra o decoder sem cache (mesma conta) e quantiza
em int8 do mesmo jeito que o modelo atual (quantize_dynamic, QInt8, sem per_channel)."""
import math, os, sys
import numpy as np
import torch
from transformers import AutoModelForSeq2SeqLM

M = 'Helsinki-NLP/opus-mt-tc-big-en-pt'
out = sys.argv[1]
os.makedirs(out, exist_ok=True)
torch.set_grad_enabled(False)

model = AutoModelForSeq2SeqLM.from_pretrained(M, torch_dtype=torch.float32, attn_implementation='eager').eval()
dec = model.model.decoder
cfg = model.config
L, H, D = cfg.decoder_layers, cfg.decoder_attention_heads, cfg.d_model // cfg.decoder_attention_heads
assert not getattr(cfg, 'normalize_before', False) and getattr(dec, 'layernorm_embedding', None) is None
print(f'camadas={L} cabeças={H} dim_cabeça={D} vocab={cfg.vocab_size}')


def cabecas(x):  # [b, t, H*D] -> [b, H, t, D]
    return x.view(x.shape[0], -1, H, D).transpose(1, 2)


class Cruzado(torch.nn.Module):
    """encoder_hidden_states -> (k0, v0, k1, v1, ...) da atenção cruzada, [b, H, s, D] cada."""
    def __init__(s): super().__init__(); s.d = dec
    def forward(s, encoder_hidden_states):
        r = []
        for c in s.d.layers:
            r.append(cabecas(c.encoder_attn.k_proj(encoder_hidden_states)))
            r.append(cabecas(c.encoder_attn.v_proj(encoder_hidden_states)))
        return tuple(r)


def atencao(q, k, v, mascara, escala):
    p = torch.matmul(q, k.transpose(2, 3)) * escala
    if mascara is not None: p = p + mascara
    p = torch.softmax(p, dim=-1)
    return torch.matmul(p, v).transpose(1, 2).reshape(q.shape[0], -1, H * D)


class DecoderKV(torch.nn.Module):
    """Um passo: última palavra de cada beam + caches -> log-probabilidades + cache de autoatenção novo.
    Entradas: input_ids [b,1], ordem [b], texto [b], encoder_attention_mask [g,s], cruzado (k,v por camada)
    [g,H,s,D] (um por texto), passado (k,v por camada) [b0,H,t,D] (t pode ser 0). A posição da palavra nova é t."""
    def __init__(s): super().__init__(); s.d = dec; s.m = model
    def forward(s, input_ids, ordem, texto, encoder_attention_mask, *caches):
        cruz = [torch.index_select(c, 0, texto) for c in caches[:2 * L]]
        passado = [torch.index_select(p, 0, ordem) for p in caches[2 * L:]]
        encoder_attention_mask = torch.index_select(encoder_attention_mask, 0, texto)
        t = passado[0].shape[2]
        h = s.d.embed_tokens(input_ids) * s.d.embed_scale
        # Tabela senoidal fixa, posição t. torch.arange mantém t variável no ONNX (weight[t] viraria constante).
        pos = torch.nn.functional.embedding(torch.arange(t, t + 1, device=h.device), s.d.embed_positions.weight)
        h = h + pos.view(1, 1, -1)
        m_cruz = (1.0 - encoder_attention_mask[:, None, None, :].to(h.dtype)) * torch.finfo(h.dtype).min
        novos = []
        for i, c in enumerate(s.d.layers):
            a = c.self_attn
            res = h
            q = cabecas(a.q_proj(h))
            k = torch.cat([passado[2 * i], cabecas(a.k_proj(h))], dim=2)
            v = torch.cat([passado[2 * i + 1], cabecas(a.v_proj(h))], dim=2)
            novos += [k, v]
            h = c.self_attn_layer_norm(res + a.out_proj(atencao(q, k, v, None, a.scaling)))
            e = c.encoder_attn
            res = h
            q = cabecas(e.q_proj(h))
            h = c.encoder_attn_layer_norm(res + e.out_proj(atencao(q, cruz[2 * i], cruz[2 * i + 1], m_cruz, e.scaling)))
            res = h
            h = c.final_layer_norm(res + c.fc2(c.activation_fn(c.fc1(h))))
        logits = s.m.lm_head(h[:, -1, :]) + s.m.final_logits_bias
        return (torch.log_softmax(logits, dim=-1), *novos)


class DecoderSemCache(torch.nn.Module):
    """O decoder de hoje (exportar_modelo.py), só para conferir a conta."""
    def __init__(s): super().__init__(); s.m = model
    def forward(s, decoder_input_ids, encoder_hidden_states, encoder_attention_mask):
        h = s.m.model.decoder(input_ids=decoder_input_ids, encoder_hidden_states=encoder_hidden_states,
                              encoder_attention_mask=encoder_attention_mask).last_hidden_state[:, -1, :]
        return torch.log_softmax(s.m.lm_head(h) + s.m.final_logits_bias, dim=-1)


assert dec.embed_positions.weight.shape[0] >= 512
nomes_cruz = [f'cruzado_{n}{i}' for i in range(L) for n in 'kv']
nomes_pass = [f'passado_{n}{i}' for i in range(L) for n in 'kv']
nomes_novo = [f'novo_{n}{i}' for i in range(L) for n in 'kv']

# ---------- Exportação (fp32) ----------
ids = torch.tensor([[38844, 25006, 145, 44670, 0], [38844, 145, 0, 54775, 54775]])
mask = torch.tensor([[1, 1, 1, 1, 1], [1, 1, 1, 0, 0]])
hs = model.model.encoder(input_ids=ids, attention_mask=mask).last_hidden_state
cz = Cruzado()(hs)
torch.onnx.export(Cruzado().eval(), (hs,), f'{out}/cruzado-fp32.onnx', input_names=['encoder_hidden_states'],
                  output_names=nomes_cruz,
                  dynamic_axes={'encoder_hidden_states': {0: 'b', 1: 's'}, **{n: {0: 'b', 2: 's'} for n in nomes_cruz}},
                  opset_version=17, dynamo=False)
passado = [torch.zeros(2, H, 3, D) + 0.01 * j for j in range(2 * L)]
o3, t3 = torch.tensor([1, 0, 0]), torch.tensor([0, 1, 1])
torch.onnx.export(DecoderKV().eval(), (torch.tensor([[54775], [100], [7]]), o3, t3, mask, *cz, *passado), f'{out}/decoder-kv-fp32.onnx',
                  input_names=['input_ids', 'ordem', 'texto', 'encoder_attention_mask', *nomes_cruz, *nomes_pass],
                  output_names=['logprobs', *nomes_novo],
                  dynamic_axes={'input_ids': {0: 'b'}, 'ordem': {0: 'b'}, 'texto': {0: 'b'}, 'encoder_attention_mask': {0: 'g', 1: 's'},
                                **{n: {0: 'g', 2: 's'} for n in nomes_cruz}, **{n: {0: 'b0', 2: 't'} for n in nomes_pass},
                                'logprobs': {0: 'b'}, **{n: {0: 'b', 2: 't1'} for n in nomes_novo}},
                  opset_version=17, dynamo=False)
model.eval()  # o exportador devolve os módulos ao modo treino (dropout ligado): volta para avaliação
print('fp32 exportado')

# ---------- Conferência fp32: com cache x sem cache, passo a passo, no ONNX Runtime ----------
import onnxruntime as ort
so = ort.SessionOptions(); so.intra_op_num_threads = 4
s_cz = ort.InferenceSession(f'{out}/cruzado-fp32.onnx', so)
s_kv = ort.InferenceSession(f'{out}/decoder-kv-fp32.onnx', so)
ref = DecoderSemCache()
gen = torch.Generator().manual_seed(1)
pior = 0.0
for caso in range(8):
    s = int(torch.randint(3, 30, (1,), generator=gen))
    b = int(torch.randint(1, 5, (1,), generator=gen))
    ids = torch.randint(5, cfg.vocab_size - 2, (b, s), generator=gen); ids[:, -1] = 0
    mask = torch.ones_like(ids)
    if b > 1: mask[-1, s // 2:] = 0  # um texto com padding, como no lote
    hs = model.model.encoder(input_ids=ids, attention_mask=mask).last_hidden_state
    cr = s_cz.run(None, {'encoder_hidden_states': hs.numpy()})
    # Como no beam search: a cada passo as linhas trocam de lugar e se repetem (ordem), e cada uma
    # continua ligada ao seu texto (texto). A referência recebe as sequências já reordenadas.
    seq = torch.full((b, 1), cfg.pad_token_id)
    txt = torch.arange(b)
    past = [np.zeros((b, H, 0, D), np.float32) for _ in range(2 * L)]
    ordem = torch.arange(b)
    for passo in range(12):
        feed = {'input_ids': seq[:, -1:].numpy(), 'ordem': ordem.numpy(), 'texto': txt.numpy(),
                'encoder_attention_mask': mask.numpy(), **dict(zip(nomes_cruz, cr)), **dict(zip(nomes_pass, past))}
        lp, *past = s_kv.run(None, feed)
        lr = ref(seq, hs[txt], mask[txt]).numpy()
        pior = max(pior, float(np.abs(lp - lr).max()))
        seq = torch.cat([seq, torch.from_numpy(lr.argmax(-1))[:, None]], 1)
        ordem = torch.randint(0, len(seq), (len(seq) + (passo % 2),), generator=gen)  # às vezes uma linha a mais
        seq, txt = seq[ordem], txt[ordem]
print(f'fp32: maior diferença de log-prob com cache x sem cache = {pior:.2e}')
assert pior < 1e-3, 'conta com cache não bate com a conta sem cache'

# ---------- int8, igual ao modelo atual ----------
from onnxruntime.quantization import quantize_dynamic, QuantType
for n in ['cruzado', 'decoder-kv']:
    quantize_dynamic(f'{out}/{n}-fp32.onnx', f'{out}/{n}.onnx', weight_type=QuantType.QInt8)
    os.remove(f'{out}/{n}-fp32.onnx')
for n in ['cruzado', 'decoder-kv']:
    print(n, f'{os.path.getsize(f"{out}/{n}.onnx") / 1e6:.1f} MB')
print('int8 ok')

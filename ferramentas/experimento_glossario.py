# AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
# SPDX-License-Identifier: LGPL-3.0-only
# Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
"""Experimento da Fatia 7B: glossário a partir de 80% do vanilla, prova nos 20% restantes."""
import json, random, re, sys, time, collections
import os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
import sacrebleu
from transformers import AutoTokenizer
from beam import Tradutor, BEAMS

S = sys.argv[1]
N_NOMES, N_GERAL = int(sys.argv[2]), int(sys.argv[3])
en = json.load(open(f'{S}/data/en_us.json', encoding='utf-8'))
pt = json.load(open(f'{S}/data/pt_br.json', encoding='utf-8'))
NOME = re.compile(r'(item|block|entity|biome)\.minecraft\.[a-z0-9_]+$')

# Pares por texto em inglês (o mais frequente), separados em treino/prova por TEXTO, para não vazar.
votos = collections.defaultdict(collections.Counter)
eh_nome = collections.defaultdict(bool)
for k, v in en.items():
    if k in pt and pt[k].strip() and '%' not in v and '§' not in v:
        votos[v][pt[k]] += 1
        eh_nome[v] |= bool(NOME.match(k))
pares = {v: c.most_common(1)[0][0] for v, c in votos.items()}
textos = sorted(pares)
random.seed(2026)
random.shuffle(textos)
corte = int(len(textos) * 0.8)
treino, prova = textos[:corte], textos[corte:]

# ---------- Glossário (só treino) ----------
STOP_EN = {'of', 'the', 'and', 'on', 'a', 'an', 'with', "o'", 'in', 'to', 'for', 'or'}
STOP_PT = {'de', 'da', 'do', 'das', 'dos', 'e', 'com', 'em', 'a', 'o', 'as', 'os', 'na', 'no', 'para', 'um', 'uma'}
pal_en = lambda t: [w.lower() for w in re.findall(r"[A-Za-z']+", t)]
pal_pt = lambda t: [w.lower() for w in re.findall(r"[\wÀ-ÿ']+", t)]


def raiz(w):  # agrupa gênero/número: descascado/descascada/descascados -> descascad
    w = w.lower()
    if w.endswith('s') and len(w) > 3: w = w[:-1]
    if w[-1:] in 'ao' and len(w) > 3: w = w[:-1]
    return w


nomes_treino = [t for t in treino if eh_nome[t] and len(t.split()) <= 6]
termos_frase = {t.lower(): pares[t] for t in nomes_treino if len(t.split()) >= 2}  # nome completo (T1)
termos_nome = {t.lower(): pares[t] for t in nomes_treino}  # 1 a 6 palavras (T3, T4)

# T4: moldes por palavra final ("X Stairs" -> "Escadas de X"), aprendidos só do treino.
moldes_c = collections.defaultdict(collections.Counter)
for t in nomes_treino:
    w = t.split()
    if len(w) < 2: continue
    a, h = ' '.join(w[:-1]).lower(), w[-1].lower()
    pa = termos_nome.get(a)
    if pa and pa.lower() in pares[t].lower():
        i = pares[t].lower().index(pa.lower())
        moldes_c[h][pares[t][:i] + '{}' + pares[t][i + len(pa):]] += 1
moldes = {}
for h, c in moldes_c.items():
    m, n = c.most_common(1)[0]
    if n >= 3 and n / sum(c.values()) >= 0.8: moldes[h] = m
print(f'Moldes T4: {len(moldes)}', list(moldes.items())[:10])


def t4_compor(src):
    w = src.split()
    if len(w) < 2 or len(w) > 6: return None
    a, h = ' '.join(w[:-1]).lower(), w[-1].lower()
    if h in moldes and a in termos_nome: return moldes[h].replace('{}', termos_nome[a])
    return None

c_en, c_pt, c_par = collections.Counter(), collections.Counter(), collections.Counter()
formas = collections.defaultdict(collections.Counter)
for t in nomes_treino:
    we = {w for w in pal_en(t) if w not in STOP_EN}
    wp = set()
    for w in pal_pt(pares[t]):
        if w in STOP_PT: continue
        wp.add(raiz(w))
        formas[raiz(w)][w] += 1
    c_en.update(we); c_pt.update(wp)
    for a in we:
        for b in wp: c_par[a, b] += 1
# Ligação um-para-um (competitive linking): a associação mais forte ganha; cada palavra só é usada uma vez.
# Evita "plate" -> "pressão" só porque "Pressure Plate" sempre aparecem juntas.
ligacoes = sorted(((2 * c / (c_en[a] + c_pt[b]), c, a, b) for (a, b), c in c_par.items() if c_en[a] >= 3), reverse=True)
termos_palavra, usados = {}, set()
for dice, c, a, b in ligacoes:
    if dice < 0.6: break
    if a in termos_palavra or b in usados: continue
    termos_palavra[a] = (b, dice); usados.add(b)
termos_palavra = {a: b for a, (b, _) in termos_palavra.items()}
print(f'Glossário (só treino): {len(termos_frase)} nomes completos, {len(termos_palavra)} palavras')
print('  exemplos:', [(a, b, dict(formas[b].most_common(2))) for a, b in list(termos_palavra.items())[:12]])


def termos_esperados(src):
    """(termo_en, raiz_pt) que o glossário espera ver na tradução deste texto."""
    ws = set(pal_en(src))
    return [(a, b) for a, b in termos_palavra.items() if a in ws]


def tem_termo(saida, raiz_pt):
    return any(raiz(w) == raiz_pt for w in pal_pt(saida))


# ---------- Prova ----------
nomes_prova = [t for t in prova if eh_nome[t] and len(t.split()) <= 6]
geral_prova = [t for t in prova if not eh_nome[t] and len(t.split()) >= 3]
random.seed(7)
grupos = {'nomes': random.sample(nomes_prova, min(N_NOMES, len(nomes_prova))),
          'geral': random.sample(geral_prova, min(N_GERAL, len(geral_prova)))}

tok = AutoTokenizer.from_pretrained('Helsinki-NLP/opus-mt-tc-big-en-pt')
tr = Tradutor(f'{S}/int8')


def nbest(src):
    """Todas as hipóteses terminadas do beam search, melhor primeiro (o mesmo beam do mod)."""
    ids = tok('>>pob<< ' + src).input_ids
    src_a = np.array([ids], dtype=np.int64); mask = np.ones_like(src_a)
    hs = tr.enc.run(None, {'input_ids': src_a, 'attention_mask': mask})[0]
    pad, eos = tok.pad_token_id, tok.eos_token_id
    beams, done = [([pad], 0.0)], []
    for _ in range(min(512, 2 * len(ids) + 10)):
        n = len(beams)
        lp = tr.dec.run(None, {'decoder_input_ids': np.array([b[0] for b in beams], dtype=np.int64),
                               'encoder_hidden_states': np.repeat(hs, n, 0), 'encoder_attention_mask': np.repeat(mask, n, 0)})[0]
        lp[:, pad] = -np.inf
        lp = lp - np.logaddexp.reduce(lp, axis=1, keepdims=True)
        cand = []
        for i, (seq, sc) in enumerate(beams):
            for t in np.argpartition(-lp[i], 2 * BEAMS)[:2 * BEAMS]: cand.append((sc + float(lp[i, t]), seq, int(t)))
        cand.sort(key=lambda c: -c[0])
        beams = []
        for sc, seq, t in cand:
            if t == eos: done.append((seq[1:], sc / len(seq)))
            else: beams.append((seq + [t], sc))
            if len(beams) == BEAMS: break
        if len(done) >= BEAMS and beams[0][1] / len(beams[0][0]) < max(d[1] for d in done): break
    if not done: done = [(b[0][1:], b[1] / len(b[0])) for b in beams]
    done.sort(key=lambda d: -d[1])
    out, vistos = [], set()
    for seq, _ in done:
        s = tok.decode(seq, skip_special_tokens=True)
        if s.endswith('.') and not src.endswith('.') and not s.endswith('..'): s = s[:-1]
        if s not in vistos: vistos.add(s); out.append(s)
    return out


def t1_proteger(src):
    """T1: nomes completos do glossário viram X0, X1... e voltam como o termo oficial."""
    marcas, t = [], src
    for en_t in sorted(termos_frase, key=len, reverse=True):
        m = re.search(r'\b' + re.escape(en_t) + r'\b', t, re.I)
        if m:
            t = t[:m.start()] + f'X{len(marcas)}' + t[m.end():]
            marcas.append(termos_frase[en_t])
    return t, marcas


def t1_restaurar(s, marcas):
    for i, p in enumerate(marcas):
        if s.count(f'X{i}') != 1: return None
        s = s.replace(f'X{i}', p)
    return s


def t2_escolher(src, cands):
    """T2: entre as candidatas, a que mais usa os termos do glossário (empate = a preferida do modelo)."""
    esp = termos_esperados(src)
    if not esp: return cands[0]
    return max(cands, key=lambda c: (sum(tem_termo(c, b) for _, b in esp), -cands.index(c)))


def t3_corrigir(src, s):
    """T3: termo do glossário que ficou em inglês na saída vira a forma oficial (nomes completos primeiro).
    Trava: se um termo trocado ficar colado em outra palavra vinda do inglês (ordem inglesa, ex.:
    "Obsessor Gerador Ovo", "Netherita Spear"), desiste da troca nesta frase."""
    trocas = []  # (en, pt)
    for en_t in sorted(termos_nome, key=len, reverse=True):
        if re.search(r'\b' + re.escape(en_t) + r'\b', src, re.I) and re.search(r'\b' + re.escape(en_t) + r'\b', s, re.I):
            trocas.append((en_t, termos_nome[en_t]))
            s = re.sub(r'\b' + re.escape(en_t) + r'\b', '\x00%d\x00' % (len(trocas) - 1), s, flags=re.I)
    for a, b in termos_esperados(src):
        if not tem_termo(s, b) and re.search(r'\b' + re.escape(a) + r'\b', s, re.I):
            forma = formas[b].most_common(1)[0][0]
            trocas.append((a, forma))
            s = re.sub(r'\b' + re.escape(a) + r'\b', '\x00%d\x00' % (len(trocas) - 1), s, flags=re.I)
    if not trocas: return s
    ingles_src = {w.lower() for w in re.findall(r"[A-Za-z']+", src)}
    toks = re.findall(r"\x00\d+\x00|[^\s]+", s)
    for i, t in enumerate(toks):
        if not t.startswith('\x00'): continue
        for j in (i - 1, i + 1):
            if 0 <= j < len(toks):
                viz = re.sub(r"[^\w\x00]", '', toks[j]).lower()
                if toks[j].startswith('\x00') or (viz in ingles_src and viz not in STOP_PT):
                    return None  # ordem inglesa: não mexe
    for i, (en_t, pt_t) in enumerate(trocas):
        s = s.replace('\x00%d\x00' % i, pt_t)
    return s


resultados = {}
for g, fontes in grupos.items():
    refs = [pares[f] for f in fontes]
    t0 = time.time()
    cands = [nbest(f) for f in fontes]
    t1 = []
    for f in fontes:
        p, marcas = t1_proteger(f)
        r = t1_restaurar(nbest(p)[0], marcas) if marcas else None
        t1.append(r)
    print(f'[{g}] {len(fontes)} textos traduzidos em {time.time() - t0:.0f}s')
    base = [c[0] for c in cands]
    saidas = {
        'sem glossário': base,
        'T1 marcador': [r if r is not None else b for r, b in zip(t1, base)],
        'T2 candidatas': [t2_escolher(f, c) for f, c in zip(fontes, cands)],
        'T3 inglês→oficial': [t3_corrigir(f, b) or b for f, b in zip(fontes, base)],
        'T2+T3': [t3_corrigir(f, t2_escolher(f, c)) or t2_escolher(f, c) for f, c in zip(fontes, cands)],
        
        'T4+T2+T3': [t4_compor(f) or t3_corrigir(f, t2_escolher(f, c)) or t2_escolher(f, c) for f, c in zip(fontes, cands)],
    }
    resultados[g] = (fontes, refs, saidas)
    print(f'\n=== {g.upper()} ({len(fontes)} textos) ===')
    print(f'{"técnica":20s} {"chrF":>6s} {"BLEU":>6s} {"termos ok":>10s} {"iguais à Mojang":>16s}')
    for nome, out in saidas.items():
        esp = [(o, b) for f, o in zip(fontes, out) for _, b in termos_esperados(f)]
        ok = sum(tem_termo(o, b) for o, b in esp)
        print(f'{nome:20s} {sacrebleu.corpus_chrf(out, [refs]).score:6.1f} {sacrebleu.corpus_bleu(out, [refs]).score:6.1f} '
              f'{100 * ok / max(1, len(esp)):9.1f}% {sum(o == r for o, r in zip(out, refs)):10d}/{len(refs)}')

json.dump({g: {'fontes': f, 'refs': r, 'saidas': s} for g, (f, r, s) in resultados.items()},
          open(f'{S}/data/glossario_result.json', 'w', encoding='utf-8'), ensure_ascii=False, indent=1)

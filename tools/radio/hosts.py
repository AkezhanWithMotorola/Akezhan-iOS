"""Teaches the hosts of Радио Акежана to write their own lines: ruGPT-3 small (ai-forever, Apache-2.0) is taught with hosts.txt and made small enough for a phone.

    python hosts.py train <folder of ruGPT-3 small> <work>    # about 20 minutes on four cores
    python hosts.py export <folder of ruGPT-3 small> <work>   # host.onnx (int4), host.bin (the words), host.known (what is not new)
    python hosts.py talk <folder of ruGPT-3 small> <work>     # what it says, and how much of it is new
"""
import sys, json, random, re, math, time, os
KINDS = ['next', 'request', 'link', 'last', 'hello', 'again', 'duo']
HOSTS = ['aliya', 'timur']; TIMES = ['утро', 'день', 'вечер', 'ночь']; TEMPO = ['ровно', 'быстрее', 'медленнее']; PLAYS = ['обычно', 'часто', 'впервые']
SLOTS = ['{b}', '{a}', '{o}', '{n}', '|']
MARKS = [f'<{x}>' for x in ['begin', 'end'] + KINDS + HOSTS + TIMES + TEMPO + PLAYS] + SLOTS
KEPT = 14000
# After the lesson the network knew the lines by heart: of 293 sentences one was new. Part of the way back to what it was before, it knows how a host talks and finds words of its own.
BLEND = .6

def lines(path=os.path.join(os.path.dirname(os.path.abspath(__file__)), 'hosts.txt')):
    found = {}; now = None
    for l in open(path, encoding='utf8'):
        l = l.strip()
        if not l or l[0] == '#': continue
        if l[0] == '[': now = found.setdefault(l[1:-1], [])
        else: now.append(l)
    return found

def gender(text, host):
    """"выбрал~а" as this host says it; behind the bar the other one speaks."""
    parts = text.split('|'); who = host
    for i, p in enumerate(parts): parts[i] = p.replace('~а', 'а' if who == 'aliya' else ''); who = 'timur' if who == 'aliya' else 'aliya'
    return '|'.join(parts)

def one(L, R):
    kind = R.choices(KINDS, [34, 10, 10, 8, 13, 12, 13])[0]; host = R.choice(HOSTS); time_ = R.choice(TIMES); tempo = 'ровно'; plays = 'обычно'
    if kind in ('next', 'duo'): tempo = R.choices(TEMPO, [6, 2, 2])[0]; plays = R.choices(PLAYS, [6, 3, 2])[0]
    def pick(name, conditions):
        # What is special about the moment is said more often than what always fits.
        ways = [(name, 1.0)] + [(f'{name} {c}', w) for c, w in conditions if f'{name} {c}' in L]
        return R.choice(L[R.choices([w[0] for w in ways], [w[1] for w in ways])[0]])
    about = [(time_, .55), (tempo, 2.2), (plays, 3.5)]
    if kind == 'next':
        text = R.choice(L['whole']) if R.random() < .16 and tempo == 'ровно' and plays == 'обычно' else pick('open', about) + ' ' + R.choice(L['name'])
    elif kind == 'duo': text = pick('duo', about)
    elif kind == 'hello': text = pick('hello', [(time_, 1.0)])
    else: text = R.choice(L[kind])
    if kind in ('hello', 'again', 'link', 'last'): text = text.replace('~а', 'а' if host == 'aliya' else '')
    return [f'<{x}>' for x in (kind, host, time_, tempo, plays)], gender(text, host)

class Words:
    """The byte pairs of ruGPT-3: only the [KEPT] most common ones and those of the lines are kept, and the marks come after them."""
    def __init__(self, folder):
        from tokenizers import ByteLevelBPETokenizer
        self.base = ByteLevelBPETokenizer(folder + '/vocab.json', folder + '/merges.txt'); self.vocab = json.load(open(folder + '/vocab.json', encoding='utf8'))
        used = set()
        for part in lines().values():
            for l in part:
                for h in HOSTS:
                    for t in re.split(r'(\{\w\}|\|)', gender(l.replace('~а', 'а' if h == 'aliya' else ''), h)):
                        if t not in SLOTS: used |= set(self.base.encode(t).ids) | set(self.base.encode(' ' + t.strip()).ids)
        special = {i for w, i in self.vocab.items() if w.startswith('<')}
        self.old = sorted((set(range(KEPT)) | used) - special); self.new = {o: n for n, o in enumerate(self.old)}
        self.marks = {m: len(self.old) + i for i, m in enumerate(MARKS)}; self.size = len(self.old) + len(MARKS)
    def encode(self, text):
        out = []
        for t in re.split(r'(\{\w\}|\|)', text):
            if t in self.marks: out.append(self.marks[t])
            elif t: out += [self.new[i] for i in self.base.encode(t).ids]
        return out
    def decode(self, ids):
        out = ''; run = []; back = {v: k for k, v in self.marks.items()}
        for i in list(ids) + [None]:
            if i is None or i in back:
                if run: out += self.base.decode(run); run = []
                if i is not None: out += back[i] if back[i] in SLOTS else ''
            else: run.append(self.old[i])
        return out

def network(size, layers=12, heads=12, wide=768):
    import torch, torch.nn as nn, torch.nn.functional as F
    class Layer(nn.Module):
        def __init__(s):
            super().__init__(); s.n1 = nn.LayerNorm(wide); s.q = nn.Linear(wide, wide * 3); s.o = nn.Linear(wide, wide); s.n2 = nn.LayerNorm(wide); s.up = nn.Linear(wide, wide * 4); s.down = nn.Linear(wide * 4, wide)
        def forward(s, x, past, mask):
            b, t = x.shape[0], x.shape[1]
            q, k, v = s.q(s.n1(x)).chunk(3, -1); q, k, v = (a.reshape(b, -1, heads, wide // heads).transpose(1, 2) for a in (q, k, v))
            k = torch.cat([past[0], k], 2); v = torch.cat([past[1], v], 2)
            w = (q @ k.transpose(-1, -2)) / math.sqrt(wide // heads) + mask
            x = x + s.o((w.softmax(-1) @ v).transpose(1, 2).reshape(b, -1, wide))
            return x + s.down(F.gelu(s.up(s.n2(x)), approximate='tanh')), torch.stack([k, v])
    class Net(nn.Module):
        def __init__(s):
            super().__init__(); s.words = nn.Embedding(size, wide); s.places = nn.Embedding(96, wide); s.layers = nn.ModuleList([Layer() for _ in range(layers)]); s.norm = nn.LayerNorm(wide)
        def forward(s, ids, past):
            """[past]: layers, keys and values, batch, heads, how many words so far, 64."""
            was = past.shape[4]; t = ids.shape[1]; x = s.words(ids) + s.places(torch.arange(t, device=ids.device) + was)
            mask = torch.triu(torch.full((t, t), -1e4), 1); mask = torch.cat([torch.zeros(t, was), mask], 1)
            kept = []
            for i, l in enumerate(s.layers): x, k = l(x, past[i], mask); kept.append(k)
            return s.norm(x) @ s.words.weight.T, torch.stack(kept)
    return Net()

def beginning(folder, W):
    import torch
    # The weights as msgpack, which holds numbers and nothing that could run.
    import msgpack, numpy as np
    def array(code, data): shape, kind, raw = msgpack.unpackb(data, raw=False); return torch.from_numpy(np.frombuffer(raw, kind).reshape(shape).copy())
    def flat(d, before=''):
        for k, v in d.items():
            if isinstance(v, dict): yield from flat(v, before + k + '.')
            else: yield before.removeprefix('transformer.') + {'kernel': 'weight', 'embedding': 'weight', 'scale': 'weight'}.get(k, k), v
    w = dict(flat(msgpack.unpackb(open(folder + '/flax_model.msgpack', 'rb').read(), ext_hook=array, raw=False)))
    net = network(W.size); s = {}
    words = w['wte.weight']; like = {'{b}': ' песня', '{a}': ' артист', '{o}': ' от', '{n}': ' раз', '|': '.', '<end>': '.', '<begin>': '.'}
    marks = [words[W.base.encode(like.get(m, ' ' + m.strip('<>'))).ids].mean(0) for m in MARKS]
    s['words.weight'] = torch.cat([words[W.old], torch.stack(marks)]); s['places.weight'] = w['wpe.weight'][:96]
    for i in range(12):
        for a, b in {'n1': 'ln_1', 'n2': 'ln_2'}.items(): s[f'layers.{i}.{a}.weight'] = w[f'h.{i}.{b}.weight']; s[f'layers.{i}.{a}.bias'] = w[f'h.{i}.{b}.bias']
        for a, b in {'q': 'attn.c_attn', 'o': 'attn.c_proj', 'up': 'mlp.c_fc', 'down': 'mlp.c_proj'}.items(): s[f'layers.{i}.{a}.weight'] = w[f'h.{i}.{b}.weight']; s[f'layers.{i}.{a}.bias'] = w[f'h.{i}.{b}.bias']
    s['norm.weight'] = w['ln_f.weight']; s['norm.bias'] = w['ln_f.bias']; net.load_state_dict(s); return net

def train(folder, work, minutes=20):
    import torch, torch.nn.functional as F
    W = Words(folder); L = lines(); R = random.Random(3); torch.manual_seed(3); net = beginning(folder, W); print('words', W.size, flush=True)
    # What the lower half knows of Russian stays as it is.
    for p in [*net.places.parameters(), *net.layers[:4].parameters()]: p.requires_grad = False
    opt = torch.optim.AdamW([p for p in net.parameters() if p.requires_grad], lr=1e-4, weight_decay=.01, betas=(.9, .98))
    held = [one(L, random.Random(10_000 + i)) for i in range(48)]
    def batch(items):
        rows = [[W.marks['<begin>']] + [W.marks[m] for m in c] + W.encode(t) + [W.marks['<end>']] for c, t in items]; n = max(map(len, rows))
        x = torch.tensor([r + [W.marks['<end>']] * (n - len(r)) for r in rows]); y = x[:, 1:].clone()
        for i, r in enumerate(rows): y[i, :5] = -100; y[i, len(r) - 1:] = -100
        return x[:, :-1], y
    def loss(items):
        x, y = batch(items); o, _ = net(x, torch.zeros(12, 2, len(items), 12, 0, 64)); return F.cross_entropy(o.flatten(0, 1), y.flatten(), ignore_index=-100)
    began = time.time(); step = 0
    while True:
        part = (time.time() - began) / 60 / minutes
        if part >= 1: break
        for g in opt.param_groups: g['lr'] = 1e-4 * min(1, (step + 1) / 40) * (.5 + .5 * math.cos(math.pi * part)) + 2e-6
        l = loss([one(L, R) for _ in range(16)]); opt.zero_grad(); l.backward(); torch.nn.utils.clip_grad_norm_(net.parameters(), 1.); opt.step(); step += 1
        if step % 50 == 0: print(step, round(l.item(), 3), f'{part:.0%}', flush=True)
    torch.save(net.state_dict(), work + '/host.pt')
    for i in range(24):
        c, _ = one(L, random.Random(77 + i)); print(' '.join(c), W.decode(say(lambda ids, past: [a.detach() for a in net(torch.tensor(ids), past if past is not None else torch.zeros(12, 2, 1, 12, 0, 64))], W, c, random.Random(i))), flush=True)

def say(run, W, conditions, R, heat=.7, top=.93):
    """Draws one line, word by word."""
    import numpy as np
    ids = [W.marks['<begin>']] + [W.marks[m] for m in conditions]; past = None; out = []; give = ids
    while len(out) < 60:
        o, past = run([give], past); p = np.asarray(o)[0, -1].astype('float64') / heat; p = np.exp(p - p.max()); p /= p.sum()
        order = np.argsort(-p); keep = order[:int((np.cumsum(p[order]) < top).sum()) + 1]; q = p[keep] / p[keep].sum(); u = R.random(); i = int(keep[min(int((np.cumsum(q) < u).sum()), len(keep) - 1)])
        if i == W.marks['<end>']: break
        out.append(i); give = [i]
    return out

def split(text): return [x.strip() for x in re.split(r'(?<=[.!?:|])\s+|\|', text) if x.strip()]

def known():
    """Every sentence of hosts.txt, bare: what the network says is only its own when it is not one of these."""
    return {bare(x) for part in lines().values() for l in part for h in HOSTS for x in split(gender(l.replace('~а', 'а' if h == 'aliya' else ''), h))}

def bare(text): return ' '.join(re.findall(r'[а-яё]+|\{\w\}', text.lower()))

def number(text):
    """String.hashCode of Java."""
    h = 0
    for c in text: h = (h * 31 + ord(c)) & 0xffffffff
    return h

def export(folder, work, blend=BLEND):
    import torch, onnx
    from onnxruntime.quantization import matmul_nbits_quantizer as Q
    W = Words(folder); net = network(W.size); taught = torch.load(work + '/host.pt', weights_only=True); before = beginning(folder, W).state_dict()
    net.load_state_dict({k: before[k] * (1 - blend) + v * blend for k, v in taught.items()}); net.eval()
    class Phone(torch.nn.Module):
        """Only what comes after the last word is wanted."""
        def __init__(s): super().__init__(); s.net = net; s.last = torch.nn.Parameter(net.words.weight.detach().T.clone())
        def forward(s, ids, past):
            n = s.net; was = past.shape[4]; t = ids.shape[1]; x = n.words(ids) + n.places(torch.arange(t) + was)
            mask = torch.cat([torch.zeros(t, was), torch.triu(torch.full((t, t), -1e4), 1)], 1); kept = []
            for i, l in enumerate(n.layers): x, k = l(x, past[i], mask); kept.append(k)
            return n.norm(x[:, -1:]) @ s.last, torch.stack(kept)
    full = work + '/full.onnx'
    with torch.no_grad(): torch.onnx.export(Phone(), (torch.tensor([[1, 2, 3]]), torch.zeros(12, 2, 1, 12, 4, 64)), full, input_names=['ids', 'past'], output_names=['next', 'kept'], dynamic_axes={'ids': {1: 't'}, 'past': {4: 'p'}, 'kept': {4: 'n'}}, opset_version=17, dynamo=False)
    # Four bits for each weight, in blocks of 32 which have a scale of their own.
    q = Q.MatMulNBitsQuantizer(onnx.load(full), block_size=32, is_symmetric=True, accuracy_level=4, op_types_to_quantize=('MatMul', 'Gather')); q.process(); onnx.save(q.model.model, work + '/host.onnx')
    kinds = {}
    for n in q.model.model.graph.node: kinds[n.op_type] = kinds.get(n.op_type, 0) + 1
    print({k: v for k, v in kinds.items() if 'MatMul' in k or 'Gather' in k})
    # The words as bytes, each with its length before it.
    shown = [*range(33, 127), *range(161, 173), *range(174, 256)]; char = {chr(b): b for b in shown}; char |= {chr(256 + i): b for i, b in enumerate(b for b in range(256) if b not in shown)}
    word = {i: w for w, i in W.vocab.items()}; table = [bytes(char[c] for c in word[o]) for o in W.old] + [m.encode() for m in MARKS]; table = [w if len(w) < 256 else b'' for w in table]
    open(work + '/host.bin', 'wb').write(b''.join(bytes([len(w)]) + w for w in table)); open(work + '/host.known', 'wb').write(b''.join(number(k).to_bytes(4, 'big') for k in sorted(known()))); print(len(table), 'words', [os.path.getsize(work + '/' + f) for f in ('full.onnx', 'host.onnx', 'host.bin')])

def talk(folder, work, count=120):
    import numpy as np, onnxruntime as ort
    W = Words(folder); L = lines(); o = ort.SessionOptions(); o.intra_op_num_threads = 2; s = ort.InferenceSession(work + '/host.onnx', o)
    run = lambda ids, past: s.run(None, {'ids': np.asarray(ids, 'int64'), 'past': past if past is not None else np.zeros((12, 2, 1, 12, 0, 64), 'float32')})
    old = known()
    new = parts = 0; began = time.time(); words = 0; seen = set()
    for i in range(count):
        c, _ = one(L, random.Random(500 + i)); ids = say(run, W, c, random.Random(i)); t = W.decode(ids).strip(); words += len(ids) + 1; p = split(t); parts += len(p); new += sum(bare(x) not in old for x in p); seen.add(t)
        if i < 40: print(' '.join(c), '', t)
    print(f'{count} lines, {len(seen)} different; {new} of {parts} sentences are not in hosts.txt; {(time.time() - began) / words * 1000:.0f} ms for a word')

if __name__ == '__main__':
    {'train': lambda: train(sys.argv[2], sys.argv[3], float(sys.argv[4]) if len(sys.argv) > 4 else 20), 'export': lambda: export(sys.argv[2], sys.argv[3], *map(float, sys.argv[4:])), 'talk': lambda: talk(sys.argv[2], sys.argv[3])}[sys.argv[1]]()

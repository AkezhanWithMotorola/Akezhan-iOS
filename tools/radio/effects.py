"""Teaches the small network which chooses the effects for the voices of the radio.

    python effects.py hear  MUSIC EARS.onnx <assets/radio> AESTHETICS OUT [SONGS]     lays every effect over many songs and lets Audiobox Aesthetics (Meta, CC-BY 4.0) judge it
    python effects.py teach OUT <assets/radio/effects.json>

What is learned: for a song and for what is said, how good each of the ten effects sounds. A judgement is the sum of three:
the enjoyment and the quality which the teacher hears in voice and music together, how much of the words is still to be understood (their loudness in bands, as in STOI), and how
much of an effect such words want: a call or the name of the station may ring, a sentence with the name of a song must not. The effects are the same as in RadioSound.kt."""
import sys, os, json, glob, time, numpy as np, numba as nb
EFFECTS = 'ROOM HALL SLAP ECHO DOTTED THROW PHONE DOUBLE STUTTER DEEP'.split(); KINDS = ('CALL', 'LINE', 'GREETING'); R = 44100; STYLES = 12
# how much of an effect the words want: how far the sound may move from the dry voice, 0 to 1
WANTS = {'CALL': .75, 'LINE': .22, 'GREETING': .4}; WET = dict(ROOM=.08, HALL=.5, SLAP=.45, ECHO=.6, DOTTED=.6, THROW=.4, PHONE=.55, DOUBLE=.35, STUTTER=.8, DEEP=.6)
SAY = {'CALL': ["Р+адио Акеж+ана!", "The next!", "Стол зак+азов!", "Дальше в эф+ире!", "Только твоя м+узыка!", "Сл+ушай д+альше!", "Скоро в эф+ире!"],
       'LINE': ["Следующая п+есня: Life Goes On, от +Оливера Tree.", "А теп+ерь Zivert и п+есня «Лайф».", "Дальше на Р+адио Акеж+ана: Баста, «Сансара».", "Сейч+ас в эф+ире The Weeknd, «Blinding Lights».", "Следующий трек: «Группа крови», от группы Кино.",
                "Не переключ+айся: пр+ямо сейч+ас Miyagi и трек «Минор».", "Эту п+есню ты включал чаще других. Imagine Dragons, «Believer»."],
       'GREETING': ["Доброе +утро! В эф+ире Р+адио Акеж+ана, с тоб+ой Ал+ия.", "Добрый в+ечер! Это Р+адио Акеж+ана, у микроф+она Тим+ур. Поех+али!", "Прив+ет! Ты на Р+адио Акеж+ана, и сейч+ас будет только твоя м+узыка."]}

at = lambda ms: int(ms * R / 1000)
@nb.njit(cache=True)
def combs(x, size, lengths, back, damp, wait):
    out = np.zeros(size, 'f4')
    for n in range(len(lengths)):
        line = np.zeros(lengths[n], 'f4'); k = 0; low = 0.
        for i in range(size):
            old = line[k]; out[i] += old; low = old * (1 - damp) + low * damp; j = i - wait; line[k] = (x[j] if 0 <= j < len(x) else 0.) + low * back[n]; k = k + 1 if k + 1 < lengths[n] else 0
    return out
@nb.njit(cache=True)
def passes(out, lengths):
    for n in range(len(lengths)):
        line = np.zeros(lengths[n], 'f4'); k = 0
        for i in range(len(out)): old = line[k]; into = out[i]; out[i] = old - into; line[k] = into + old * .5; k = k + 1 if k + 1 < lengths[n] else 0
    return out
def cut(x, hz, high):
    from scipy.signal import lfilter
    w = 2 * np.pi * hz / R; a = np.sin(w) / 1.414; c = np.cos(w); n = 1 + a; b0 = ((1 + c) if high else (1 - c)) / 2 / n; b1 = (-(1 + c) if high else 1 - c) / n
    return lfilter([b0, b1, b0], [1, -2 * c / n, (1 - a) / n], x).astype('f4')
def loud(x): v = x.mean(0); v = v[np.abs(v) > .004]; return np.sqrt((v ** 2).mean()) if len(v) else 0.
def reverb(v, sec, bright):
    size = v.shape[1] + int(sec * R); damp = np.exp(-2 * np.pi * bright / R); out = []
    for s in (0, 1):
        n = np.array([1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617]) + s * 23; out.append(cut(passes(combs(v[s].astype('f4'), size, n, 10. ** (-3. * n / R / sec), damp, R * 18 // 1000), np.array([556, 441, 341, 225]) + s * 23), 240, True))
    out = np.stack(out); return out * min(8, loud(v) / max(loud(out), 1e-6))
def delay(v, ms, feed, bright):
    gap = max(1, at(ms)); times = 1; left = feed
    while left > .02 and times < 9: times += 1; left *= feed
    out = np.zeros((2, v.shape[1] + gap * times), 'f4'); now = v.mean(0); g = 1.
    for n in range(1, times + 1): now = cut(cut(now, bright, False), 260, True); k = 0 if n % 2 else 1; out[k, gap * n:gap * n + len(now)] += now * g; out[1 - k, gap * n:gap * n + len(now)] += now * g * .35; g *= feed
    return out
def last(v):
    st = R // 100; b = v.shape[1] // st; e = np.sqrt((v[0, :b * st].reshape(b, st) ** 2).mean(1)); end = np.where(e > e.max() * .08)[0][-1]; i = np.arange(max(0, end - 95), max(0, end - 28) + 1); a = i[np.argmin(e[i] * (1 + .15 * np.abs(i - (end - 45)) / 50))] * st
    return v * np.clip((np.arange(v.shape[1]) - a) / (R / 60), 0, 1)
def phone(v, wet):
    thin = np.stack([np.tanh(cut(cut(cut(cut(x, 480, True), 480, True), 2900, False), 2900, False) * 6) * .22 for x in v]); st = R // 50; b = v.shape[1] // st; c = np.arange(b * 3 // 10, b * 6 // 10 + 1); q = [np.abs(v[0, k * st:(k + 2) * st]).sum() for k in c]
    o = np.clip((np.arange(v.shape[1]) - c[int(np.argmin(q))] * st) / (R / 40), 0, 1); o = 1 - (1 - o) * min(wet, 1); return v * o + thin * (1 - o)
def double(v):
    x = v.mean(0); i = np.arange(len(x) + R // 20); return np.stack([np.interp(i - (e + 2.2 * np.sin(2 * np.pi * r * i / R + t)) * R / 1000, np.arange(len(x)), x, 0, 0) for e, t, r in ((17., 0., .9), (26., 2.1, .7))])
def octave(v):
    import librosa; return np.stack([librosa.effects.pitch_shift(v[0].astype('f4'), sr=R, n_steps=-12)] * 2)
def stutter(v, beat):
    s = max(0, int(np.argmax(np.abs(v[0]) > .03))); st = at(beat / 4); p = v[:, s:s + int(st * .92)].copy(); n = p.shape[1]; p *= np.minimum(1, np.minimum(np.arange(n) / 88, np.arange(n)[::-1] / 529)); out = np.zeros((2, v.shape[1] + 3 * st), 'f4')
    for k in range(3): l, r = ((1, .65), (.65, 1))[k % 2]; out[0, k * st:k * st + n] += p[0] * (.7 + .1 * k) * l; out[1, k * st:k * st + n] += p[1] * (.7 + .1 * k) * r
    w = v[:, s:]; out[:, 3 * st:3 * st + w.shape[1]] += w; return out
def within(b):
    while b > 660: b /= 2
    while b < 330: b *= 2
    return b
def effect(v, name, beat, wet=1.):
    p = within(beat)
    def add(*parts):
        o = np.zeros((2, max(x.shape[1] for x, _ in parts)), 'f4')
        for x, g in parts: o[:, :x.shape[1]] += x * g
        return o
    if name == 'ROOM': return add((v, 1), (reverb(v, .7, 5200), .16 * wet))
    if name == 'HALL': return add((v, 1), (reverb(v, 2.4, 3800), .34 * wet))
    if name == 'SLAP': return add((v, 1), (delay(v, min(p / 4, 130), .22, 3600), .42 * wet), (reverb(v, .8, 4500), .1 * wet))
    if name == 'ECHO': return add((v, 1), (delay(v, p, .45, 2900), .36 * wet), (reverb(v, 1.4, 4000), .1 * wet))
    if name == 'DOTTED': return add((v, 1), (delay(v, p * .75, .5, 3100), .36 * wet), (reverb(v, 1.2, 4000), .08 * wet))
    if name == 'THROW': return add((v, 1), (delay(last(v), p, .66, 2700), .62 * wet), (reverb(v, 1., 4300), .12 * wet))
    if name == 'PHONE': return add((phone(v, wet), 1), (reverb(v, .9, 4400), .12 * wet))
    if name == 'DOUBLE': return add((v, .86), (double(v), .55 * wet), (reverb(v, 1., 4600), .14 * wet))
    if name == 'STUTTER': s = stutter(v, p); return add((s, 1), (reverb(s, .9, 4400), .14 * wet))
    return add((v, .9), (octave(v), .5 * wet), (reverb(v, 1.5, 3000), .2 * wet))

def bands(x):
    import librosa; s = np.abs(librosa.stft(x, n_fft=1024, hop_length=512)) ** 2; f = np.fft.rfftfreq(1024, 1 / R); c = 150 * 2 ** (np.arange(15) / 3); return np.sqrt(np.stack([s[(f >= q / 2 ** (1 / 6)) & (f < q * 2 ** (1 / 6))].sum(0) for q in c]) + 1e-10)
def understood(dry, mix):
    """The words are there when the loudness of every band still moves as it did in the dry voice: STOI, but simpler."""
    n = min(dry.shape[1], mix.shape[1]); a, b = bands(dry.mean(0)[:n]), bands(mix.mean(0)[:n]); on = a.sum(0) > a.sum(0).max() * .05; a, b = a[:, on], b[:, on]; w = 32; r = []
    for i in range(0, max(1, a.shape[1] - w), w // 2): p, q = a[:, i:i + w] - a[:, i:i + w].mean(1, keepdims=True), b[:, i:i + w] - b[:, i:i + w].mean(1, keepdims=True); r.append((p * q).sum(1) / np.sqrt((p ** 2).sum(1) * (q ** 2).sum(1) + 1e-12))
    return float(np.mean(r))

def hear(music, ears, assets, teacher, out, most='300'):
    import torch, librosa, onnxruntime as ort; from scipy.signal import resample_poly
    sys.path.insert(0, teacher); from say import Speech, Voice; from words import bright, AIR; from audiobox_aesthetics.model.aes import AesMultiOutput
    torch.set_num_threads(int(os.environ.get('CORES', '4'))); os.makedirs(out, exist_ok=True); model = AesMultiOutput.from_pretrained('facebook/audiobox-aesthetics').eval()
    net = ort.InferenceSession(ears); sp, vo = Speech(assets), Voice(assets); lines = []
    for host, who in enumerate(('ALIYA', 'TIMUR')):
        for kind in KINDS:
            for t in SAY[kind]:
                x = bright(vo.say(sp.write(t), host), AIR[who], 24000); e = np.sqrt(np.convolve(x ** 2, np.ones(2400) / 2400, 'same') + 1e-9); x = x * (.1 / np.maximum(e, .03)) ** .5; q = np.where(np.abs(x) > .01)[0]; x = resample_poly(x[q[0]:q[-1] + 600], 147, 80); lines.append((kind, np.stack([x, x]).astype('f4') * .16 / loud(np.stack([x, x]))))
    files = sorted(glob.glob(music + '/*.mp3')); g = np.random.default_rng(3); g.shuffle(files); done = sum(1 for _ in open(f'{out}/heard.jsonl')) if os.path.exists(f'{out}/heard.jsonl') else 0; f = open(f'{out}/heard.jsonl', 'a'); t0 = time.time()
    for number, path in enumerate(files[done:int(most)]):
        try: y, _ = librosa.load(path, sr=R, mono=False)
        except Exception: f.write('null\n'); continue
        y = y if y.ndim == 2 else np.stack([y, y]); m = librosa.resample(y.mean(0), orig_sr=R, target_sr=22050)[:1499 * 441]
        if len(m) < 22050 * 20: f.write('null\n'); continue
        mel = librosa.filters.mel(sr=22050, n_fft=1024, n_mels=128, fmin=30, fmax=11000, htk=False, norm=None) @ (np.abs(librosa.stft(m, n_fft=1024, hop_length=441)) / 32); x = np.zeros((1, 1500, 128), 'f4'); mel = np.log1p(1000 * mel).T; x[0, :len(mel[:1500])] = mel[:1500]
        said = dict(zip([o.name for o in net.get_outputs()], net.run(None, {net.get_inputs()[0].name: x}))); b = said['beat'].ravel(); peaks = [i for i in range(2, len(b) - 2) if b[i] > 0 and b[i] == b[i - 2:i + 3].max()]; beat = 20 * float(np.median(np.diff(peaks))) if len(peaks) > 8 else 520.
        c = librosa.feature.chroma_cqt(y=m, sr=22050).mean(1); T = np.array([[6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88], [6.33, 2.68, 3.52, 5.38, 2.6, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17]]); minor = max(np.corrcoef(np.roll(T[1], k), c)[0, 1] for k in range(12)) > max(np.corrcoef(np.roll(T[0], k), c)[0, 1] for k in range(12))
        kind = KINDS[number % 3]; k, v = lines[g.choice([i for i, l in enumerate(lines) if l[0] == kind])]; n = v.shape[1] + R * 2; a = int(g.integers(0, max(1, y.shape[1] - n - 1))); bed = y[:, a:a + n]; bed = bed * .15 / max(loud(bed), 1e-3); fade = np.ones(n); d = np.ones(n) * .34; d[:R // 2] = np.linspace(1, .34, R // 2); d[-R:] = np.linspace(.34, 1, R); clips = []; words = []
        for name in EFFECTS:
            w = effect(v, name, beat); mix = bed * d; L = min(n - R // 3, w.shape[1]); mix = mix.copy(); mix[:, R // 3:R // 3 + L] += w[:, :L]; late = 3 * at(within(beat) / 4) - max(0, int(np.argmax(np.abs(v[0]) > .03))) if name == 'STUTTER' else 0
            words.append(understood(v, mix[:, R // 3 + max(0, late):])); clips.append(resample_poly(np.tanh(mix.mean(0) * 1.2), 160, 441).astype('f4'))
        z = torch.tensor(np.stack(clips))[:, None]
        with torch.no_grad(), torch.autocast('cpu', torch.bfloat16): p = model({'wav': z, 'mask': torch.ones_like(z, dtype=torch.bool)})
        p = {q: (p[q].float().ravel() * model.target_transform[q]['std'] + model.target_transform[q]['mean']).tolist() for q in p}
        f.write(json.dumps({'song': os.path.basename(path), 'kind': kind, 'bpm': 60000 / beat, 'minor': bool(minor), 'mood': [round(float(q), 4) for q in said['mood'].ravel()], 'style': [round(float(q), 5) for q in said['style'].ravel()], 'seconds': v.shape[1] / R, 'words': words, **p}) + '\n'); f.flush()
        if number % 10 == 9: print(number + 1, 'songs, seconds each %.1f' % ((time.time() - t0) / (number + 1)), flush=True)

def teach(out, target):
    import torch; rows = [r for r in map(json.loads, open(f'{out}/heard.jsonl')) if r]; g = np.random.default_rng(1); g.shuffle(rows)
    S = np.stack([r['style'] for r in rows]); S = S / np.linalg.norm(S, axis=1, keepdims=True) * 4
    # the directions in which songs differ the most; the phone gets them as a part of the first layer
    middle = S.mean(0); D = np.linalg.svd(S - middle, full_matrices=False)[2][:STYLES]; S = (S - middle) @ D.T
    X = np.array([[(r['bpm'] - 115) / 30, r['minor'], *r['mood'][:3], r['kind'] == 'CALL', r['kind'] == 'GREETING', r['seconds'] / 6] for r in rows], 'f4'); X = np.concatenate([X, S], 1).astype('f4')
    taste = np.array([np.array(r['CE']) + .5 * np.array(r['PQ']) for r in rows]); taste = (taste - taste.mean(1, keepdims=True)) / taste.std(1).mean(); words = np.array([r['words'] for r in rows]); words = (words - words.max(1, keepdims=True)) * 12
    wish = np.array([[-6 * (WET[e] - WANTS[r['kind']]) ** 2 for e in EFFECTS] for r in rows]); Y = (taste * .6 + np.minimum(0, words + .6) * np.array([{'CALL': .5, 'LINE': 1.5, 'GREETING': 1.}[r['kind']] for r in rows])[:, None] + wish).astype('f4'); Y -= Y.mean(1, keepdims=True)
    # What is usual for such words is a table; the network only learns how a song changes it. With so few songs it would learn the table badly.
    K = np.array([KINDS.index(r['kind']) for r in rows]); parts = np.arange(len(rows)) % 5; every = 50; shares = np.array([0, .25, .5, .75, 1.])
    def usual(on): return np.stack([Y[on & (K == k)].mean(0) for k in range(3)])
    def lesson(on, seed, steps, after=None):
        torch.manual_seed(seed); table = usual(on); x, y = torch.tensor(X[on]), torch.tensor(Y[on] - table[K[on]])
        m = torch.nn.Sequential(torch.nn.Linear(X.shape[1], 24), torch.nn.ReLU(), torch.nn.Linear(24, 16), torch.nn.ReLU(), torch.nn.Linear(16, len(EFFECTS))); o = torch.optim.AdamW(m.parameters(), 1.5e-3, weight_decay=.3)
        for step in range(steps):
            i = torch.randint(0, len(x), (48,)); q = x[i] + torch.randn(48, X.shape[1]) * torch.tensor([.15, 0, .08, .08, .08, 0, 0, .08] + [.25] * STYLES); loss = ((m(q) - y[i]) ** 2).mean(); o.zero_grad(); loss.backward(); o.step()
            if after and step % every == every - 1: after(m, table)
        return m, table
    said = np.zeros((16, len(rows), len(EFFECTS))); base = np.zeros_like(Y)
    for part in range(5):
        off = parts == part; k = [0]; base[off] = usual(~off)[K[off]]
        def after(m, table):
            with torch.no_grad(): said[k[0], off] = m(torch.tensor(X[off])).numpy()
            k[0] += 1
        lesson(~off, part, 16 * every, after)
    wrong = np.array([[((base + a * p - Y) ** 2).mean() for a in shares] for p in said]); at, share = np.unravel_index(wrong.argmin(), wrong.shape); best = base + shares[share] * said[at]; k = np.arange(len(rows))
    print(len(rows), 'songs, every fifth of them kept aside once: error %.3f with the network (%d steps, %.2f of it), %.3f with what is usual, %.3f of knowing nothing' % (wrong.min(), (at + 1) * every, shares[share], ((base - Y) ** 2).mean(), (Y ** 2).mean()))
    print('how much worse than the best effect: chosen %.2f, the usual one %.2f, any %.2f' % tuple((Y.max(1) - q).mean() for q in (Y[k, best.argmax(1)], Y[k, base.argmax(1)], Y.mean(1))))
    for q in range(3): print(KINDS[q], {e: round(float(v), 2) for e, v in zip(EFFECTS, Y[K == q].mean(0))})
    m, table = lesson(np.ones(len(rows), bool), 9, (at + 1) * every); (w1, b1), (w2, b2), (w3, b3) = [(m[i].weight.detach().numpy().astype('f8'), m[i].bias.detach().numpy().astype('f8')) for i in (0, 2, 4)]
    # The directions go into the first layer, and the table goes through both layers beside the network: which kind of words it is is never below nothing.
    b1 = b1 - w1[:, 8:] @ D @ middle; w1 = np.concatenate([w1[:, :8], w1[:, 8:] @ D], 1); q = np.zeros((2, w1.shape[1])); q[0, 5] = q[1, 6] = 1; w1 = np.concatenate([w1, q]); b1 = np.append(b1, [0, 0])
    w2 = np.block([[w2, np.zeros((len(w2), 2))], [np.zeros((2, w2.shape[1])), np.eye(2)]]); b2 = np.append(b2, [0, 0]); a = shares[share]; w3 = np.concatenate([w3 * a, (table[0] - table[1])[:, None], (table[2] - table[1])[:, None]], 1); b3 = b3 * a + table[1]
    json.dump({'styles': len(middle), 'layers': [{'w': [[round(float(v), 4) for v in r] for r in w], 'b': [round(float(v), 4) for v in b]} for w, b in ((w1, b1), (w2, b2), (w3, b3))]}, open(target, 'w'), separators=(',', ':'))
if __name__ == '__main__': {'hear': hear, 'teach': teach}[sys.argv[1]](*sys.argv[2:])

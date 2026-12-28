"""Teaches mixingbyakezhan to hear: where someone sings, what sounds alike and what mood it is. Makes mixingbyakezhan.onnx.

python ears.py teach mert|voice|qwen MUSIC MODELS OUT [--part I/N] [--most M]      asks the large models
python ears.py train MUSIC OUT META.json [...] MODELS/beat/small0.onnx EARS.onnx   the lesson; LIKE=OLD.onnx keeps the meaning of the style
python ears.py compare MUSIC OUT META.json [...] EARS.onnx [...]                   how pupils do on the songs none has heard

MUSIC holds NAME.mp3, META.json lists {"name", "artist", "genres"} of the songs (Free Music Archive). MODELS holds what download.sh ears brings:
  mert   MERT-v2-FullSong (m-a-p, CC BY-NC 4.0): what the music sounds like
  voice  HT-Demucs (Meta, MIT; ONNX by StemSplitio) takes the voice out of the music, Silero VAD (MIT) says whether it is one
  qwen   Qwen2-Audio-7B-Instruct (Alibaba, Apache 2.0) says how energetic, happy and danceable it is. It runs in llama-server at 127.0.0.1:8099;
         the file of second-state has no ears, they come from mradermacher (mmproj)
  small0 Beat This! small (CPJKU, MIT; ONNX by jenila-ai) goes into the result as it is
"""
import argparse, base64, glob, json, os, re, subprocess, sys, time, urllib.request, zlib
import numpy as np

HOP, WIDE = 441, 22050


def load(path, rate, channels=1, *cut):
    x = subprocess.run(["ffmpeg", "-v", "quiet", *cut, "-i", path, "-ac", str(channels), "-ar", str(rate), "-f", "f32le", "-"], stdout=subprocess.PIPE).stdout
    return np.frombuffer(x, "<f4").reshape(-1, channels).T.copy()


def mert(models):
    import torch
    from transformers import AutoFeatureExtractor, AutoModel
    torch.set_num_threads(int(os.environ.get("T", "3"))); p = AutoFeatureExtractor.from_pretrained(models + "/mert2", trust_remote_code=True); m = AutoModel.from_pretrained(models + "/mert2", trust_remote_code=True).eval()

    def ask(path):
        with torch.inference_mode(), torch.autocast("cpu", torch.bfloat16): h = m(**p(load(path, 24000)[0][:720000], sampling_rate=24000, return_tensors="pt"), output_hidden_states=True).hidden_states
        return {f"l{i}": h[i - 1][0].float().mean(0).numpy() for i in (12, 23, 24)}
    return ask


def voice(models):
    import onnxruntime as ort
    from scipy.signal import resample_poly
    def open_(f, n): o = ort.SessionOptions(); o.intra_op_num_threads = n; o.enable_cpu_mem_arena = False; return ort.InferenceSession(models + f, o)
    split, vad, size = open_("/demucs/htdemucs.onnx", int(os.environ.get("T", "3"))), open_("/vad/silero_vad.onnx", 1), 343980

    def ask(path):
        x = load(path, 44100, 2); at = max(0, (x.shape[1] - size) // 2); x = x[:, at:at + size]; x = np.pad(x, ((0, 0), (0, size - x.shape[1]))); mean, spread = x.mean(), x.std() + 1e-8
        stems = split.run(None, {"mix": ((x - mean) / spread)[None].astype("f4")})[0][0] * spread; loud = lambda y: np.sqrt((y.mean(0)[:size // 882 * 882].reshape(-1, 882) ** 2).mean(1)).astype("f4")
        v = resample_poly(stems[3].mean(0), 160, 441).astype("f4"); v = v / abs(v).max() * .5 if abs(v).max() > .01 else v; state = np.zeros((2, 1, 128), "f4"); before = np.zeros(64, "f4"); out = []
        for j in range(0, len(v) - 511, 512):
            z = np.concatenate([before, v[j:j + 512]]); q, state = vad.run(None, {"input": z[None], "state": state, "sr": np.array(16000)}); before = z[-64:]; out.append(q[0, 0])
        return dict(at=at / 44100, stems=np.stack([loud(y) for y in stems]), mix=loud(x), vad=np.array(out, "f4"))
    return ask


ASKED = {"energy": ("Is this music energetic? Answer yes or no.", "yes", "no"), "happy": ("Is this music happy or sad? Answer with one word.", "happy", "sad"),
         "danceable": ("Can people dance to this music at a party? Answer yes or no.", "yes", "no")}


def qwen(models):
    """Asked for marks from 1 to 10 it says 7, 7, 7. How sure it is of one word says much more."""
    web = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def ask(path):
        wav = subprocess.run(["ffmpeg", "-v", "quiet", "-ss", "9", "-t", "12", "-i", path, "-ac", "1", "-ar", "16000", "-f", "wav", "-"], stdout=subprocess.PIPE).stdout; mood = []
        for question, yes, no in ASKED.values():
            body = dict(messages=[dict(role="user", content=[dict(type="input_audio", input_audio=dict(data=base64.b64encode(wav).decode(), format="wav")), dict(type="text", text=question)])], max_tokens=1, temperature=0, logprobs=True, top_logprobs=20, cache_prompt=True)
            said = json.load(web.open(urllib.request.Request("http://127.0.0.1:8099/v1/chat/completions", json.dumps(body).encode(), {"Content-Type": "application/json"}), timeout=300))["choices"][0]["logprobs"]["content"][0]["top_logprobs"]
            sure = {t["token"].strip().lower(): t["logprob"] for t in reversed(said)}; mood.append(sure.get(yes, -12) - sure.get(no, -12))
        return dict(mood=1 / (1 + np.exp(-np.array(mood, "f4") / 3)))
    return ask


def spectrogram(x):
    import librosa
    mel = librosa.filters.mel(sr=WIDE, n_fft=1024, n_mels=128, fmin=30, fmax=11000, htk=False, norm=None)
    return np.log1p(1000 * mel @ (np.abs(librosa.stft(x, n_fft=1024, hop_length=HOP, window="hann")) / 32)).T.astype("f4")


# Where the pupil listens inside Beat This!: two layers which still know the pitch, and one which has already looked at the song as a whole.
DEEP = ("/model/frontend/blocks/blocks.1/partial/Add_3_output_0", "/model/frontend/blocks/blocks.2/partial/Add_3_output_0", "/model/transformer_blocks/Add_3_output_0")
WIDTH = 1024 + 1024 + 128


def inside(small):
    """What these layers say of a spectrogram, for every 160 ms."""
    import onnx, onnxruntime as ort
    m = onnx.load(small); m.graph.output.extend(onnx.helper.make_tensor_value_info(v, 1, None) for v in DEEP); o = ort.SessionOptions(); o.intra_op_num_threads = 1; s = ort.InferenceSession(m.SerializeToString(), o)
    return lambda x: np.concatenate([v.transpose(1, 0, 2).reshape(1500, -1)[:1496].reshape(187, 8, -1).mean(1) for v in s.run(list(DEEP), {"input_spectrogram": x[None]})], 1).astype("f2")


def network(styles):
    import torch
    from torch import nn

    class Pupil(nn.Module):
        """Style and mood come from the mean and the spread of the song, singing from what is around the moment."""
        def __init__(self):
            super().__init__(); self.mean, self.spread = (nn.Parameter(torch.zeros(WIDTH), False) for _ in range(2)); self.about = nn.ParameterList([nn.Parameter(torch.zeros(2 * WIDTH), False) for _ in range(2)])
            self.whole = nn.Linear(2 * WIDTH, styles + 3); self.voice = nn.Sequential(nn.Dropout(.5), nn.Conv1d(WIDTH, 64, 1), nn.ReLU(), nn.Dropout(.5), nn.Conv1d(64, 48, 5, padding=2), nn.ReLU(), nn.Conv1d(48, 1, 5, padding=2))
        def song(self, x): return (torch.cat([x.mean(1), (x - x.mean(1, keepdim=True)).square().mean(1).add(1e-8).sqrt()], 1) - self.about[0]) / self.about[1]
        def forward(self, x): w = self.whole(self.song(x).clamp(-5, 5)); return self.voice(((x - self.mean) / self.spread).clamp(-5, 5).transpose(1, 2))[:, 0], w[:, :-3], w[:, -3:]
    return Pupil()


def roc(p, y):
    from scipy.stats import rankdata
    y = y > .5; r = rankdata(p); return (r[y].sum() - y.sum() * (y.sum() + 1) / 2) / (y.sum() * (~y).sum())


def singing(z):
    """What Demucs and Silero say, for every 160 ms: where it starts, whether someone sings, and how far that counts."""
    # Someone sings where the separated voice is loud enough beside the rest, and Silero does not take what is left there for noise.
    loud, mix = z["stems"][3], z["mix"]; k = np.arange(len(loud) // 8); lv, lm = (np.sqrt((v[:len(k) * 8].reshape(-1, 8) ** 2).mean(1)) for v in (loud, mix)); there = np.array([z["vad"][int(j * 5):int(j * 5) + 5].max() if int(j * 5) < len(z["vad"]) else 0 for j in k]); share = lv / (lm + 1e-4)
    y = ((share > .25) | (share > .12) & (there > .5)) & (lv > .004); unsure = (share > .1) & (share <= .25) & (there <= .5) & (lv > .004)
    return int(round(float(z["at"]) * 6.25)), y.astype("f4"), 1 - unsure.astype("f4")


def alike(m): return np.concatenate([m[k] / np.linalg.norm(m[k]) for k in ("l12", "l24")])


def turn(before, g, P, H, dims):
    """The numbers of the style mean nothing one by one, and every lesson would lay them differently. They are turned as near as possible to those of the pupil before:
    how alike two songs are stays the same, and the network of the radio which chooses effects by them (tools/radio/effects.py) still understands them."""
    import onnx, torch
    w = {i.name[8:]: onnx.numpy_helper.to_array(i) for i in onnx.load(before).graph.initializer if i.name.startswith("pupil_m.")}
    o = (((g - w["about.0"]) / w["about.1"]).clip(-5, 5) @ w["whole.weight"].T + w["whole.bias"])[:, :dims]; o /= np.linalg.norm(o, axis=1, keepdims=True); a, _, b = np.linalg.svd(P[H].T @ o[H]); w = a @ b
    print("turned to the numbers of the pupil before: %.2f, not turned %.2f" % (((P[H] @ w) * o[H]).sum(1).mean(), (P[H] * o[H]).sum(1).mean())); return torch.tensor(w.astype("f4"))


def unheard(songs, answers):
    """A fifth of the artists is never seen in a lesson. Who that is stays in held.json: a later lesson with more songs leaves the same ones out, and a fifth of those who are new."""
    f = answers + "/held.json"; held, known = json.load(open(f)) if os.path.exists(f) else ([], []); new = sorted({r["artist"] for r in songs} - set(known)); np.random.default_rng(len(known)).shuffle(new)
    if new: held, known = held + new[::5], known + new; json.dump([held, known], open(f, "w"))
    return set(held)


def train(music, answers, metas, small, out, epochs=int(os.environ.get("EPOCHS", "12"))):
    import torch
    from torch.nn import functional as F
    torch.set_num_threads(int(os.environ.get("T", "4"))); torch.manual_seed(0); rng = np.random.default_rng(0)
    songs = [r for f in metas for r in json.load(open(f))]; songs = [r for r in songs if any(os.path.exists(f"{answers}/{k}/{r['name']}.npz") for k in ("mert", "voice"))]
    kept = os.environ.get("INSIDE", answers + "/inside"); os.makedirs(kept, exist_ok=True); from concurrent.futures import ThreadPoolExecutor; hear = inside(small)
    def layers(r, dull=False):
        f = f"{kept}/{r['name']}{'.dull' * dull}.npy"
        if not os.path.exists(f):
            x = spectrogram(load(f"{music}/{r['name']}.mp3", WIDE)[0])[:1500]
            # Streams and phones differ: a copy without its highest notes, quieter or louder.
            if dull: g = np.random.default_rng(zlib.crc32(r["name"].encode())); x = np.log1p(np.expm1(x) * g.uniform(.3, 1.6)); x[:, int(g.integers(108, 126)):] = 0
            np.save(f, hear(np.pad(x, ((0, 1500 - len(x)), (0, 0)))))
        return np.load(f)
    with ThreadPoolExecutor(4) as e:
        X = torch.tensor(np.stack(list(e.map(layers, songs)))); heard = [i for i, r in enumerate(songs) if os.path.exists(f"{answers}/voice/{r['name']}.npz")]
        D = dict(zip(heard, map(torch.tensor, e.map(lambda i: layers(songs[i], True), heard))))
    n = len(songs); get = lambda k, r: (lambda f: np.load(f) if os.path.exists(f) else None)(f"{answers}/{k}/{r['name']}.npz")
    artists = {r["artist"] for r in songs}; held = unheard(songs, answers); test = np.array([r["artist"] in held for r in songs])

    M = [get("mert", r) for r in songs]; has = np.array([m is not None for m in M]); E = np.zeros((n, 2048), "f4")
    for i in np.flatnonzero(has): E[i] = alike(M[i])
    use = has & ~test; mean = E[use].mean(0); _, s, axes = np.linalg.svd(E[use] - mean, full_matrices=False); dims = 48
    # Alike for MERT: along its main directions, none of which may drown the others.
    P = (E - mean) @ axes[:dims].T / np.sqrt(s[:dims] / np.sqrt(use.sum())); P /= np.linalg.norm(P, axis=1, keepdims=True) + 1e-9; P = torch.tensor(P * has[:, None])

    Q = [get("qwen", r) for r in songs]; asked = np.array([q is not None for q in Q]); mood = np.zeros((n, 3), "f4")
    if asked.sum() > 50:
        # Qwen2-Audio is slow, so it heard only some of the songs. MERT carries what it said over to the others: a ridge regression on its numbers.
        y = np.array([q["mood"] if q is not None else [0] * 3 for q in Q], "f4"); both = asked & has; Z = (E - mean) @ axes[:64].T; Z /= Z[use].std(0)
        def ridge(i): z = np.c_[Z[i], np.ones(i.sum())]; return np.linalg.solve(z.T @ z + 30 * np.eye(65) * (np.arange(65) < 64)[:, None], z.T @ y[i])
        told = np.zeros_like(y); part = rng.permutation(n) % 5
        for k in range(5): w = ridge(both & (part != k)); j = both & (part == k); told[j] = np.c_[Z[j], np.ones(j.sum())] @ w
        print("Qwen2-Audio told by MERT, correlation:", {a: round(float(np.corrcoef(told[both, i], y[both, i])[0, 1]), 2) for i, a in enumerate(ASKED)}, "of", int(both.sum()), flush=True)
        mood = (np.c_[Z, np.ones(n)] @ ridge(both & ~test)).astype("f4")
    mood = torch.tensor(mood)

    V = torch.zeros(n, 187); W = torch.zeros(n, 187); sung = 0
    for i, r in enumerate(songs):
        z = get("voice", r)
        if z is None: continue
        a, y, sure = singing(z); m = min(len(y), 187 - a); V[i, a:a + m] = torch.tensor(y[:m]); W[i, a:a + m] = torch.tensor(sure[:m]); sung += 1
    print(n, "songs of", len(artists), "artists;", int(has.sum()), "by MERT,", sung, "by Demucs and Silero, sung", round(float(V.sum() / W.sum().clamp_min(1)), 2), flush=True)

    m = network(dims); T = np.flatnonzero(~test); H = np.flatnonzero(has & ~test); I = np.flatnonzero(test)
    with torch.no_grad():
        some = X[T[::4]].float().flatten(0, 1); m.mean.copy_(some.mean(0)); m.spread.copy_(some.std(0) + 1e-3); m.about[1].fill_(1.); g = torch.cat([m.song(X[i:i + 32].float()) for i in range(0, n, 32)])
        if os.environ.get("LIKE"): P = P @ turn(os.environ["LIKE"], g.numpy(), P.numpy(), H, dims).to(P.dtype)
        m.about[0].copy_(g[T].mean(0)); m.about[1].copy_(g[T].std(0) + 1e-3)
        g = ((g - m.about[0]) / m.about[1]).clamp(-5, 5).double(); Y = torch.cat([P, mood], 1).double(); mid = Y[H].mean(0); K = g[H] @ g[H].T; size = K.trace() / len(H); group = np.array([zlib.crc32(songs[i]["artist"].encode()) % 5 for i in H])
        # A ridge regression: there are more numbers than songs. How strict it is, artists decide who are left out in turn, once for the style and once for the mood.
        lost = {}
        for strict in (.03, .1, .3, 1., 3.):
            said = torch.zeros_like(Y[H])
            for k in range(5): i = torch.tensor(group != k); said[~i] = K[~i][:, i] @ torch.linalg.solve(K[i][:, i] + strict * size * torch.eye(int(i.sum())), Y[H][i] - mid)
            miss = (said - (Y[H] - mid)).square(); lost[strict] = [miss[:, :dims].sum().item(), miss[:, dims:].sum().item()]
        strict = [min(lost, key=lambda k: lost[k][j]) for j in (0, 1)]; print("strictness for style and mood:", *strict)
        w = torch.cat([g[H].T @ torch.linalg.solve(K + a * size * torch.eye(len(H)), (Y[H] - mid)[:, c]) for a, c in zip(strict, (slice(0, dims), slice(dims, None)))], 1); m.whole.weight.copy_(w.T.float()); m.whole.bias.copy_(mid.float())
    print("numbers in the pupil:", sum(p.numel() for p in m.parameters())); o = torch.optim.AdamW(m.voice.parameters(), 1e-3, weight_decay=.5); sing = np.array([i for i in T if W[i].sum() > 0]); steps = epochs * (len(sing) // 16 + 1); plan = torch.optim.lr_scheduler.OneCycleLR(o, 2e-3, steps)
    for epoch in range(epochs):
        m.train()
        for i in torch.tensor(rng.permutation(sing)).split(16):
            x = torch.stack([D[j] if rng.random() < .5 else X[j] for j in i.tolist()]).float(); x = x + m.spread * .15 * torch.randn(len(i), 1, WIDTH); v = m(x)[0]; l = (F.binary_cross_entropy_with_logits(v, V[i] * .96 + .02, reduction="none") * W[i]).sum() / W[i].sum(); o.zero_grad(); l.backward(); o.step(); plan.step()
    from scipy.stats import spearmanr
    m.eval()
    with torch.no_grad(): v, s, q = m(X[I].float())
    w = W[I] > 0; known = [k for k, i in enumerate(I) if int(i) in D]
    with torch.no_grad(): dull = m(torch.stack([D[int(I[k])] for k in known]).float())[0]
    h = has[I]; s = F.normalize(s, dim=1).numpy(); a = np.array([songs[i]["artist"] for i in I]); u = np.triu_indices(len(a), 1); c = (s @ s.T)[u]; t = (P[I] @ P[I].T).numpy()[u]; both = (h[:, None] & h[None])[u]; same = (a[:, None] == a[None])[u]
    print("songs of artists it never heard:", len(I)); print("  voice: area under the curve %.3f, right %.3f" % (roc(v[w].numpy(), V[I][w].numpy()), ((v[w] > 0) == (V[I][w] > .5)).float().mean()))
    y = V[I][known]; z = W[I][known] > 0; print("  voice in the dull copies: %.3f, right %.3f; said %.2f of the time, true %.2f" % (roc(dull[z].numpy(), y[z].numpy()), ((dull[z] > 0) == (y[z] > .5)).float().mean(), torch.sigmoid(dull[z]).mean(), y[z].mean()))
    print("  style: rank correlation with MERT %.3f; a song of the same artist sounds nearer %.3f, for MERT itself %.3f" % (spearmanr(c[both], t[both])[0], roc(c, same), roc(t[both], same[both])))
    if asked.any(): real = np.array([asked[i] and has[i] for i in I]); y = np.array([Q[i]["mood"] for i in I[real]]); print("  mood: correlation with Qwen2-Audio itself", {k: round(float(np.corrcoef(q[torch.tensor(real)][:, j], y[:, j])[0, 1]), 2) for j, k in enumerate(ASKED)}, "of", int(real.sum()))
    export(m, small, out)
    check(out)


def compare(music, answers, metas, models):
    """How pupils do on the same songs of artists none has heard."""
    import onnxruntime as ort
    from concurrent.futures import ThreadPoolExecutor
    from scipy.stats import spearmanr
    songs = [r for f in metas for r in json.load(open(f))]; held = unheard(songs, answers); get = lambda k, r: (lambda f: np.load(f) if os.path.exists(f) else None)(f"{answers}/{k}/{r['name']}.npz"); songs = [r for r in songs if r["artist"] in held and get("mert", r) is not None]
    E = np.stack([alike(get("mert", r)) for r in songs]); E -= E.mean(0); E /= np.linalg.norm(E, axis=1, keepdims=True); u = np.triu_indices(len(songs), 1); a = np.array([r["artist"] for r in songs]); same = (a[:, None] == a[None])[u]; near = (E @ E.T)[u]
    truth = [(lambda z: None if z is None else singing(z))(get("voice", r)) for r in songs]; asked = [get("qwen", r) for r in songs]
    with ThreadPoolExecutor(4) as e: heard = list(e.map(lambda r: (lambda x: np.pad(x, ((0, 1500 - len(x)), (0, 0))))(spectrogram(load(f"{music}/{r['name']}.mp3", WIDE)[0])[:1500]), songs))
    print(len(songs), "songs of", len(set(a)), "artists; for MERT itself a song of the same artist sounds nearer %.3f" % roc(near, same))
    for f in models:
        o = ort.SessionOptions(); o.intra_op_num_threads = 1; m = ort.InferenceSession(f, o); names = ["voice", "style", "mood"]
        with ThreadPoolExecutor(4) as e: v, s, q = (np.concatenate(x) for x in zip(*e.map(lambda x: m.run(names, {"input_spectrogram": x[None]}), heard)))
        p, y = (np.concatenate(x) for x in zip(*[(v[i, t[0]:t[0] + len(t[1])][t[2][:187 - t[0]] > 0], t[1][:187 - t[0]][t[2][:187 - t[0]] > 0]) for i, t in enumerate(truth) if t]))
        c = (s @ s.T)[u]; k = [i for i, z in enumerate(asked) if z is not None]; real = np.array([asked[i]["mood"] for i in k])
        print(os.path.basename(f), "| voice: area %.3f, right %.3f in %d songs | style: with MERT %.3f, same artist nearer %.3f | mood with Qwen2-Audio" % (roc(p, y), ((p > .5) == (y > .5)).mean(), sum(t is not None for t in truth), spearmanr(c, near)[0], roc(c, same)), {n: round(float(np.corrcoef(q[k][:, j], real[:, j])[0, 1]), 2) for j, n in enumerate(ASKED)}, "of", len(k), flush=True)


def check(out):
    """What the app has to come to for three tones: check_ears.json."""
    import onnxruntime as ort
    t = np.arange(WIDE * 30); x = spectrogram((np.sin(t * .05 * (1 + t // 11025 % 4)) * (t % 11025 < 3000) * .5).astype("f4"))[:1500]; s = ort.InferenceSession(out); said = dict(zip([v.name for v in s.get_outputs()], s.run(None, {"input_spectrogram": x[None]})))
    json.dump(dict(mel=x[100:104].round(3).tolist(), beat=said["beat"][0][:200].round(3).tolist(), voice=said["voice"][0][:40].round(3).tolist(), style=said["style"][0].round(4).tolist(), mood=said["mood"][0].round(4).tolist()), open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_ears.json"), "w"), separators=(",", ":"))


def export(m, small, out):
    """One file: the pupil sits on the layers of Beat This!, so that the song is heard once."""
    import onnx, torch
    beat = onnx.load(small); version = next(o.version for o in beat.opset_import if o.domain in ("", "ai.onnx"))

    class Said(torch.nn.Module):
        def __init__(self): super().__init__(); self.m = m.eval()
        def forward(self, *deep):
            x = torch.cat([v.permute(1, 0, 2).reshape(1500, -1)[:1496].reshape(187, 8, -1).mean(1) for v in deep], 1)[None]; v, s, q = self.m(x); return torch.sigmoid(v), torch.nn.functional.normalize(s, dim=1), q
    names = ["first", "second", "third"]; shapes = [(16, 1500, 64), (8, 1500, 128), (1, 1500, 128)]
    torch.onnx.export(Said(), tuple(torch.randn(v) for v in shapes), out + ".part", input_names=names, output_names=["voice", "style", "mood"], opset_version=version, dynamo=False)
    part = onnx.load(out + ".part"); os.remove(out + ".part"); part = onnx.compose.add_prefix(part, "pupil_", rename_inputs=False, rename_outputs=False)
    for node in part.graph.node:
        for k, name in enumerate(node.input):
            if name in names: node.input[k] = DEEP[names.index(name)]
    beat.graph.node.extend(part.graph.node); beat.graph.initializer.extend(part.graph.initializer); beat.graph.output.extend(part.graph.output); onnx.checker.check_model(beat); onnx.save(beat, out); print("written", out, os.path.getsize(out))


if __name__ == "__main__":
    if sys.argv[1] == "check": check(sys.argv[2]); sys.exit()
    if sys.argv[1] == "train": train(sys.argv[2], sys.argv[3], sys.argv[4:-2], sys.argv[-2], sys.argv[-1]); sys.exit()
    if sys.argv[1] == "compare": compare(sys.argv[2], sys.argv[3], [v for v in sys.argv[4:] if v.endswith(".json")], [v for v in sys.argv[4:] if v.endswith(".onnx")]); sys.exit()
    p = argparse.ArgumentParser(); p.add_argument("teach"); p.add_argument("teacher", choices=["mert", "voice", "qwen"]); p.add_argument("music"); p.add_argument("models"); p.add_argument("out"); p.add_argument("--part", default="0/1"); p.add_argument("--most", type=int, default=10 ** 9); a = p.parse_args()
    i, n = map(int, a.part.split("/")); files = sorted(glob.glob(a.music + "/*.mp3")); files = [files[j] for j in np.random.default_rng(0).permutation(len(files))][i::n][:a.most]; os.makedirs(f"{a.out}/{a.teacher}", exist_ok=True); ask = globals()[a.teacher](a.models)
    for f in files:
        to = f"{a.out}/{a.teacher}/{os.path.basename(f)[:-4]}.npz"
        if os.path.exists(to): continue
        try: np.savez(to, **ask(f))
        except Exception as e: print(f, repr(e)[:200], flush=True)

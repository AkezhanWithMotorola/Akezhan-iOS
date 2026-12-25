"""Teaches a small network to hear which letters are sung, so that the app can put the lyrics where they are sung without loading 400 MB. Makes lyrics/letters.onnx.

python letters.py songs MUSIC EARS.onnx ALIGNER.onnx OUT [MOST]     songs (MUSIC/NAME.mp3, Free Music Archive): the ones with a voice, and what the large aligner hears in them
python letters.py speech SPEECH.parquet ALIGNER.onnx OUT [MOST]      Russian LibriSpeech (public domain): the same
python letters.py train OUT [MINUTES]                                the lesson; what is learned is in OUT/letters.pt, and it goes on from there
python letters.py export OUT letters.onnx
"""
import glob, io, json, os, subprocess, sys, time, zlib
import numpy as np

WIDE, HOP, MELS, LETTERS = 22050, 441, 128, 31
T = int(os.environ.get("T", "3"))


def session(path, threads=T):
    import onnxruntime as ort
    o = ort.SessionOptions(); o.intra_op_num_threads = threads; return ort.InferenceSession(path, o)


def load(path, rate):
    return np.frombuffer(subprocess.run(["ffmpeg", "-v", "quiet", "-i", path, "-ac", "1", "-ar", str(rate), "-f", "f32le", "-"], stdout=subprocess.PIPE).stdout, "<f4").copy()


_mel = None


def melof(x):
    """The spectrogram the ears of AutoMix get, too: a row for every 20 ms."""
    global _mel
    import librosa
    if _mel is None: _mel = librosa.filters.mel(sr=WIDE, n_fft=1024, n_mels=MELS, fmin=30, fmax=11000, htk=False, norm=None)
    return np.log1p(1000 * _mel @ (np.abs(librosa.stft(x, n_fft=1024, hop_length=HOP, window="hann")) / 32)).T.astype("f4")


def said(aligner, x):
    """x at 16 kHz. Logarithms of how likely every letter is in every 20 ms."""
    piece, edge = 14 * 16000, 2 * 16000; out = []
    for a in range(0, len(x), piece):
        p = np.zeros(piece + 2 * edge, "f4"); lo = max(0, a - edge); q = x[lo:a + piece + edge]; p[lo - a + edge:lo - a + edge + len(q)] = q
        out.append(aligner.run(["logits"], {"audio": p[None]})[0][0][100:100 + min(700, -(-(len(x) - a) // 320))])
    z = np.concatenate(out); return z - np.logaddexp.reduce(z, axis=1, keepdims=True)


def keep(path, mel, z):
    n = min(len(mel), len(z)); np.savez(path, x=mel[:n].astype("f2"), z=np.maximum(z[:n], -16).astype("f2"))


def songs(music, ears, aligner, out, most=700):
    e = session(ears); files = sorted(glob.glob(music + "/*.mp3")); order = np.random.default_rng(1).permutation(len(files)); seen = {}
    if os.path.exists(out + "/voice.json"): seen = json.load(open(out + "/voice.json"))
    for k in order:
        name = os.path.basename(files[k])[:-4]
        if name in seen: continue
        x = melof(load(files[k], WIDE)); p = np.zeros((1500, MELS), "f4"); p[:min(1500, len(x))] = x[:1500]
        seen[name] = round(float(np.mean(e.run(["voice"], {"input_spectrogram": p[None]})[0] > .5)), 3)
        if seen[name] < .02 and len(x) > 1400 and len(glob.glob(out + "/music/*.npy")) < 250: np.save(f"{out}/music/{name}.npy", x[:1500].astype("f2"))
        if len(seen) % 100 == 0: json.dump(seen, open(out + "/voice.json", "w")); print(len(seen), "heard", flush=True)
    json.dump(seen, open(out + "/voice.json", "w")); a = session(aligner); t = time.time(); done = 0
    for name in sorted((n for n in seen if seen[n] >= .45), key=lambda n: files.index(f"{music}/{n}.mp3") * 7919 % 9973)[:int(most)]:
        f = f"{out}/song/{name}.npz"
        if os.path.exists(f): continue
        z = said(a, load(f"{music}/{name}.mp3", 16000))
        # Where it hears hardly any letters the words are lost in the music, or there are none.
        if np.mean(z[:, 0] < -.7) < .05: continue
        keep(f, melof(load(f"{music}/{name}.mp3", WIDE)), z); done += 1
        if done % 20 == 0: print(done, "songs, seconds each %.1f" % ((time.time() - t) / done), flush=True)


def speech(parquet, aligner, out, most=900):
    import pyarrow.parquet as pq, soundfile as sf
    from scipy.signal import resample_poly
    a = session(aligner); done = 0; t = time.time(); table = pq.ParquetFile(parquet); rng = np.random.default_rng(2)
    for batch in table.iter_batches(64, columns=["audio"]):
        # Several readers: a few sentences of every place in the file.
        for i in rng.choice(len(batch), min(len(batch), 24), replace=False):
            f = f"{out}/speech/{done:05d}.npz"; done += 1
            if done > int(most): return
            if os.path.exists(f): continue
            x, r = sf.read(io.BytesIO(batch["audio"][int(i)]["bytes"].as_py()), dtype="float32"); assert r == 16000
            keep(f, melof(resample_poly(x, 441, 320).astype("f4")), said(a, x))
            if done % 50 == 0: print(done, "sentences, seconds each %.1f" % ((time.time() - t) / done), flush=True)


def bent(m, z, rng, wide):
    """The same sung slower or quicker and by a larger or smaller throat, so that a few songs are many."""
    n = len(m); k = max(8, int(n * np.exp(rng.uniform(-.2, wide)))); at = np.linspace(0, n - 1, k); lo = at.astype(int); hi = np.minimum(lo + 1, n - 1); w = (at - lo)[:, None].astype("f4")
    m = m[lo].astype("f4") * (1 - w) + m[hi].astype("f4") * w; z = z[np.rint(at).astype(int)]
    f = np.arange(MELS) * np.exp(rng.uniform(-.16, .16)); lo = np.minimum(f.astype(int), MELS - 1); hi = np.minimum(lo + 1, MELS - 1); w = np.clip(f - lo, 0, 1).astype("f4"); return m[:, lo] * (1 - w) + m[:, hi] * w, z


def network(channels=192, blocks=10, kernel=17, drop=0.):
    import torch
    from torch import nn

    class Block(nn.Module):
        """ConvNeXt along the time: three seconds are seen by all of them together."""
        def __init__(self):
            super().__init__(); self.along = nn.Conv1d(channels, channels, kernel, padding=kernel // 2, groups=channels); self.norm = nn.LayerNorm(channels)
            self.up = nn.Linear(channels, channels * 4); self.down = nn.Linear(channels * 4, channels); self.scale = nn.Parameter(torch.full((channels,), .1)); self.drop = nn.Dropout(drop)

        def forward(self, x):
            y = self.along(x.transpose(1, 2)).transpose(1, 2); return x + self.scale * self.drop(self.down(self.drop(nn.functional.gelu(self.up(self.norm(y))))))

    class Letters(nn.Module):
        def __init__(self):
            super().__init__(); self.before = nn.Conv1d(MELS, channels, 5, padding=2); self.blocks = nn.ModuleList(Block() for _ in range(blocks)); self.norm = nn.LayerNorm(channels); self.out = nn.Linear(channels, LETTERS)

        def forward(self, mel):
            # Every frequency around its own mean: a phone's recording and a studio's look alike then.
            x = (mel - mel.mean((1, 2), keepdim=True)) / 2; x = self.before(x.transpose(1, 2)).transpose(1, 2)
            for b in self.blocks: x = b(x)
            return self.out(self.norm(x)).log_softmax(-1)
    return Letters()


def train(out, minutes=60, length=400, batch=12):
    """The small network learns to say what the large one says. New songs are picked up while they come in."""
    import torch
    torch.set_num_threads(T); rng = np.random.default_rng(); net = network(drop=.12); best = torch.optim.AdamW(net.parameters(), 2e-3, weight_decay=.05, betas=(.9, .98)); step = 0; begun = time.time(); minutes = float(minutes)
    shadow = None; state = out + "/letters.pt"
    if os.path.exists(state): s = torch.load(state, weights_only=True); net.load_state_dict(s["now"]); shadow = s["net"]; step = s["step"]; print("goes on at", step, flush=True)
    seen = {}; test = []; least = 9.

    def every(kind): return [read(f) for f in sorted(glob.glob(f"{out}/{kind}/*.npz"))]
    def read(f):
        if f not in seen: d = np.load(f); seen[f] = (d["x"], d["z"])
        return seen[f]
    def loss(said, wanted):
        # Most of the time nothing is sung: the letters count more than that.
        p = wanted.exp(); w = .3 + 2 * (1 - p[..., :1]); return ((p * (wanted - said)) * w).sum(-1).mean()
    average = []
    while time.time() - begun < minutes * 60:
        if step % 200 == 0:
            speech, song = every("speech"), every("song"); music = [np.load(f) for f in glob.glob(out + "/music/*.npy")]
            # What is measured with is never learned from, and stays the same when more songs come.
            held = [i for i, f in enumerate(sorted(glob.glob(f"{out}/song/*.npz"))) if zlib.crc32(os.path.basename(f).encode()) % 10 == 0]
            test = [song[i] for i in held] + speech[:8]; song = [d for i, d in enumerate(song) if i not in held]; speech = speech[8:]
        x = np.zeros((batch, length, MELS), "f4"); z = np.full((batch, length, LETTERS), -16., "f4"); z[..., 0] = 0
        for i in range(batch):
            from_song = len(song) > 30 and rng.random() < min(.65, len(song) / 300); d = (song if from_song else speech); m, t = d[rng.integers(len(d))]; at = 0
            while at < length:
                a = rng.integers(max(1, len(m) - 60)); q, v = bent(m[a:a + length], t[a:a + length], rng, .2 if from_song else .5); n = min(length - at, len(q)); x[i, at:at + n] = q[:n]; z[i, at:at + n] = v[:n]; at += n; m, t = d[rng.integers(len(d))]
            if music and rng.random() < (.25 if from_song else .75):
                b = music[rng.integers(len(music))]; a = rng.integers(max(1, len(b) - length)); b = b[a:a + length].astype("f4"); gain = 10 ** rng.uniform(-1.3, .1)
                x[i, :len(b)] = np.log1p(np.hypot(np.expm1(x[i, :len(b)]), np.expm1(b) * gain))
            x[i] = np.log1p(np.expm1(x[i]) * 10 ** rng.uniform(-.6, .4))
            for _ in range(3): f = rng.integers(MELS); x[i, :, f:f + rng.integers(1, 18)] = x[i].mean(); f = rng.integers(length); x[i, f:f + rng.integers(1, 12)] = x[i].mean()
        for g in best.param_groups: g["lr"] = 2e-3 * min(1, (step + 1) / 200) * max(.04, .5 * (1 + np.cos(np.pi * min(1, (time.time() - begun) / minutes / 60))))
        with torch.autocast("cpu", torch.bfloat16): said = net(torch.from_numpy(x))
        l = loss(said.float(), torch.from_numpy(z).log_softmax(-1)); best.zero_grad(); l.backward(); torch.nn.utils.clip_grad_norm_(net.parameters(), 1.); best.step(); average.append(l.item()); step += 1
        keep = min(.998, (step + 1) / (step + 20)); shadow = {k: v.clone() for k, v in net.state_dict().items()} if shadow is None else {k: shadow[k].mul_(keep).add_(v, alpha=1 - keep) for k, v in net.state_dict().items()}
        if step % 100 == 0:
            words = ""
            if step % 400 == 0:
                now = {k: v.clone() for k, v in net.state_dict().items()}; net.load_state_dict(shadow); net.eval()
                with torch.no_grad(): r = [loss(net(torch.from_numpy(m.astype("f4"))[None]), torch.from_numpy(t.astype("f4"))[None].log_softmax(-1)).item() for m, t in test]
                net.load_state_dict(now); net.train(); k = len(test) - 8; words = " songs %.3f speech %.3f" % (np.mean(r[:k]), np.mean(r[k:]))
                # The best one is kept, not the last one: with few songs it begins to know them by heart.
                if np.mean(r[:k]) < least: least = np.mean(r[:k]); torch.save({"net": shadow, "now": now, "step": step}, state)
            print(step, "loss %.3f%s, %d songs, %.2f s each" % (np.mean(average[-100:]), words, len(song), (time.time() - begun) / len(average)), flush=True)


def export(out, file):
    """With whole numbers of eight bits in the large tables."""
    import torch, onnx
    from onnxruntime.quantization import quantize_dynamic, QuantType
    net = network(); net.load_state_dict(torch.load(out + "/letters.pt", weights_only=True)["net"]); net.eval(); mel = torch.randn(1, 500, MELS); raw = file + ".raw"
    torch.onnx.export(net, (mel,), raw, input_names=["mel"], output_names=["letters"], dynamic_axes={"mel": {1: "time"}, "letters": {1: "time"}}, opset_version=17, dynamo=False)
    quantize_dynamic(raw, file, weight_type=QuantType.QInt8, op_types_to_quantize=["MatMul"], per_channel=True); os.remove(raw)
    a = session(file).run(None, {"mel": mel.numpy()})[0]; print(os.path.getsize(file) // 1024, "KB, changed by", float(np.abs(np.exp(a) - net(mel).exp().detach().numpy()).max()))


if __name__ == "__main__":
    globals()[sys.argv[1]](*sys.argv[2:])

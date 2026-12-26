"""Teaches the app to give back the high notes which MP3 and AAC threw away. Makes highs.json.

python highs.py hear MUSIC META.json [...] OUT [--part I/N]     squeezes songs with many codecs and writes down what was lost
python highs.py train OUT highs.json                            the lesson
python highs.py judge OUT MUSIC highs.json                      how near the songs of artists it never heard come to what they were
python highs.py check highs.json check_highs.json               an example for the test of the app

MUSIC holds NAME.mp3 with 256 kbit/s or more, META.json lists {"name", "artist"} of the songs (Free Music Archive).
As in DDSP (Google Magenta) the network makes no sound itself: it only says how loud every band should be, and a filter does the rest.
"""
import glob, json, os, subprocess, sys, tempfile, zlib
import numpy as np

SIZE, HOP, AHEAD = 1024, 256, 3
# Bands: twelve up to 4 kHz, then every 500 Hz up to 20 kHz.
EDGES = np.r_[0, 150, 300, 500, 750, 1000, 1300, 1700, 2100, 2500, 3000, 3500, np.arange(4000, 20001, 500)].astype(float)
LOW, HIGH = 12, 32
WINDOW = .5 - .5 * np.cos(2 * np.pi * np.arange(SIZE) / SIZE)
CODECS = {"mp3-64": ("mp3", "libmp3lame", "64k", 44100), "mp3-96": ("mp3", "libmp3lame", "96k", 44100), "mp3-128": ("mp3", "libmp3lame", "128k", 44100), "aac-64": ("m4a", "aac", "64k", 44100),
          "aac-96": ("m4a", "aac", "96k", 44100), "aac-128": ("m4a", "aac", "128k", 44100), "opus-64": ("ogg", "libopus", "64k", 48000), "none": None}


def run(*a, data=None): return subprocess.run(["ffmpeg", "-v", "quiet", "-y", *a], input=data, stdout=subprocess.PIPE).stdout


def load(path, start=0, length=None, rate=44100):
    x = run("-ss", str(start), *(["-t", str(length)] if length else []), "-i", path, "-ac", "2", "-ar", str(rate), "-f", "f32le", "-"); return np.frombuffer(x, "<f4").reshape(-1, 2).T.copy()


def squeeze(x, codec, rate=44100):
    if not CODECS[codec]: return x
    kind, name, bits, r = CODECS[codec]
    with tempfile.TemporaryDirectory() as d:
        run("-f", "f32le", "-ar", str(rate), "-ac", "2", "-i", "-", "-ar", str(r), "-c:a", name, "-b:a", bits, f"{d}/x.{kind}", data=x.T.astype("<f4").tobytes()); y = load(f"{d}/x.{kind}", rate=rate)
    y = np.pad(y, ((0, 0), (0, max(0, x.shape[1] - y.shape[1]))))[:, :x.shape[1]]
    # Codecs begin a little later. Without this everything would be compared with its neighbour.
    a, b = x[0, 40000:105536], y[0, 40000:105536]; c = np.fft.irfft(np.fft.rfft(b) * np.conj(np.fft.rfft(a))); lag = int(c.argmax()); lag = lag - 65536 if lag > 32768 else lag
    return np.roll(y, -lag, 1) if 0 < abs(lag) < 4000 else y


def frames(x):
    """Spectra of both channels: channel, frame, bin."""
    n = (x.shape[1] - SIZE) // HOP + 1; return np.fft.rfft(np.lib.stride_tricks.sliding_window_view(x, SIZE, 1)[:, ::HOP][:, :n] * WINDOW, axis=2)


def bands(power, rate=44100):
    """Mean power of a bin in every band."""
    e = np.round(EDGES * SIZE / rate).astype(int); return np.stack([power[..., a:max(a + 1, b)].mean(-1) for a, b in zip(e[:-1], e[1:])], -1)


def decibels(b): return 10 * np.log10(b + 1e-9)


def hear(music, metas, out, part):
    i, n = map(int, part.split("/")); os.makedirs(out, exist_ok=True); songs = [r for f in metas for r in json.load(open(f))]
    for r in songs[i::n]:
        f, to = f"{music}/{r['name']}.mp3", f"{out}/{r['name']}.npz"
        if os.path.exists(to) or not os.path.exists(f): continue
        rate = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=bit_rate", "-of", "csv=p=0", f], stdout=subprocess.PIPE).stdout.decode().strip().strip(",")
        if not rate.isdigit() or int(rate) < 250000: continue
        x = load(f, 10, 7)
        if x.shape[1] < 44100 * 6 or np.abs(x).max() < .02: continue
        rng = np.random.default_rng(zlib.crc32(r["name"].encode())); d = dict(true=decibels(bands((np.abs(frames(x)) ** 2).mean(0))).astype("f2"), artist=r["artist"])
        for c in [*rng.choice([c for c in CODECS if c != "none"], 3, replace=False), "none"]: d[c] = decibels(bands((np.abs(frames(squeeze(x, c))) ** 2).mean(0))).astype("f2")
        np.savez(to, **d)


def slow(b, memory=350):
    """What the song has sounded like until now: a mean which forgets after two seconds. b: ..., frame, band."""
    out = np.empty_like(b); m = 0.
    for t in range(b.shape[-2]): k = max(1 / (t + 1), 1 / memory); m = m + (b[..., t, :] - m) * k; out[..., t, :] = m
    return out


def seen(b):
    """What the network is told, and the level everything is measured from."""
    m = slow(b); level = m[..., :LOW].mean(-1, keepdims=True); return np.clip(np.concatenate([b - level, m - level], -1), -80, 40) / 20, level


def network():
    import torch
    from torch import nn

    class Lost(nn.Module):
        def __init__(self): super().__init__(); self.enter = nn.Linear(2 * (LOW + HIGH), 96); self.time = nn.GRU(96, 96, batch_first=True); self.tell = nn.Linear(192, HIGH)
        def forward(self, x):
            # A codec only takes away, so there is only something to be added to what is still there.
            y = torch.relu(self.enter(x)); z, _ = self.time(y); return x[:, :-AHEAD, LOW:LOW + HIGH] + nn.functional.softplus(self.tell(torch.cat([y, z], -1))[:, AHEAD:], 5.)
    return Lost()


def split(files): 
    names = sorted({str(np.load(f)["artist"]) for f in files}); np.random.default_rng(0).shuffle(names); held = set(names[::6]); return [f for f in files if str(np.load(f)["artist"]) not in held], [f for f in files if str(np.load(f)["artist"]) in held]


def train(out, to, epochs=int(os.environ.get("EPOCHS", "30"))):
    import torch
    torch.manual_seed(0); torch.set_num_threads(4); known, held = split(sorted(glob.glob(out + "/*.npz")))

    def read(files):
        X, Y, C = [], [], []
        for f in files:
            z = np.load(f)
            for c in z.files:
                if c in ("true", "artist"): continue
                x, level = seen(z[c].astype("f4")[:1150]); y = np.clip(z["true"].astype("f4")[:1150] - level, -80, 40)[:, LOW:] / 20
                if len(x) == 1150: X.append(x); Y.append(y); C.append(c)
        return torch.tensor(np.stack(X)), torch.tensor(np.stack(Y)), np.array(C)
    X, Y, _ = read(known); x, y, c = read(held); print(len(known), "songs,", len(held), "of artists kept aside,", len(X), "pieces", flush=True); m = network(); print("numbers:", sum(p.numel() for p in m.parameters()))
    o = torch.optim.AdamW(m.parameters(), 2e-3, weight_decay=.01); steps = epochs * (len(X) // 24 + 1); plan = torch.optim.lr_scheduler.OneCycleLR(o, 4e-3, steps)
    # The network hears a few frames more than it has to tell.
    err = lambda p, q: (p - q[:, :-AHEAD]).abs()
    for e in range(epochs):
        for i in torch.randperm(len(X)).split(24): a = int(torch.randint(0, 650, ())); l = err(m(X[i, a:a + 500]), Y[i, a:a + 500])[:, 20:].mean(); o.zero_grad(); l.backward(); torch.nn.utils.clip_grad_norm_(m.parameters(), 1.); o.step(); plan.step()
        if e % 6 == 5 or e == epochs - 1:
            with torch.no_grad(): p = m(x)
            print(e + 1, "wrong by dB in a band:", {k: (round(float((x[c == k][:, :, LOW:LOW + HIGH] - y[c == k]).abs().mean() * 20), 1), round(float(err(p, y)[c == k].mean() * 20), 1)) for k in CODECS}, "(before, after)", flush=True)
    g = m.time; r = lambda v: np.round(v.detach().numpy().astype(float), 4).tolist()
    json.dump(dict(enter=r(m.enter.weight), enterBias=r(m.enter.bias), input=r(g.weight_ih_l0), inputBias=r(g.bias_ih_l0), state=r(g.weight_hh_l0), stateBias=r(g.bias_hh_l0), tell=r(m.tell.weight), tellBias=r(m.tell.bias)), open(to, "w"), separators=(",", ":")); torch.save(m.state_dict(), to + ".pt")


def tell(w, x):
    """The network in numpy, as the app has it: how many dB every band lacks. x: frame, 2 * band."""
    sig = lambda v: 1 / (1 + np.exp(-v)); w = {k: np.array(v, "f4") for k, v in w.items()}; h = np.zeros(96, "f4"); out = []
    for v in x:
        y = np.maximum(w["enter"] @ v + w["enterBias"], 0); r, z, n = np.split(w["input"] @ y + w["inputBias"], 3); a, b, c = np.split(w["state"] @ h + w["stateBias"], 3)
        r, z = sig(r + a), sig(z + b); n = np.tanh(n + r * c); h = (1 - z) * n + z * h; out.append(np.logaddexp(0, 5 * (w["tell"] @ np.concatenate([y, h]) + w["tellBias"])) / 5 * 20)
    return np.array(out)


SHIFT = 92  # Bins, about 4 kHz. A multiple of SIZE / HOP: only then the copy is in step with itself.


def mend(w, x, rate=44100, least=3., noise=0.):
    """Gives a song its highs back: x, 2 channels -> what is to be added. A band goes half way to its neighbours, and no copy is louder than .7 of its source:
    without that one spot in twenty of an MP3 of 64 kbit/s came out more than 6 dB too loud."""
    F = frames(x); P = bands((np.abs(F) ** 2).mean(0), rate); B = decibels(P); lack = tell(w, seen(B)[0])[AHEAD:]; n = len(lack); e = np.round(EDGES * SIZE / rate).astype(int); out = np.zeros_like(x); usual = np.zeros(HIGH); rng = np.random.default_rng(0)
    norm = WINDOW / (WINDOW ** 2).sum() * HOP
    have = 10 * np.log10(P[:n, LOW:] + 1e-9); loud = np.pad(have + lack, ((0, 0), (1, 1)), "edge"); more = np.where(lack >= least, np.maximum(loud[:, 1:-1] / 2 + (loud[:, :-2] + loud[:, 2:]) / 4 - have, 0), 0)
    for t in range(n):
        usual += (lack[t] - usual) * max(1 / (t + 1), 1 / 350); dead = np.flatnonzero(usual > 8); top = e[LOW + dead[0]] if len(dead) else e[-1]
        S = np.zeros((2, SIZE // 2 + 1), complex)
        for b in range(HIGH):
            if more[t, b] < 1: continue
            a, c = e[LOW + b], e[LOW + b + 1]; j = np.arange(a, c); k = j - SHIFT * np.maximum(1, np.ceil((j - top + 1) / SHIFT)).astype(int); src = F[:, t, k]; want = P[t, LOW + b] * (10 ** (more[t, b] / 10) - 1); have = (np.abs(src) ** 2).mean() + 1e-12
            if noise: r = rng.standard_normal((2, len(j))) + 1j * rng.standard_normal((2, len(j))); src = np.sqrt(1 - noise) * src + np.sqrt(noise * have / 2) * r
            S[:, j] = src * min(np.sqrt(want / have), .7)
        out[:, t * HOP:t * HOP + SIZE] += np.fft.irfft(S, axis=1) * norm
    return out


def judge(out, music, to, n=8):
    """How near the spectrum from 4 to 20 kHz comes to the one of the song before it was squeezed, in dB."""
    w = json.load(open(to)); files = split(sorted(glob.glob(out + "/*.npz")))[1]; files = files[::max(1, len(files) // n)][:n]; R = {}
    L = lambda x: 20 * np.log10(np.abs(frames(x))[0, 20:-20, 93:464] + 1e-3)
    for f in files:
        x = load(f"{music}/{os.path.basename(f)[:-4]}.mp3", 10, 5); X = L(x)
        for c in CODECS:
            y = squeeze(x, c); d = lambda v: float(np.sqrt(((L(v) - X) ** 2).mean(1)).mean()); a = mend(w, y); R.setdefault(c, []).append((d(y), d(y + a), d(y + mend(w, y, noise=.5)), 10 * np.log10((a ** 2).sum() / (x ** 2).sum() + 1e-12)))
    for c, r in R.items(): print(c, "before %.1f, after %.1f, half noise %.1f; added %.0f dB below the song" % tuple(np.mean(r, 0)))


def check(to, out):
    """A made-up song for the test of the app: what has to be added to it."""
    w = json.load(open(to)); r = np.random.default_rng(3); n = 44100; t = np.arange(n) / 44100
    x = np.stack([sum(np.sin(2 * np.pi * f * k * t + p) / k for f in (220 + 60 * c, 331) for k in range(1, 30) if f * k < 9000) for c, p in ((0, 0), (1, .7))]) * .06
    hit = np.convolve(r.standard_normal(n), np.sinc((np.arange(101) - 50) * 18000 / 44100) * np.hanning(101) * 18000 / 44100, "same"); x += hit * np.exp(-(t % .25) * 40) * .08
    x = (x * 32768).round().clip(-32768, 32767) / 32768; a = mend(w, x); print("added, dB below:", 10 * np.log10((a ** 2).sum() / (x ** 2).sum()))
    json.dump(dict(left=(x[0] * 32768).astype(int).tolist(), right=(x[1] * 32768).astype(int).tolist(), added=[(v[::53] * 32768).round(2).tolist() for v in a]), open(out, "w"), separators=(",", ":"))


if __name__ == "__main__":
    if sys.argv[1] == "hear": part = sys.argv[sys.argv.index("--part") + 1] if "--part" in sys.argv else "0/1"; a = [v for v in sys.argv[2:] if v not in ("--part", part)]; hear(a[0], a[1:-1], a[-1], part)
    if sys.argv[1] == "train": train(*sys.argv[2:4])
    if sys.argv[1] == "judge": judge(*sys.argv[2:5])
    if sys.argv[1] == "check": check(*sys.argv[2:4])

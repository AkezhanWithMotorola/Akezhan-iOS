"""Teaches mixingbyakezhan where bars and phrases begin and what a song sounds like.

python phrases.py HEARD ANSWERS OUT.json

HEARD is what the app itself heard of the music (the test TeachDump writes it), ANSWERS is what teach.py wrote. Three small networks learn:
  bars   which of the eight half beats of a bar is its first one, from Beat This!
  news   where a new part begins, from CUE-DETR
  style  sixteen numbers which are alike for songs which CLAP finds alike
"""
import glob, json, os, sys
import numpy as np
import torch
from torch import nn
from torch.nn import functional as F

LOOKS = 11
torch.set_num_threads(int(os.environ.get("OMP_NUM_THREADS", "2")))


def windows(heard, answers):
    """Both ends of every track with the beats of the app and the first beats of the teacher."""
    out = []
    for path in sorted(glob.glob(answers + "/beat/*.npz")):
        name = os.path.basename(path)[:-4]
        if not os.path.exists(f"{heard}/{name}.json"): continue
        said = json.load(open(f"{heard}/{name}.json")); z = np.load(path); down = 1 / (1 + np.exp(-np.nan_to_num(z["down"], nan=-9)))
        for end in ("begin", "end"):
            q = said.get(end)
            if not q or not q.get("between"): continue
            p = q["period"]; begins = 0 if end == "begin" else max(0, said["length"] - 60000); t = [q["first"], 0]
            t[1] = t[0] - p / 2 if t[0] - begins >= p / 2 else t[0] + p / 2
            grids = [np.array(q[k], np.float32) for k in ("looks", "between")]; true = np.zeros(8)
            for g in (0, 1):
                v = ((t[g] + np.arange(len(grids[g])) * p) / 20).astype(int); s = np.array([down[max(0, i - 2):i + 4].max() if 0 <= i < len(down) else 0 for i in v])
                for k in range(4): true[g * 4 + k] = s[k::4].mean()
            top = np.sort(true)
            # Only where the teacher has no doubt and counts in four.
            if top[-1] > .5 and top[-2] < .35: out.append(dict(name=name, grids=grids, y=int(true.argmax()), mine=int(round((q["bar"] - t[0]) / p)) % 4, times=t, period=p))
    return out


class Bars(nn.Module):
    def __init__(self, h=24):
        super().__init__(); self.a, self.b, self.scale = nn.Linear(LOOKS * 7, h), nn.Linear(h, 1), nn.Parameter(torch.tensor(8.))

    def forward(self, grids, drop=0.):
        out = []
        for x in grids:
            x = F.dropout(x, drop, self.training); x = F.pad(x.T[None], (2, 4), mode="replicate")[0].T.unfold(0, 7, 1).transpose(1, 2).reshape(len(x), -1)
            v = self.b(F.relu(self.a(x)))[:, 0]; out += [v[k::4].mean() for k in range(4)]
        return torch.stack(out) * self.scale


def fit_bars(data, epochs=25):
    torch.manual_seed(0); rng = np.random.default_rng(0); m = Bars(); o = torch.optim.AdamW(m.parameters(), 3e-3, weight_decay=3e-2); s = torch.optim.lr_scheduler.CosineAnnealingLR(o, epochs)
    for _ in range(epochs):
        m.train()
        for c, i in enumerate(rng.permutation(len(data))):
            # A random piece of the window, so that the first beat stands anywhere.
            t = data[i]; n = min(map(len, t["grids"])); size = int(rng.integers(min(24, n - 1), n)); a = int(rng.integers(0, n - size + 1)); y = t["y"] // 4 * 4 + (t["y"] % 4 - a) % 4
            (F.cross_entropy(m([torch.tensor(g[a:a + size]) for g in t["grids"]], .1)[None], torch.tensor([y]), label_smoothing=.05) / 8).backward()
            if c % 8 == 7: o.step(); o.zero_grad()
        s.step()
    return m.eval()


def changes(looks, k):
    """What is different at the beginning of every bar; the same as changes() in Phrases.kt."""
    n = (len(looks) - k) // 4; b = looks[k:k + 4 * n].reshape(n, 4, LOOKS); b = np.concatenate([b[:, :, :6].mean(1), b[:, 0, 9:11]], 1); c = np.concatenate([np.zeros((1, 8)), np.cumsum(b, 0)]); i = np.arange(n)

    def mean(a, z): a = np.clip(a, 0, n); z = np.clip(z, 0, n); return (c[z] - c[a]) / np.maximum(z - a, 1)[:, None] * (z > a)[:, None]
    d = [(mean(i, i + w) - mean(i - w, i))[:, :6] * (i > 0)[:, None] for w in (1, 4, 8)]
    d += [(mean(i - 1, i) - mean(i - 5, i - 1))[:, :6] * (i > 4)[:, None], np.abs(d[1]), b[:, 6:8], mean(i, i + 4)[:, :3]]
    return np.concatenate(d, 1).astype(np.float32)


def parts(data, answers):
    out = []
    for t in data:
        path = f"{answers}/cue/{t['name']}.npz"
        if not os.path.exists(path): continue
        z = np.load(path); g, k = divmod(t["y"], 4); x = changes(t["grids"][g], k)
        if len(x) < 20: continue
        at = (t["times"][g] + (k + 4 * np.arange(len(x))) * t["period"]) / 1000; s = np.array([max([0.] + list(z["score"][abs(z["pos"] - v) < .12])) for v in at], np.float32); s[0] = np.nan
        out.append(dict(name=t["name"], x=x, s=s))
    return out


class News(nn.Module):
    def __init__(self, h=12): super().__init__(); self.a, self.b = nn.Linear(35, h), nn.Linear(h, 1)
    def forward(self, x): return self.b(F.relu(self.a((x - self.mean) / self.spread)))[..., 0]


def fit_news(data, epochs=150):
    torch.manual_seed(0); m = News(); x = torch.tensor(np.concatenate([t["x"][1:] for t in data])); y = torch.tensor(np.concatenate([(t["s"][1:] - np.nanmean(t["s"])) / (np.nanstd(t["s"]) + .03) for t in data])).float()
    m.mean, m.spread = x.mean(0), x.std(0) + 1e-3; o = torch.optim.AdamW(m.parameters(), 4e-3, weight_decay=.1); s = torch.optim.lr_scheduler.CosineAnnealingLR(o, epochs * (len(x) // 256 + 1))
    for _ in range(epochs):
        for i in torch.randperm(len(x)).split(256): l = F.smooth_l1_loss(m(x[i]), y[i]); o.zero_grad(); l.backward(); o.step(); s.step()
    return m.eval()


def folded(v): return np.array([np.nanmean(v[i::8]) for i in range(8)])


class Style(nn.Module):
    def __init__(self, n, h=32, out=16): super().__init__(); self.a, self.b = nn.Linear(n, h), nn.Linear(h, out)
    def forward(self, x, drop=0.): return F.normalize(self.b(F.dropout(F.relu(self.a(((x - self.mean) / self.spread).clamp(-4, 4))), drop, self.training)), dim=1)


def fit_style(x, e, epochs=120):
    torch.manual_seed(0); m = Style(x.shape[1]); x, e = torch.tensor(x), torch.tensor(e); m.mean, m.spread = x.mean(0), x.std(0) + 1e-2
    o = torch.optim.AdamW(m.parameters(), 3e-3, weight_decay=.1); s = torch.optim.lr_scheduler.CosineAnnealingLR(o, epochs)
    for _ in range(epochs):
        m.train()
        for i in torch.randperm(len(x)).split(128):
            if len(i) < 16: continue
            v = m(x[i] + .1 * m.spread * torch.randn_like(x[i]), .2); l = F.mse_loss(v @ v.T, e[i] @ e[i].T); o.zero_grad(); l.backward(); o.step()
        s.step()
    return m.eval()


def folds(names, n=5):
    u = sorted(set(names)); np.random.default_rng(0).shuffle(u); f = {v: i % n for i, v in enumerate(u)}; return np.array([f[v] for v in names])


def main(heard, answers, out):
    data = windows(heard, answers); fold = folds([t["name"] for t in data]); y = np.array([t["y"] for t in data]); old = np.array([t["mine"] for t in data]); p = np.zeros((len(y), 8))
    for k in range(5):
        m = fit_bars([t for t, f in zip(data, fold) if f != k])
        with torch.no_grad():
            for i in np.flatnonzero(fold == k): p[i] = m([torch.tensor(g) for g in data[i]["grids"]]).softmax(0).numpy()
    a = p.argmax(1); sure = p.max(1) >= .7
    print(f"bars, {len(y)} windows of {len(set(t['name'] for t in data))} tracks: by the strongest kick {np.mean(old == y):.3f}, learned {np.mean(a == y):.3f}; sure of {sure.mean():.2f} and then {np.mean((a == y)[sure]):.3f}; "
          f"half a beat off {np.mean(y >= 4):.3f} -> {np.mean(a // 4 != y // 4):.3f}", flush=True)
    bars = fit_bars(data)

    cues = parts(data, answers); fold = folds([t["name"] for t in cues]); right, beaten = [], []
    for k in range(5):
        m = fit_news([t for t, f in zip(cues, fold) if f != k])
        for t in (t for t, f in zip(cues, fold) if f == k):
            with torch.no_grad(): v = m(torch.tensor(t["x"])).numpy()
            v[0] = np.nan; right.append(np.nanargmax(folded(v)) == np.nanargmax(folded(t["s"]))); w = v + np.resize(folded(v), len(v)); beaten.append(np.mean(t["s"][1:] <= t["s"][1 + np.nanargmax(w[1:])]))
    print(f"news, {len(cues)} windows: the phrase of eight bars found in {np.mean(right):.2f} (chance .125); the chosen place is better than {np.mean(beaten):.2f} of the others (chance .5)", flush=True)
    news = fit_news(cues)

    x, e, names = [], [], []
    for path in sorted(glob.glob(answers + "/clap/*.npz")):
        name = os.path.basename(path)[:-4]; said = json.load(open(f"{heard}/{name}.json")) if os.path.exists(f"{heard}/{name}.json") else {}
        if "colour" in said: v = np.load(path)["e"]; v = (v / np.linalg.norm(v, axis=1, keepdims=True)).mean(0); x.append(said["colour"]); e.append(v); names.append(name)
    x, e = np.array(x, np.float32), np.array(e, np.float32); fold = folds(names)
    # All music points about the same way in CLAP; what is different between songs is what counts.
    def centred(v, by): v = v - by.mean(0); return v / np.linalg.norm(v, axis=1, keepdims=True)
    from scipy.stats import spearmanr
    rank, near = [], []
    for k in range(5):
        tr, te = fold != k, fold == k; m = fit_style(x[tr], centred(e[tr], e[tr])); c = centred(e[te], e[tr]); c = c @ c.T
        with torch.no_grad(): v = m(torch.tensor(x[te])).numpy()
        s = v @ v.T; u = np.triu_indices(len(c), 1); rank.append(spearmanr(s[u], c[u])[0]); np.fill_diagonal(s, -9); np.fill_diagonal(c, np.nan)
        # The song which the small one finds nearest: how many of the others are farther for CLAP?
        near.append(np.mean([np.nanmean(c[i] <= c[i, s[i].argmax()]) for i in range(len(c))]))
    print(f"style, {len(x)} songs: rank correlation with CLAP {np.mean(rank):.2f}; the nearest song is nearer for CLAP than {np.mean(near):.2f} of the others (chance .5)", flush=True)
    style = fit_style(x, centred(e, e))

    def numbers(t): return [round(float(v), 4) for v in t.detach().flatten()]
    t = data[0]; c = changes(t["grids"][0], 0)
    with torch.no_grad():
        check = dict(looks=[[round(float(v), 3) for v in r] for r in t["grids"][0]], between=[[round(float(v), 3) for v in r] for r in t["grids"][1]], first=bars([torch.tensor(g) for g in t["grids"]]).softmax(0).tolist(),
                     news=news(torch.tensor(c)).tolist(), colour=[round(float(v), 3) for v in x[0]], style=style(torch.tensor(x[:1]))[0].tolist())
    json.dump(dict(phrases=dict(bars=dict(w1=numbers(bars.a.weight), b1=numbers(bars.a.bias), w2=numbers(bars.b.weight), b2=float(bars.b.bias), scale=float(bars.scale)),
                                news=dict(w1=numbers(news.a.weight), b1=numbers(news.a.bias), w2=numbers(news.b.weight), b2=float(news.b.bias), mean=numbers(news.mean), spread=numbers(news.spread))),
                   style=dict(w1=numbers(style.a.weight), b1=numbers(style.a.bias), w2=numbers(style.b.weight), b2=numbers(style.b.bias), mean=numbers(style.mean), spread=numbers(style.spread)), check=check), open(out, "w"), separators=(",", ":"))


if __name__ == "__main__":
    main(*sys.argv[1:])

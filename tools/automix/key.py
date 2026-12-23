"""Teaches mixingbyakezhan to hear the key of a song.

python key.py TRACKS_DIR LABELS.tsv OUT.json
TRACKS_DIR holds NAME.raw (mono, 22050 Hz, 16 bit), LABELS.tsv has lines "NAME<tab>Eb minor".
"""
import json, sys
from concurrent.futures import ProcessPoolExecutor
import numpy as np
import scipy.signal as sg
import torch

NAMES = {"C": 0, "Db": 1, "D": 2, "Eb": 3, "E": 4, "F": 5, "Gb": 6, "G": 7, "Ab": 8, "A": 9, "Bb": 10, "B": 11}


# Where the learning starts: how listeners rate the twelve notes within a key (Krumhansl, as adapted by Sha'ath).
MAJOR = [6.6, 2.0, 3.5, 2.3, 4.6, 4.0, 2.5, 5.2, 2.4, 3.7, 2.3, 3.4]
MINOR = [6.5, 2.7, 3.5, 5.4, 2.6, 3.5, 2.5, 5.2, 4.0, 2.7, 4.3, 3.2]


def notes(path):
    """The same as chroma() in TrackTone.kt, for forty seconds from the middle."""
    x = np.fromfile(path, "<i2").astype(np.float32) / 32768
    rate = 22050 / 4
    x = x[:len(x) // 4 * 4].reshape(-1, 4).mean(1)
    a = max(0, (len(x) - int(40 * rate)) // 2); x = x[a:a + int(40 * rate)]
    f, _, z = sg.stft(x, rate, nperseg=8192, noverlap=4096, boundary=None, padded=False)
    keep = (f > 35) & (f < 2100); f = f[keep]; power = np.abs(z[keep])
    pitch = 12 * np.log2(f / 440) + 69
    power = power / (power.max(0, keepdims=True) + 1e-9)
    mean = (np.maximum(power - sg.medfilt(power.astype(float), (41, 1)), 0) ** .5).mean(1)
    shifts = np.arange(20) * .05 - .5; g = f > 150
    tuning = shifts[np.argmax([(mean[g] * np.cos(np.pi * (pitch[g] - s - np.round(pitch[g] - s))) ** 8).sum() for s in shifts])]
    out = []
    for lo, hi in ((40, 160), (160, 640), (640, 2000)):
        q = (f >= lo) & (f < hi); u = pitch[q] - tuning; n = np.round(u).astype(int) % 12; w = np.cos(np.pi * (u - np.round(u))) ** 4
        c = np.bincount(n, w * mean[q], 12) / np.maximum(np.bincount(n, w, 12), 1e-9)
        c = c - c.mean(); out.append(c / (np.linalg.norm(c) + 1e-9))
    return np.concatenate(out)


def turned(x):
    """Every song in twelve transpositions: one set of weights serves all the keys."""
    return np.stack([np.concatenate([np.roll(x[:, 12 * b:12 * b + 12], -i, 1) for b in range(3)], 1) for i in range(12)], 1).astype(np.float32)


def fit(r, y, reg=.03, power=.5, scale=3.):
    start = np.array([(np.array(p) - np.mean(p)) / np.linalg.norm(np.array(p) - np.mean(p)) for p in (MAJOR, MINOR)])
    start = torch.tensor(np.tile(start, 3) * scale, dtype=torch.float32)
    w = start.clone().requires_grad_(); b = torch.zeros(2, requires_grad=True); r = torch.tensor(r); y = torch.tensor(y)
    # Most of the club tracks are minor; without weights a clear C major would be called C minor.
    share = (y >= 12).float().mean(); weight = torch.where(y >= 12, .5 / share, .5 / (1 - share)) ** power
    o = torch.optim.LBFGS([w, b], max_iter=80)

    def step():
        o.zero_grad(); s = torch.cat([r @ w[0] + b[0], r @ w[1] + b[1]], 1)
        loss = (torch.nn.functional.cross_entropy(s, y, reduction="none") * weight).mean() + reg * ((w - start) ** 2).sum(); loss.backward(); return loss
    o.step(step); return w.detach().numpy(), b.detach().numpy()


def chances(r, w, b):
    s = np.concatenate([r @ w[0] + b[0], r @ w[1] + b[1]], 1); s = np.exp(s - s.max(1, keepdims=True)); return s / s.sum(1, keepdims=True)


def main(folder, labels, out):
    rows = [l.rstrip("\n").split("\t") for l in open(labels)]
    with ProcessPoolExecutor(4) as pool: x = np.array(list(pool.map(notes, [f"{folder}/{r[0]}.raw" for r in rows])))
    y = np.array([NAMES[r[1].split()[0]] + 12 * r[1].endswith("minor") for r in rows]); r = turned(x)
    # Every track is judged by weights which never saw it.
    p = np.zeros((len(y), 24)); order = np.random.default_rng(1).permutation(len(y))
    for f in range(10): test = order[f::10]; train = np.setdiff1d(order, test); p[test] = chances(r[test], *fit(r[train], y[train]))
    right = p.argmax(1) == y; sure = p.max(1) >= .5
    print(f"{len(y)} tracks: right {right.mean():.3f}; sure of {sure.mean():.2f} of them and then right {right[sure].mean():.3f}; major {right[y < 12].mean():.2f}, minor {right[y >= 12].mean():.2f}")
    w, b = fit(r, y)
    json.dump({"w": [[round(float(v), 4) for v in q] for q in w], "b": [round(float(v), 4) for v in b]}, open(out, "w"), separators=(",", ":"))


if __name__ == "__main__":
    main(*sys.argv[1:])

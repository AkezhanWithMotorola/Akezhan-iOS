"""Teaches mixingbyakezhan to hear the key of a song.

python key.py TRACKS_DIR LABELS.tsv OUT.json

TRACKS_DIR holds NAME.22050.raw (mono, 16 bit), LABELS.tsv has lines "NAME<tab>Eb minor<tab>artist<tab>train|test".
First it learns from the train half and is judged by the test half, without artists who are in both; then it learns from everything.
"""
import json, os, sys
from concurrent.futures import ProcessPoolExecutor
import numpy as np
import torch
from torch import nn
from torch.nn import functional as F

NAMES = {"C": 0, "C#": 1, "Db": 1, "D": 2, "D#": 3, "Eb": 3, "E": 4, "F": 5, "F#": 6, "Gb": 6, "G": 7, "G#": 8, "Ab": 8, "A": 9, "A#": 10, "Bb": 10, "B": 11}
FRAME, RATE, STEPS = 8192, 22050 / 4, 144
HEARD = 54  # frames in the forty seconds which the app hears


def sheet(x):
    """Half semitones from the lowest C of a piano by frames; the same as sheetOf() in TrackTone.kt."""
    n = (len(x) - FRAME) // (FRAME // 2) + 1; window = .5 - .5 * np.cos(2 * np.pi * np.arange(FRAME) / FRAME)
    power = np.abs(np.fft.rfft(np.stack([x[i * FRAME // 2:i * FRAME // 2 + FRAME] for i in range(n)]) * window, axis=1)).astype(np.float32)
    f = np.arange(power.shape[1]) * RATE / FRAME; g = (f > 150) & (f < 2100); m = power[:, g]; m = (m / (m.max(1, keepdims=True) + 1e-9)).mean(0)
    p = 12 * np.log2(f[g] / 440) + 69; shifts = np.arange(20) * .05 - .5
    tuning = shifts[np.argmax([(m ** 2 * np.cos(np.pi * (p - s - np.round(p - s))) ** 8).sum() for s in shifts])]
    pitch = 12 * np.log2(np.maximum(f, 1) / 440) + 69 - tuning; w = np.maximum(0, 1 - np.abs(pitch[None] - (24 + np.arange(STEPS) / 2)[:, None]) / .5); w[:, f < 25] = 0
    s = power @ (w / np.maximum(w.sum(1, keepdims=True), 1e-9)).T; return np.log1p(s / (s.mean(1, keepdims=True) + 1e-6)).T.astype(np.float32)


def read(path):
    x = np.fromfile(path, "<i2").astype(np.float32) / 32768; s = sheet(x[:len(x) // 4 * 4].reshape(-1, 4).mean(1))
    return np.tile(s, (1, 150 // s.shape[1] + 1))[:, :150].astype(np.float16)


class Net(nn.Module):
    """Convolutions along pitch and time; then the octaves are folded, and all twelve tonics ask with the same weights."""
    def __init__(self, c=12, h=24, drop=.3):
        super().__init__(); self.drop = drop; self.fold, self.ask = nn.Linear(c * 6, h), nn.Linear(h * 24, 2)
        self.convs = nn.ModuleList([nn.Conv2d(1, c, (5, 5), padding=(2, 2)), nn.Conv2d(c, c, (5, 3), padding=(2, 1)), nn.Conv2d(c, c, (5, 3), padding=(2, 1))]); self.norms = nn.ModuleList([nn.BatchNorm2d(c) for _ in range(3)])

    def forward(self, x):
        x = x[:, None]
        for conv, norm in zip(self.convs, self.norms): x = F.relu(norm(conv(x)))
        x = x.mean(3); n, c, _ = x.shape; x = F.relu(self.fold(F.dropout(x.reshape(n, c * 6, 24).transpose(1, 2), self.drop, self.training)))
        x = torch.stack([torch.roll(x, -2 * i, 1).reshape(n, -1) for i in range(12)], 1); return self.ask(F.dropout(x, self.drop, self.training)).transpose(1, 2).reshape(n, 24)


def fit(x, y, epochs=20, frames=100, rate=4e-3, seed=0, drop=.3, decay=1e-2):
    torch.manual_seed(seed); rng = np.random.default_rng(seed); net = Net(drop=drop); x, y = torch.tensor(x), torch.tensor(y)
    # Most club music is minor; without weights a clear major would be called minor.
    share = (y >= 12).float().mean(); weight = torch.where(y >= 12, .5 / share, .5 / (1 - share)) ** .5
    o = torch.optim.AdamW(net.parameters(), rate, weight_decay=decay); s = torch.optim.lr_scheduler.OneCycleLR(o, rate, total_steps=epochs * (len(x) // 32 + 1))
    for _ in range(epochs):
        net.train()
        for i in torch.randperm(len(x)).split(32):
            # Another piece of the song, transposed, with another equaliser.
            a = int(rng.integers(0, x.shape[2] - frames)); k = int(rng.integers(-5, 7)); b = torch.roll(x[i][:, :, a:a + frames].float(), 2 * k, 1)
            if k > 0: b[:, :2 * k] = 0
            if k < 0: b[:, 2 * k:] = 0
            t = (y[i] % 12 + k) % 12 + 12 * (y[i] >= 12); l = (F.cross_entropy(net(b * (1 + .1 * torch.randn(len(b), STEPS, 1))), t, reduction="none", label_smoothing=.1) * weight[i]).mean(); o.zero_grad(); l.backward(); o.step(); s.step()
    return net.eval()


def chances(net, x):
    a = (x.shape[2] - HEARD) // 2
    with torch.no_grad(): return torch.cat([net(b.float()).softmax(1) for b in torch.tensor(x[:, :, a:a + HEARD]).split(64)]).numpy()


def report(p, y):
    a, top = p.argmax(1), p.max(1); right = a == y; sure = top >= .5; kin = (a // 12 == y // 12) & np.isin((a - y) % 12, (5, 7)) | (a // 12 != y // 12) & np.isin((a % 12 - y % 12) % 12, (3, 9)) & ((a % 12 - y % 12) % 12 == np.where(y < 12, 9, 3))
    print(f"{len(y)} tracks: right {right.mean():.3f}, another {kin.mean():.3f} are neighbours on the wheel; sure of {sure.mean():.2f} of them and then right {right[sure].mean():.3f}, right or a neighbour {(right | kin)[sure].mean():.3f}; major {right[y < 12].mean():.2f}, minor {right[y >= 12].mean():.2f}", flush=True)


def main(folder, labels, out):
    rows = [l.rstrip("\n").split("\t") for l in open(labels)]
    with ProcessPoolExecutor(3) as pool: x = np.stack(list(pool.map(read, [f"{folder}/{r[0]}.22050.raw" for r in rows], chunksize=16)))
    y = np.array([NAMES[r[1].split()[0]] + 12 * r[1].endswith("minor") for r in rows]); test = np.array([r[3] == "test" for r in rows]); known = {r[2] for r in rows if r[3] == "test"}
    train = ~test & np.array([r[2] not in known for r in rows]); print(train.sum(), "to learn from"); report(chances(fit(x[train], y[train]), x[test]), y[test])
    net = fit(x, y); numbers = lambda t: [round(float(v), 4) for v in t.detach().flatten()]; convs = []
    for conv, norm in zip(net.convs, net.norms):
        # The normalisation is a scale and a shift: it goes into the weights.
        k = norm.weight / torch.sqrt(norm.running_var + norm.eps); convs.append(dict(shape=list(conv.weight.shape), w=numbers(conv.weight * k[:, None, None, None]), b=numbers(conv.bias * k + norm.bias - norm.running_mean * k)))
    c = x[0][:, :10].astype(np.float64).round(3)
    with torch.no_grad(): p = net(torch.tensor(c[None]).float()).softmax(1)[0].tolist()
    json.dump(dict(convs=convs, fold=numbers(net.fold.weight), foldBias=numbers(net.fold.bias), ask=numbers(net.ask.weight), askBias=numbers(net.ask.bias), check=dict(sheet=c.tolist(), chances=p)), open(out, "w"), separators=(",", ":"))


if __name__ == "__main__":
    torch.set_num_threads(int(os.environ.get("OMP_NUM_THREADS", "2"))); main(*sys.argv[1:])

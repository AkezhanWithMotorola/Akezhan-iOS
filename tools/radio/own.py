"""Sounds between two pieces of radio, made out of nothing: python own.py OUT [DTMF.wav]. They belong to this repository, like the rest of it (GPL-3).

DTMF.wav is "DTMF sequence" of BigSoundBank (https://bigsoundbank.com, CC0). It is dialled four times as fast: every tone and every pause a quarter as long, at the same height."""
import sys, os, numpy as np, soundfile as sf; from scipy.signal import butter, sosfilt, fftconvolve
R = 44100; g = np.random.default_rng(26); T = lambda s: np.arange(int(s * R)) / R
def noise(s): return g.normal(0, 1, (int(s * R), 2))
def sweep(x, f):
    """A resonant filter whose place moves along f."""
    y = np.zeros_like(x); lo = np.zeros(2); ba = np.zeros(2); k = 2 * np.sin(np.pi * np.minimum(f, R / 6.5) / R)
    for i in range(len(x)): lo += k[i] * ba; hi = x[i] - lo - .55 * ba; ba += k[i] * hi; y[i] = ba
    return y
def room(x, s): i = noise(s) * np.exp(-T(s) * 6 / s)[:, None]; i /= np.sqrt((i ** 2).sum(0)); return np.stack([fftconvolve(np.pad(x[:, c], (0, len(i))), i[:, c])[:len(x) + len(i)] for c in (0, 1)], 1)
two = lambda x: np.stack([x, x], 1)
def riser(s, a, b): t = T(s) / s; f = a * (b / a) ** t; p = np.cumsum(f / 4) / R; saw = np.stack([sum((2 * ((p * d) % 1) - 1) for d in q) for q in ((1, 1.007, .5), (1.004, .993, .5))], 1); return (sweep(noise(s), f * 3) * .5 + sweep(saw, f * 4) * .35) * (t ** 2)[:, None] * (1 + .35 * np.sin(2 * np.pi * np.cumsum(2 + 14 * t ** 2) / R))[:, None]
def hit(low, s): t = T(s); boom = np.sin(2 * np.pi * np.cumsum(low + 130 * np.exp(-t * 28)) / R) * np.exp(-t * 3.2); crack = sosfilt(butter(2, (900, 9000), 'band', fs=R, output='sos'), noise(.09), 0) * np.exp(-T(.09) * 45)[:, None]; x = two(np.tanh(boom * 2.2) * .8); x[:len(crack)] += crack * .8; w = room(x, 2.2); w[:len(x)] = w[:len(x)] * .22 + x; return w
def whoosh(s, top): t = T(s); c = s * .45; e = np.where(t < c, (t / c) ** 3, np.exp(-(t - c) * 5)); pan = np.clip((t / s - .45) * 3, -1, 1); return sweep(noise(s), 250 + top * e) * e[:, None] * np.stack([1 - .6 * np.maximum(0, pan), 1 + .6 * np.minimum(0, pan)], 1)
def back(s): h = hit(52, .5); h = h[:int(s * R)][::-1]; return h * (np.linspace(0, 1, len(h)) ** 1.5)[:, None]
def glitch(seed, n):
    q = np.random.default_rng(seed); parts = []
    for _ in range(n):
        s = q.choice([.03, .045, .06, .09]); f = q.choice([220, 440, 660, 880, 1320, 1760]); t = T(s); x = np.sign(np.sin(2 * np.pi * f * t)) * .5 if q.random() < .5 else np.round(q.normal(0, .4, len(t)) * 4) / 4
        x = np.repeat(x[::q.integers(1, 12)], 12)[:len(t)]; x = np.pad(x, (0, len(t) - len(x))); l, r = q.random(2) * .7 + .3; parts.append(np.stack([x * l, x * r], 1)); parts.append(np.zeros((int(q.choice([0, .015, .03]) * R), 2)))
    return np.concatenate(parts)
def dial(path, times=4):
    x, r = sf.read(path, always_2d=True); x = x.mean(1); b = r // 200; e = np.abs(x[:len(x) // b * b]).reshape(-1, b).max(1) > np.abs(x).max() * .12; edges = np.flatnonzero(np.diff(np.r_[0, e.astype(int), 0])); out = []; last = None
    for a, z in edges.reshape(-1, 2) * b:
        if z - a < r * .02: continue
        if last is not None: out.append(np.zeros((a - last) // times))
        n = (z - a) // times; m = (a + z - n) // 2; t = x[m:m + n].copy(); k = int(r * .003); t[:k] *= np.linspace(0, 1, k); t[-k:] *= np.linspace(1, 0, k); out.append(t); last = z
    print(len(edges) // 2, 'tones,', round(len(x) / r, 2), '->', round(sum(map(len, out)) / r, 2), 's'); return two(np.concatenate(out)), r
def main(out, dtmf=None):
    os.makedirs(out, exist_ok=True)
    if dtmf: x, r = dial(dtmf); sf.write(f'{out}/DTMF.wav', x / np.abs(x).max() * .9, r)
    for name, x in {'Riser 1': riser(4, 180, 2200), 'Riser 2': riser(2.6, 260, 3000), 'Impact 1': hit(48, 1.2), 'Impact 2': hit(62, .9), 'Whoosh 1': whoosh(1.2, 5200), 'Whoosh 2': whoosh(1.7, 3400), 'Reverse 1': back(.9), 'Reverse 2': back(1.3),
                    'Noise Break 1': sweep(noise(.7), np.linspace(6000, 300, int(.7 * R))) * (1 - T(.7) / .7)[:, None] ** 2, 'Glitch 1': glitch(5, 9), 'Glitch 2': glitch(11, 12)}.items(): sf.write(f'{out}/{name}.wav', x / np.abs(x).max() * .9, R)
if __name__ == '__main__': main(*sys.argv[1:])

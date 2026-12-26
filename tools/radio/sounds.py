"""The sounds a jingle is made of, as the phone wants them: python sounds.py <assets/radio/sounds> <name of the index> <folder with wavs>...

What a sound is, is told by the name of its file: Riser, Reverse, Impact, Whoosh_Hit, Noise Break, Glitch / Stutter, Imaging, Bed. Every one is cut to what is heard of it and made equally loud,
and the index says where its strongest moment is: that is what the phone lays on the beat. For a bed the index also has its tempo, its first beat and its key.

`own` are the sounds which belong to this repository (own.py makes them); `pack` are sounds which a builder has bought or got elsewhere: they stay on the computer (.gitignore), and the app works without them."""
import sys, os, re, json, glob, numpy as np, soundfile as sf
KINDS = [('riser', 'riser'), ('reverse', 'reverse'), ('impact', 'hit'), ('whoosh', 'whoosh'), ('noise', 'noise'), ('glitch|stutter', 'glitch'), ('dtmf', 'dtmf'), ('bed', 'bed'), ('imaging|sfx', 'imaging')]
LONGEST = dict(riser=4.5, reverse=1.5, hit=4., whoosh=5., noise=2., glitch=1.1, dtmf=3., bed=45., imaging=3.); LOUD = dict(riser=.09, reverse=.12, hit=.16, whoosh=.13, noise=.11, glitch=.10, dtmf=.10, bed=.12, imaging=.12)

def tempo(y, r):
    """Tempo, first strong beat and key of a bed made by a machine: all beats have to fit."""
    import librosa; m = librosa.resample(y.mean(1), orig_sr=r, target_sr=22050); o = librosa.onset.onset_strength(y=m, sr=22050, hop_length=220); best = (-1,)
    for bpm in np.arange(84, 168, .25):
        q = 60 / bpm * 22050 / 220
        for a in np.arange(0, q, q / 24): z = np.interp(np.arange(a, len(o) - 1, q), np.arange(len(o)), o).mean(); best = max(best, (z, bpm, a * 220 / 22050))
    c = librosa.feature.chroma_cqt(y=librosa.effects.harmonic(m), sr=22050).mean(1); T = np.array([[6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88], [6.33, 2.68, 3.52, 5.38, 2.6, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17]])
    k = max((np.corrcoef(np.roll(T[i], j), c)[0, 1], j, i) for i in (0, 1) for j in range(12)); return best[1], best[2], k[1], bool(k[2])

def ready(path, kind):
    x, r = sf.read(path, always_2d=True); x = np.repeat(x, 2, 1) if x.shape[1] == 1 else x[:, :2]; b = r // 200; e = np.sqrt((x[:len(x) // b * b] ** 2).mean(1).reshape(-1, b).mean(1)); on = np.where(e > e.max() * .004)[0]; a, z = on[0] * b, (on[-1] + 1) * b; x = x[a:z]; e = e[on[0]:on[-1] + 1]
    smooth = np.convolve(e, np.ones(6) / 6, 'same')
    # a riser and what is played backwards are strongest where they end; anything else where it jumps up
    if kind in ('riser', 'reverse'): top = int(np.where(smooth > smooth.max() * .5)[0][-1])
    else: rise = np.maximum(0, e[1:] - np.convolve(e, np.ones(8) / 8)[:len(e) - 1]) if len(e) > 9 else e; top = int(np.argmax(rise)) + (1 if len(e) > 9 else 0)
    n = int(LONGEST[kind] * r); hit = top * b
    if len(x) > n: s = max(0, min(hit + int(.25 * r), len(x)) - n) if kind in ('riser', 'reverse') else max(0, hit - int(n * .45)); x = x[s:s + n]; hit -= s
    out = int(r * (.6 if len(x) >= n and kind not in ('riser', 'reverse') else .03)); x = x.copy(); x[-out:] *= (np.cos(np.linspace(0, np.pi, out)) * .5 + .5)[:, None]; x[:44] *= np.linspace(0, 1, 44)[:, None]
    v = x[np.abs(x).max(1) > .02]; w = r // 10; p = np.sqrt(np.convolve((x ** 2).mean(1), np.ones(w) / w, 'valid').max()); x = x * min(LOUD[kind] / np.sqrt((v ** 2).mean()), .5 / p, .92 / np.abs(x).max())
    return x, r, hit

if __name__ == '__main__':
    out, name, folders = sys.argv[1], sys.argv[2], sys.argv[3:]; os.makedirs(out, exist_ok=True); index = []
    for old in glob.glob(f'{out}/{name}-*.ogg'): os.remove(old)
    for path in sorted(p for f in folders for p in glob.glob(f + '/*.wav')):
        base = os.path.basename(path)[:-4]; kind = next((k for pattern, k in KINDS if re.search(pattern, base, re.I)), None)
        if not kind: print('What is', base, '?'); continue
        x, r, hit = ready(path, kind); file = f"{name}-{re.sub('[^a-z0-9]+', '-', base.lower()).strip('-')}.ogg"
        with sf.SoundFile(f'{out}/{file}', 'w', r, 2, format='OGG', subtype='VORBIS', compression_level=.6) as f:
            for i in range(0, len(x), 4096): f.write(x[i:i + 4096])
        entry = {'file': file, 'kind': kind, 'ms': round(len(x) * 1000 / r), 'hit': round(hit * 1000 / r)}
        if kind == 'bed': bpm, first, tonic, minor = tempo(x, r); entry |= {'bpm': float(bpm), 'first': round(first * 1000), 'tonic': int(tonic), 'minor': minor}
        index.append(entry); print(entry, os.path.getsize(f'{out}/{file}') // 1024, 'KB', flush=True)
    open(f'{out}/{name}.json', 'w').write('[\n' + ',\n'.join('  ' + json.dumps(e) for e in index) + '\n]\n')

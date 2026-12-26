"""Recorded voices as the app takes them: python clips.py <folder of words.py> <folder of rvc/names.py> <assets/radio>

The phrases, calls and greetings of the hosts, and the name of the station sung in every key. Silence is cut off (but not in front of a sung name: it begins on a beat), all are equally loud, and clips.json tells
the app what there is. None of them has any effect or music: the phone adds what fits the song."""
import sys, json, os, glob, re, numpy as np, soundfile as sf
from scipy.signal import butter, sosfilt
LOUD = {'words': -16.0, 'call': -16.0, 'greeting': -16.0, 'name': -16.0}

def loudness(x, rate):
    """About what ITU-R BS.1770 measures: without the lows, and only where something is heard."""
    y = sosfilt(butter(2, 90, 'high', fs=rate, output='sos'), x, axis=0); n = rate * 2 // 5
    p = np.array([(y[i:i + n] ** 2).mean(0).sum() for i in range(0, max(1, len(y) - n), n // 4)]); d = 10 * np.log10(p + 1e-12)
    d = d[d > d.max() - 20]; return 10 * np.log10((10 ** (d / 10)).mean())

def ready(path, kind):
    x, rate = sf.read(path, always_2d=True)
    e = np.array([np.abs(x[i:i + rate // 100]).max() for i in range(0, len(x), rate // 100)]); on = np.where(e > e.max() * .012)[0]
    if kind != 'name': x = x[max(0, on[0] - 1) * rate // 100:min(len(x), (on[-1] + 4) * rate // 100)]
    out = int(rate * .06)
    x[-out:] *= (np.cos(np.linspace(0, np.pi, out)) * .5 + .5)[:, None]; x[:rate // 200] *= np.linspace(0, 1, rate // 200)[:, None]
    x = x * 10 ** ((LOUD[kind] - loudness(x, rate)) / 20)
    # What is over the top is rounded, not cut.
    a = np.abs(x); top = .82; x = np.where(a > top, np.sign(x) * (top + (.97 - top) * np.tanh((a - top) / (.97 - top))), x)
    return x, rate

if __name__ == '__main__':
    words, names, out = sys.argv[1:4]; clips = []
    for old in glob.glob(out + '/*.ogg'): os.remove(old)
    chosen = [dict(c, path=f"{words}/{c['wav']}") for c in json.load(open(words + '/words.json'))]
    for path in sorted(glob.glob(names + '/name-*.wav'), key=lambda p: [int(n) for n in re.findall(r'\d+', os.path.basename(p))]):
        tonic, bpm = re.findall(r'\d+', os.path.basename(path)); chosen.append({'path': path, 'file': f'name-{tonic}-{bpm}', 'kind': 'name', 'text': 'Радио Акежана', 'tonic': int(tonic), 'bpm': int(bpm), 'first': 250})
    for c in chosen:
        x, rate = ready(c['path'], c['kind']); path = f"{out}/{c['file']}.ogg"
        with sf.SoundFile(path, 'w', rate, x.shape[1], format='OGG', subtype='VORBIS', compression_level=.5) as f:
            for i in range(0, len(x), 4096): f.write(x[i:i + 4096])
        clips.append({'file': c['file'] + '.ogg', 'ms': round(len(x) * 1000 / rate), 'kind': c['kind']} | {k: c[k] for k in ('host', 'say', 'text', 'tonic', 'bpm', 'first') if k in c})
    open(out + '/clips.json', 'w').write('[\n' + ',\n'.join('  ' + json.dumps(c, ensure_ascii=False) for c in clips) + '\n]\n')
    print(len(clips), 'clips,', sum(os.path.getsize(p) for p in glob.glob(out + '/*.ogg')) // 1024, 'KB')

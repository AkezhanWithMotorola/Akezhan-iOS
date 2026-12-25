"""Jingles and recorded words as the app takes them: python clips.py <chosen.json> <folder with the wavs> <assets/radio>

chosen.json is a list of {"wav", "file", "kind", "host", "text"}. Silence is cut off, the end fades out, all are equally loud, and clips.json tells the app what there is."""
import sys, json, os, glob, numpy as np, soundfile as sf
from scipy.signal import butter, sosfilt
LOUD = {'open': -15.0, 'ident': -15.0, 'sweep': -17.0, 'words': -16.0}

def loudness(x, rate):
    """About what ITU-R BS.1770 measures: without the lows, and only where something is heard."""
    y = sosfilt(butter(2, 90, 'high', fs=rate, output='sos'), x, axis=0); n = rate * 2 // 5
    p = np.array([(y[i:i + n] ** 2).mean(0).sum() for i in range(0, max(1, len(y) - n), n // 4)]); d = 10 * np.log10(p + 1e-12)
    d = d[d > d.max() - 20]; return 10 * np.log10((10 ** (d / 10)).mean())

def ready(path, kind):
    x, rate = sf.read(path, always_2d=True)
    e = np.array([np.abs(x[i:i + rate // 100]).max() for i in range(0, len(x), rate // 100)]); on = np.where(e > e.max() * .012)[0]
    x = x[max(0, on[0] - 1) * rate // 100:min(len(x), (on[-1] + 4) * rate // 100)]
    # A jingle whose music goes on is led out; one which ends by itself is only kept from clicking.
    tail = np.sqrt((x[-rate // 5:] ** 2).mean()) > .1 * np.sqrt((x ** 2).mean()); out = int(rate * (.05 if not tail else 1.1 if kind != 'words' else .08))
    x[-out:] *= (np.cos(np.linspace(0, np.pi, out)) * .5 + .5)[:, None]; x[:rate // 200] *= np.linspace(0, 1, rate // 200)[:, None]
    x = x * 10 ** ((LOUD[kind] - loudness(x, rate)) / 20)
    # What is over the top is rounded, not cut.
    a = np.abs(x); top = .82; x = np.where(a > top, np.sign(x) * (top + (.97 - top) * np.tanh((a - top) / (.97 - top))), x)
    return x, rate

if __name__ == '__main__':
    chosen, wavs, out = json.load(open(sys.argv[1])), sys.argv[2], sys.argv[3]; clips = []
    for old in glob.glob(out + '/*.ogg'): os.remove(old)
    for c in chosen:
        x, rate = ready(f"{wavs}/{c['wav']}", c['kind']); path = f"{out}/{c['file']}.ogg"
        with sf.SoundFile(path, 'w', rate, x.shape[1], format='OGG', subtype='VORBIS', compression_level=.5) as f:
            for i in range(0, len(x), 4096): f.write(x[i:i + 4096])
        clips.append({'file': c['file'] + '.ogg', 'ms': round(len(x) * 1000 / rate), 'kind': c['kind']} | {k: c[k] for k in ('host', 'text') if k in c})
        print(clips[-1]['file'], clips[-1]['ms'], os.path.getsize(path) // 1024, 'KB', round(loudness(sf.read(path, always_2d=True)[0], rate), 1), 'dB')
    open(out + '/clips.json', 'w').write('[\n' + ',\n'.join('  ' + json.dumps(c, ensure_ascii=False) for c in clips) + '\n]\n')

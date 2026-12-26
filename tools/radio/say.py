"""The hosts on a computer, with the files of the app: python say.py <assets/radio> <out.wav> 0|1 "Текст с удар+ением или без"

The same as RadioSpeech.kt and RadioVoice.kt do."""
import sys, re, numpy as np, onnxruntime as ort
VOWELS = 'аеёиоуыэюя'; LETTERS = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя-abcdefghijklmnopqrstuvwxyz'"; LONG = 24
NAMES = {n[0]: n[1:] for n in ("аˈɑ бbˈɛ вvˈɛ гɡˈɛ дdˈɛ еˈje ёˈjo жʒˈɛ зzˈɛ иˈi йˈi кkˈɑ лˈɛl мˈɛm нˈɛn оˈo пpˈɛ рˈɛr сˈɛs тtˈɛ уˈu фˈɛf хxˈɑ цʦˈɛ чʧˈe шʃˈɑ щɕːˈɑ ыˈy эˈɛ юˈju яˈjɑ "
    "aˈɛj bbʲˈi csʲˈi ddʲˈi eˈi fˈɛf gʤˈi hˈɛjʧ iˈɑj jʤˈɛj kkˈɛj lˈɛl mˈɛm nˈɛn oˈou ppʲˈi qkʲˈju rˈɑr sˈɛs ttʲˈi uˈju vvʲˈi wdˈɑblju xˈɛks yuˈɑj zzˈɛt").split()}

def session(path, threads=0):
    o = ort.SessionOptions(); o.intra_op_num_threads = threads; return ort.InferenceSession(path, o)

class Speech:
    def __init__(s, folder):
        s.net = session(folder + '/speech.onnx', 1); s.kinds = s.net.get_modelmeta().custom_metadata_map['sounds'].split('|')
        s.list = dict(l.split('\t') for l in open(folder + '/words.txt', encoding='utf-8').read().split('\n') if l)

    def run(s, words, what):
        n = min(LONG, max(len(w.replace('+', '')) for w in words)); x = np.zeros((len(words), n), 'i8'); k = x.copy()
        for i, w in enumerate(words):
            at = 0
            for c in w:
                if at >= n: break
                if c == '+': k[i, at] = 1
                else: x[i, at] = LETTERS.index(c) + 1; at += 1
        return s.net.run([what], {'letters': x, 'stress_in': k})[0]

    def stress(s, w):
        """The word with a "+" before its stressed vowel, by the network alone."""
        a = s.run([w], 'stress')[0]; at, yo = max(((i, y) for i in range(min(len(w), LONG)) for y in (0, 1) if w[i] in VOWELS and (not y or w[i] in 'её')), key=lambda q: a[q])
        return w[:at] + '+' + ('ё' if yo else w[at]) + w[at + 1:]

    def spelled(s, w):
        n = [NAMES[c] for c in w if c in NAMES]; return ''.join(x.replace('ˈ', '') for x in n[:-1]) + ''.join(n[-1:])

    def word(s, w):
        bare = w.replace('+', ''); vowels = sum(c in VOWELS for c in bare)
        if re.search('[a-z]', bare):
            if bare in s.list: return s.list[bare]
            if len(bare) <= 4 and not re.search('[aeiouy]', bare): return s.spelled(bare)
            m = bare
        elif re.search(rf'\+[{VOWELS}]', w): m = w
        elif '=' + bare in s.list: return s.list['=' + bare]
        elif not vowels: return s.spelled(bare) if 2 <= len(bare) <= 5 else ''
        elif 'ё' in bare: m = bare.replace('ё', '+ё', 1)
        elif vowels == 1: m = re.sub(f'[{VOWELS}]', r'+\g<0>', bare)
        elif bare in s.list: p = s.list[bare]; i = int(p.rstrip('ё')); m = bare[:i] + '+' + ('ё' if 'ё' in p else bare[i]) + bare[i + 1:]
        else: m = s.stress(bare)
        if '=' + m in s.list: return s.list['=' + m]
        a = s.run([m], 'sound')[0]; return ''.join(s.kinds[j] for j in a[:len(m.replace('+', ''))].argmax(-1))

    def write(s, text):
        parts = re.findall("[а-яёa-z'+-]*[а-яёa-z][а-яёa-z'+-]*|[^а-яёa-z]", re.sub(' [—–-]+ ', ' — ', text.lower().replace('’', "'"))); tokens = []
        for p in parts:
            if '-' in p and (len(p) > LONG or re.search('[a-z]', p)):
                for q in p.split('-'): tokens += [' ', q] if q else []
            else: tokens.append(p.strip("-'"))
        letter = lambda t: re.search('[а-яёa-z]', t); out = ''
        for i, t in enumerate(tokens):
            if t == 'в': out += 'f' if next((u for u in tokens[i + 1:] if letter(u)), '').lstrip('+')[:1] in tuple('кпстфхцчшщ') else 'v'
            elif letter(t): out += s.word(t)
            else: out += {'«': '“', '“': '“', '»': '”', '”': '”', '"': ''}.get(t, t if t in tuple(' .,!?;:…—()') else ' ')
        return re.sub(r' (?=[.,!?;:…”)])', '', re.sub(' +', ' ', out)).strip()

class Voice:
    def __init__(s, folder, threads=0): s.net = session(folder + '/voice.onnx', threads); s.letters = s.net.get_modelmeta().custom_metadata_map['letters']
    def say(s, sounds, host): return s.net.run(['waveform'], {'input_ids': np.array([[0] + [s.letters.index(c) for c in sounds if s.letters.find(c) > 0][:500] + [0]]), 'host': np.array([host])})[0]

if __name__ == '__main__':
    import soundfile as sf
    sounds = Speech(sys.argv[1]).write(sys.argv[4]); print(sounds); sf.write(sys.argv[2], Voice(sys.argv[1]).say(sounds, int(sys.argv[3])), 24000)

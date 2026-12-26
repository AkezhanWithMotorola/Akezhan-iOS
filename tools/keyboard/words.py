"""The words which the keyboard suggests: the most common ones of each language, best first. From the lists of wordfreq (pip download wordfreq; data under CC BY-SA 4.0).

    python3 -I tools/keyboard/words.py <folder wordfreq/data>
"""
import gzip, os, re, sys
import msgpack

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../app/src/main/assets/keyboard'); os.makedirs(OUT, exist_ok=True)
LETTERS = {'ru': 'а-яё', 'en': "a-z'", 'uk': "а-щьюяіїєґ'", 'de': 'a-zäöüß', 'pl': 'a-ząćęłńóśźż'}
RUDE = re.compile(r"fuck|shit|bitch|nigg|cunt|pussy|dick|cock$|porn|хуй|хуе|хуя|пизд|еба|ебл|ёб|бля|мудак|сука|суки|шлюх|kurw|pierdol|chuj|jeba|fotze|schei[sß]|fick|arsch|хер|порн|секс|sex|slut|whore|rape|nazi|faggot")
for lang, letters in LETTERS.items():
    name = next(f for f in (f'large_{lang}.msgpack.gz', f'small_{lang}.msgpack.gz') if os.path.exists(os.path.join(sys.argv[1], f)))
    # A header, then one list of words for every hundredth of a decibel of rarity.
    steps = msgpack.load(gzip.open(os.path.join(sys.argv[1], name)), raw=False)[1:]
    word = re.compile(f'[{letters}]+'); words = [w for step in steps for w in step if word.fullmatch(w) and not RUDE.search(w) and (len(w) > 2 or len(w) == 2 and "'" not in w or w in ('i', 'a', 'я', 'и', 'в', 'с', 'у', 'о', 'к', 'а', 'є', 'і', 'з', 'w', 'z', 'o'))][:9000]
    if lang == 'en': words = [{'i': 'I', "i'm": "I'm", "i'll": "I'll", "i've": "I've", "i'd": "I'd"}.get(w, w) for w in words]
    open(os.path.join(OUT, lang + '.txt'), 'w').write('\n'.join(words)); print(lang, name, len(words), words[:12])

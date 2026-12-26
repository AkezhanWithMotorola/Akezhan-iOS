"""Phrases of the station which never change, in the voices of the two hosts: python words.py <assets/radio> <out>

They are for phones without memory for voice.onnx, for a moment of rest from names and numbers, and for the jingles which the phone builds itself: there the calls and greetings
get their effects. Writes words.json, the entries for clips.py."""
import sys, os, re, json, numpy as np, soundfile as sf
from scipy.signal import lfilter
from say import Speech, Voice

WORDS = {
    'ALIYA': ["Ты сл+ушаешь Р+адио Акеж+ана. Здесь только твоя м+узыка.", "Оставайся с н+ами. Дальше будет ещё л+учше.", "Сделай погр+омче. Сейч+ас ст+анет интер+есно!", "Один трек перетек+ает в друг+ой. Так и зад+умано.", "Р+адио Акеж+ана. Играет т+о, что л+юбишь т+ы.",
              "Это Ал+ия. И у нас сн+ова хор+ошая м+узыка.", "Никаких п+ауз. Просто закр+ой глаз+а и сл+ушай.", "Эй, не гр+усти! Сл+ушай, как+ой сейч+ас будет б+ит.", "Р+адио Акеж+ана. М+ы не спим, пока ты не сп+ишь."],
    'TIMUR': ["Р+адио Акеж+ана. Меньше сл+ов, б+ольше м+узыки.", "Тим+ур в эф+ире. Держ+им т+емп!", "Не переключ+ай. Дальше будет ж+арко!", "Это Р+адио Акеж+ана. Тво+я л+ичная волн+а.", "Без рекл+амы и без остан+овок. Поех+али д+альше!",
              "Хор+ошая м+узыка не зак+анчивается. Он+а просто мен+яет р+итм.", "Эту п+есню можно слушать бескон+ечно. Но сл+едующая не х+уже.", "Р+адио Акеж+ана. Гр+омкость впр+аво, пробл+емы вл+ево.", "На св+язи Тим+ур. Пристегн+ись, сейч+ас будет б+ас."]}
CALLS = {'next': "Зэ н+экст!", 'following': "Следующая п+есня!", 'later': "Дальше в эф+ире!", 'desk': "Стол зак+азов!", 'soon': "Скоро в эф+ире!", 'station': "Р+адио Акеж+ана!", 'only': "Только твоя м+узыка!",
         'stay': "Остав+айся с н+ами!", 'hit': "Твой л+ичный хит!", 'new': "Новинка в эф+ире!"}
SHOWN = {'next': "The next!"}
GREETINGS = {
    'ALIYA': {'morning': "Доброе +утро! В эф+ире Р+адио Акеж+ана, с тоб+ой Ал+ия. Просып+аемся под твою м+узыку!", 'day': "Добрый день! Это Р+адио Акеж+ана, у микроф+она Ал+ия. Включ+аю твою м+узыку.",
              'evening': "Добрый в+ечер! В эф+ире Р+адио Акеж+ана, с тоб+ой Ал+ия. Устр+аивайся поуд+обнее, мы начин+аем.", 'night': "Доброй н+очи! Это Р+адио Акеж+ана, и с тоб+ой Ал+ия. Кто не сп+ит, тот сл+ушает м+узыку."},
    'TIMUR': {'morning': "Доброе +утро! Тим+ур в эф+ире, и это Р+адио Акеж+ана. Включ+аем, просып+аемся, поех+али!", 'day': "Прив+ет! С тоб+ой Тим+ур, это Р+адио Акеж+ана. Никаких пом+ех, только твоя м+узыка.",
              'evening': "Добрый в+ечер! Р+адио Акеж+ана, у микроф+она Тим+ур. Сделай погр+омче, мы начин+аем.", 'night': "Доброй н+очи! На св+язи Тим+ур и Р+адио Акеж+ана. Не сп+им, сл+ушаем м+узыку."}}
AIR = {'ALIYA': 7.0, 'TIMUR': 3.0}   # as in RadioWords.kt

def bright(x, db, rate, hz=5500):
    g = 10 ** (db / 40); w = 2 * np.pi * hz / rate; c = np.cos(w); b = 2 * np.sqrt(g) * np.sin(w) / 1.414; n = (g + 1) - (g - 1) * c + b
    return lfilter([g * ((g + 1) + (g - 1) * c + b) / n, -2 * g * ((g - 1) + (g + 1) * c) / n, g * ((g + 1) + (g - 1) * c - b) / n], [1, 2 * ((g - 1) - (g + 1) * c) / n, ((g + 1) - (g - 1) * c - b) / n], x)

if __name__ == '__main__':
    folder, out = sys.argv[1:3]; os.makedirs(out, exist_ok=True); speech, voice = Speech(folder), Voice(folder); entries = []
    for number, host in enumerate(WORDS):
        for name, kind, say, line in [(f'{i}', 'words', None, l) for i, l in enumerate(WORDS[host])] + [(k, 'call', k, l) for k, l in CALLS.items()] + [(k, 'greeting', k, l) for k, l in GREETINGS[host].items()]:
            x = bright(voice.say(speech.write(line), number), AIR[host], 24000); sf.write(f'{out}/{host}-{name}.wav', x / np.abs(x).max() * .8, 24000)
            entries.append({'wav': f'{host}-{name}.wav', 'file': f'{host.lower()}-{name}', 'kind': kind, 'host': host} | ({'say': say} if say else {}) | {'text': SHOWN.get(say, line.replace('+', ''))}); print(entries[-1]['file'], round(len(x) / 24000, 2), flush=True)
    json.dump(entries, open(f'{out}/words.json', 'w'), ensure_ascii=False, indent=1)

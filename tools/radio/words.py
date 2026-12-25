"""Phrases of the station which never change, in the voices of the two hosts: python words.py <assets/radio> <out>

They are for phones without memory for voice.onnx, and for a moment of rest from names and numbers. Prints the entries for chosen.json."""
import sys, os, re, json, numpy as np, soundfile as sf
from scipy.signal import lfilter
from say import Speech, Voice

WORDS = {
    'ALIYA': ["Ты сл+ушаешь Р+адио Акеж+ана. Здесь только твоя м+узыка.", "Оставайся с н+ами. Дальше будет ещё л+учше.", "Сделай погр+омче. Сейч+ас ст+анет интер+есно!", "Один трек перетек+ает в друг+ой. Так и зад+умано.", "Р+адио Акеж+ана. Играет т+о, что л+юбишь т+ы.",
              "Это Ал+ия. И у нас сн+ова хор+ошая м+узыка.", "Никаких п+ауз. Просто закр+ой глаз+а и сл+ушай.", "Эй, не гр+усти! Сл+ушай, как+ой сейч+ас будет б+ит.", "Р+адио Акеж+ана. М+ы не спим, пока ты не сп+ишь."],
    'TIMUR': ["Р+адио Акеж+ана. Меньше сл+ов, б+ольше м+узыки.", "Тим+ур в эф+ире. Держ+им т+емп!", "Не переключ+ай. Дальше будет ж+арко!", "Это Р+адио Акеж+ана. Тво+я л+ичная волн+а.", "Без рекл+амы и без остан+овок. Поех+али д+альше!",
              "Хор+ошая м+узыка не зак+анчивается. Он+а просто мен+яет р+итм.", "Эту п+есню можно слушать бескон+ечно. Но сл+едующая не х+уже.", "Р+адио Акеж+ана. Гр+омкость впр+аво, пробл+емы вл+ево.", "На св+язи Тим+ур. Пристегн+ись, сейч+ас будет б+ас."]}
AIR = {'ALIYA': 7.0, 'TIMUR': 3.0}   # as in RadioWords.kt

def bright(x, db, rate, hz=5500):
    g = 10 ** (db / 40); w = 2 * np.pi * hz / rate; c = np.cos(w); b = 2 * np.sqrt(g) * np.sin(w) / 1.414; n = (g + 1) - (g - 1) * c + b
    return lfilter([g * ((g + 1) + (g - 1) * c + b) / n, -2 * g * ((g - 1) + (g + 1) * c) / n, g * ((g + 1) + (g - 1) * c - b) / n], [1, 2 * ((g - 1) - (g + 1) * c) / n, ((g + 1) - (g - 1) * c - b) / n], x)

if __name__ == '__main__':
    folder, out = sys.argv[1:3]; os.makedirs(out, exist_ok=True); speech, voice = Speech(folder), Voice(folder)
    for number, (host, lines) in enumerate(WORDS.items()):
        for i, line in enumerate(lines):
            x = bright(voice.say(speech.write(line), number), AIR[host], 24000); sf.write(f'{out}/{host}-{i}.wav', x / np.abs(x).max() * .8, 24000)
            print('  ' + json.dumps({'wav': f'{host}-{i}.wav', 'file': f'{host.lower()}-{i}', 'kind': 'words', 'host': host, 'text': line.replace('+', '')}, ensure_ascii=False) + ',', flush=True)

# Lyrics word by word

BetterLyrics knows the time of every word for many songs. For the others there are only times of lines, or only the text. When "Lyrics word by word" is
switched on, the app finds the words by itself, on the phone (`service/LyricTimer.kt`):

1. The song is listened to as a whole, without playing it.
2. [Open-Unmix](https://huggingface.co/MixDirective/open-unmix-umxhq-vocals-onnx) takes the voice out of the music.
3. The [aligner of Tune Studio](https://huggingface.co/tuneperfect/tunestudio-aligner), MMS of Meta taught to hear singing, says how likely every letter is every 20 ms.
   It knows Latin letters only, so Russian and Kazakh are written with them the way uroman does; other scripts by the tables of Android 10 and newer.
4. The words are laid over that in the likeliest way. When there are times of lines, a word is looked for within 1.2 s of its line. Text which does not fit what is sung
   is not used.

## Results

Ten songs of [JamendoLyrics](https://github.com/f90/jamendolyrics) in English, Spanish, German and French, 3 to 4.5 minutes each; people wrote down when every word begins.

| the first sound of a word is found | within 0.1 s | within 0.3 s | within 1 s | median error |
|---|---|---|---|---|
| from the text alone | 0.86 | 0.95 | 0.97 | 0.03 s |
| with times of lines (off by 0.3 s or so) | 0.87 | 0.96 | 0.98 | 0.03 s |

The worst of the ten is at 0.59, the others at 0.96 and more. There are no songs in Russian or Kazakh with such times, so nobody has measured those.

`boundary.onnx`, the second network of Tune Studio, moves the words to the beginnings of syllables. Here it made nothing better (0.82 within 0.1 s), so the app does without it.

## The files

The aligner has 1.26 GB. `shrink.py` makes 356 MB of it, which costs little: on four of the songs 0.88 of the words
are within 0.3 s, and 0.90 with the whole file. Weights of 4 bits would be smaller still (241 MB), but three times slower.

```
python -m venv v && v/bin/pip install onnx onnxruntime
curl -fsSLO https://huggingface.co/tuneperfect/tunestudio-aligner/resolve/main/aligner.onnx
v/bin/python shrink.py aligner.onnx aligner-int8.onnx
```

Its size and SHA-256 are in `data/LyricWords.kt`; the app takes nothing else for it.

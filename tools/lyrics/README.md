# Lyrics word by word

BetterLyrics knows the time of every word for many songs. For the others there are only times of lines, or only the text. When "Lyrics word by word" is
switched on, the app finds the words by itself, on the phone (`service/LyricTimer.kt`):

1. The song is listened to as a whole, without playing it.
2. [UVR-MDX-NET Inst 1](https://huggingface.co/Politrees/UVR_resources/blob/495f5b4625eb092fe1fbe336f0b67c847566e52e/MDXNet_models/UVR-MDX-NET-Inst_1.onnx) knows the music
   without the voice; the song without that music is the voice. Its file asks for 256 frames at once, the app changes that to 128 and saves half of the memory; the voice is the
   same to 28 dB.
3. The [aligner of Tune Studio](https://huggingface.co/tuneperfect/tunestudio-aligner), MMS of Meta taught to hear singing, says how likely every letter is every 20 ms.
   It knows Latin letters only, so Russian and Kazakh are written with them the way uroman does; other scripts by the tables of Android 10 and newer.
4. The words are laid over that in the likeliest way. When there are times of lines, a word is looked for within 1.2 s of its line. Text which does not fit what is sung
   is not used.

## Without the large networks

Most sources only know when a line begins, and often a whole file is late or early by up to a second. So the highlighting was not where the singer was. `letters.onnx` lies in the app, 3.7 MB, and does for every song with such
times what the large ones do only when they are switched on:

1. It hears the letters in the music itself; no voice is taken out before. It gets the same spectrogram as AutoMix.
2. The lines are laid with 2.6 s of freedom, and the middle of all the differences is by how much the whole file is wrong.
3. With that corrected every word is looked for within 0.9 s of its line. When what is heard does not fit, the times stay as they were.

It is a pupil of the large aligner (`letters.py`): ten blocks of ConvNeXt along the time with 192 channels learned from 386 songs of the Free Music Archive and 700 pieces of Russian LibriSpeech to say what the large one says.

The ten songs of the table below, with the times of the lines spoiled the way LRC files are (all late or early by up to 0.9 s, and each by 0.3 s or so more), in the code of the app:

| the first sound of a word is found | within 0.1 s | within 0.3 s | within 1 s | median error |
|---|---|---|---|---|
| words spread over their line, as before | 0.12 | 0.33 | 0.87 | 0.46 s |
| with `letters.onnx` | 0.52 | 0.73 | 0.93 | 0.09 s |

Every one of the ten got better at the median; in some a few words land further off than before. The settings were chosen on the same songs, so others may do a little worse. Words of another
song were refused in 106 of 110 cases. The only song in Russian is a clip of 36 s, whose times come from the large aligner and not from people: 0.94 s before, 0.62 s after, so Russian is better but
not exact; the large networks do that better. One song takes about a second on a server.

It works for files on the phone, and for streams on networks which are not metered.

## Results of the large ones

Ten songs of [JamendoLyrics](https://github.com/f90/jamendolyrics) in English, Spanish, German and French, 3 to 4.5 minutes each; people wrote down when every word begins.

| the first sound of a word is found | within 0.1 s | within 0.3 s | within 1 s | median error |
|---|---|---|---|---|
| from the text alone | 0.89 | 0.96 | 0.98 | 0.03 s |
| with times of lines (off by 0.3 s or so) | 0.89 | 0.97 | 0.99 | 0.03 s |
| from the text alone, voice by Open-Unmix (2.0 and 2.1) | 0.86 | 0.95 | 0.97 | 0.03 s |
| with times of lines, voice by Open-Unmix | 0.87 | 0.96 | 0.98 | 0.03 s |

The worst of the ten is at 0.71 from the text alone, the others at 0.94 and more. There are no songs in Russian or Kazakh with such times, so nobody has measured those.

It costs time: on two cores of a server UVR needs 0.6 to 1 s for a second of music, Open-Unmix 0.02 s. So a phone may need as long as the song or longer, once for every
song; the app goes on with a song it has begun when the next one plays, and keeps the times.

`boundary.onnx`, the second network of Tune Studio, moves the words to the beginnings of syllables. Here it made nothing better (0.82 within 0.1 s), so the app does without it.

## The files

The aligner has 1.26 GB. `shrink.py` makes 356 MB of it, which costs little: on four of the songs 0.88 of the words
are within 0.3 s, and 0.90 with the whole file. Weights of 4 bits would be smaller still (241 MB), but three times slower.

```
python -m venv v && v/bin/pip install onnx onnxruntime
curl -fsSLO https://huggingface.co/tuneperfect/tunestudio-aligner/resolve/main/aligner.onnx
v/bin/python shrink.py aligner.onnx aligner-int8.onnx
```

It is at https://huggingface.co/Tyare/akehook-lyrics. Its size and SHA-256 are in `data/LyricWords.kt`; the app takes nothing else for it.

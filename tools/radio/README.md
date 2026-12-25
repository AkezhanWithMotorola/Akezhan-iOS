# Радио Акежана

The station of AkeHook: the songs of the listener, mixed by AutoMix, with two hosts and jingles. Everything which is heard is made on the phone or lies in the app; no server.

| part | made by | in the app |
|---|---|---|
| hosts | [Kokoro in Russian by zaakirio](https://huggingface.co/zaakirio/kokoro-ru): `sveta` is Алия, `dima` is Тимур (`export.py`) | `voice.onnx`, 84 MB |
| how a word is said: the stress, and every sound | a small network taught here (`speech/`) and a list of what it does not know by itself | `speech.onnx`, 3 MB; `words.txt`, 1.3 MB |
| phrases of the station which never change | the same two voices (`words.py`) | recordings |
| music of the jingles | [ACE-Step v1 3.5B](https://github.com/ace-step/ACE-Step), taught here what jingles are like (`lora.py`, `jingles.py`, `jingles.json`); 36 made, the best kept | recordings |
| the name of the station, sung in them | Алия: Kokoro on the notes, then [RVC](https://github.com/RVC-Project/Retrieval-based-Voice-Conversion-WebUI) v2 taught her voice (`rvc/`) | recordings |
| keeping recordings of talk out of the music | [YAMNet](https://huggingface.co/jafet21/yamnetonnx) | `yamnet.onnx`, 4 MB |
| speaking where nobody sings | the voice head of [mixingbyakezhan](../automix), a pupil of HT-Demucs and Silero VAD | is there already |

`small.py` turns the weights of a network into whole numbers of 8 bits: 330 → 84 MB for the hosts and 16 → 4 MB for YAMNet. `clips.py` cuts the recordings, makes
them equally loud and writes `clips.json`.

## Stresses

Russian writing does not show which vowel is stressed, and a wrong one is what makes a synthetic host sound foreign. On a computer kokoro-ru asks eSpeak NG and a network of 700 MB; neither fits here, so
`speech/` teaches a pupil of 0.8 million numbers (two layers of GRU, 12 minutes on four cores):

1. `pairs.py` lets eSpeak NG say 360000 words of the stress dictionary of [ruaccent](https://huggingface.co/ruaccent/accentuator), and `prepare.py` lays every sound to its letter; English words come from CMUdict.
2. `teach.py` learns both at once: where the stress is, and what every letter becomes. Every fortieth family of words (the same first five letters) is kept aside: there it stresses 91 % rightly (85 % of the often used words, which have more exceptions) and says
   98.8 % of the Russian words exactly as eSpeak NG does when the stress is given; English ones 57 %.
3. `lists.py` asks it about the 300000 most used words and writes those it gets wrong into `words.txt`, together with `names.txt` (names of artists as a Russian host says them) and `stress.txt` (words with
   two possible stresses, chosen by hand for what a radio says). So what is in the dictionaries is always right, and the network is on its own only with new words.

`say.py` does on a computer exactly what the app does: `python say.py <assets/radio> out.wav 0 "Доброе утро! В эфире Радио Акежана."` A "+" before a vowel stresses it.

## Jingles

1. **What a jingle is like.** `lora.py` taught ACE-Step on 21 pieces of 5 to 12 s out of a demo of a jingle studio, three more kept aside: rank 32, 400 steps, 90 minutes on four cores. The error on the ones kept
   aside fell from 0.0685 to 0.0517. With the same words and the same seeds the sound came nearer to that of the demo (4.4, 3.8, 2.5 → 2.8, 2.1, 1.2, where 1 is as near as its own pieces are to each other).
   **The demo, the pieces and what was learned from them belong to nobody here and are not in this repository.** Nobody who sings in the demo was copied.
2. **Not a copy.** Every jingle was compared with the whole demo by harmony and melody, in all keys. The ones in the app reach 0.55 to 0.68; jingles made before the lesson, which cannot know the demo, 0.54 to 0.68.
   Beds over 0.75 were thrown away.
3. **The name.** ACE-Step sings it unclearly («Радио акиша»). So the station has a tune of its own, seven notes of a pentatonic scale which fit major and minor. `rvc/logo.py` finds the beat, the bar and the key of a bed,
   lets Kokoro hold the syllables on the notes, and RVC sings it as Алия with a choir of herself. RVC softens consonants («к» becomes «т»), so those stay from Kokoro.
   RVC learned from 200 sentences (872 s) which Kokoro said in her voice at several heights: 400 steps, 30 minutes; the error on sentences kept aside fell from 1.005 to 0.364.

`RADIO_WORK`, `RVC_REPO`, `DEMUCS` and `BEAT` tell the scripts of `rvc/` where everything lies: `voice.py`, `prep.py`, `learn.py`, then `bed.py` and `logo.py`.

## Why not...

* **F5-TTS on the phone** ([F5-TTS-ONNX](https://github.com/DakeQQ/F5-TTS-ONNX)). The ready network speaks no Russian, weighs 1.3 GB, and its weights are not for commercial use. A sentence takes
  the processor of a server 50 s. So a Russian one with a free licence recorded the phrases here.
* **[pyannote segmentation 3.0](https://huggingface.co/pyannote/segmentation-3.0) for "does someone sing?"** Asked about 30 songs of artists which the voice head never heard, judged by HT-Demucs:
  area under the curve 0.82, the voice head 0.95, both together 0.95. It knows conversations, not songs. It checked the recorded phrases instead: one voice, nothing cut off.
* **HT-Demucs on the phone.** 316 MB; what it knows about singing is in the voice head already, which is a part of the 12 MB AutoMix listens with.

## Checked

* YAMNet: all of 73 recordings of speech were called talk; of 150 songs 5 were at one place. The radio asks at two places, 20 s and 70 s into the song.
* The hosts say the phrases of the station so that Whisper small writes them down right, but for the name of the station: it hears «Акижана». English names have a slight accent, as a Russian host has.
* The voice with weights of 8 bits is written down by Whisper the same as the full one. 5.6 s of speech take 2.2 to 2.8 s on two threads of a server and about 300 MB of memory: phones without that hear the recordings.

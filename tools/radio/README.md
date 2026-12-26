# Радио Акежана

The station of AkeHook: the songs of the listener, mixed by AutoMix, with two hosts, jingles, samplers and a request desk. Everything which is heard is made on the phone or lies in the app; no server.

No jingle lies in the app as a whole any more. A ready one has a tempo and a key of its own, and between two songs with others it sounds wrong. So the app has single things (the name of the station, sung
without any music in all twelve keys; calls and greetings of the hosts; risers, hits, whooshes; a dialled number) and `RadioMaker.kt` puts them together for the very songs they stand between.

| part | made by | in the app |
|---|---|---|
| hosts | [Kokoro in Russian by zaakirio](https://huggingface.co/zaakirio/kokoro-ru): `sveta` is Алия, `dima` is Тимур (`export.py`) | `voice.onnx`, 84 MB |
| how a word is said: the stress, and every sound | a small network taught here (`speech/`) and a list of what it does not know by itself | `speech.onnx`, 3 MB; `words.txt`, 1.3 MB |
| phrases of the station which never change | the same two voices (`words.py`) | recordings |
| the name of the station, sung | Алия: Kokoro on the notes, then [RVC](https://github.com/RVC-Project/Retrieval-based-Voice-Conversion-WebUI) v2 taught her voice (`rvc/names.py`): 12 keys, for slow and for quick songs | recordings |
| beds to speak over, when the song itself has no bars without a voice | [ACE-Step v1 3.5B](https://github.com/ace-step/ACE-Step), taught here what jingles are like (`lora.py`, `jingles.py`, `jingles.json`) | recordings |
| risers, hits, whooshes, the dialled number | `own.py`: made of noise and tones; the number is dialled four times as fast as a phone does it | recordings |
| which effect a voice gets: room, hall, echo, delay on the beat, telephone, doubling, stutter ... | a small network taught here (`effects.py`); the effects are made on the phone (`RadioSound.kt`) | `effects.json` |
| what the hosts say: every greeting, link, request and name of a song | Lorraine: the language model the listener has connected (`RadioDirector.write`); without one her own on the phone (`hosts.py`, `RadioAuthor.kt`) | `host.onnx`, `host.bin` |
| what comes next, which song a request means | Lorraine (`RadioDirector.kt`): the connected model; without one, rules on the phone | - |
| the best moments of songs | `RadioTeasers.kt`: the ears of AutoMix and how often a part comes back | - |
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

## What the hosts say

`hosts.py` teaches [ruGPT-3 small](https://huggingface.co/ai-forever/rugpt3small_based_on_gpt2) with `hosts.txt`, about 400 lines written for this station. It is told who speaks, the time of day, the tempo of the next song beside this one and
how often it was played, and writes a line with marks for the names; `RadioAuthor.kt` puts them in. 14,511 words are left of its 50,000 and the weights have 4 bits: 68 MB.

* **Not by heart.** After the first lesson one of 293 sentences was new: the network had learned the lines by heart. So its weights are taken 60 % of the way from what it was to what it learned.
* **What cannot be there is not offered.** While it draws a line, only words which are possible at this place may come: a song is named once, two speak only in a dialogue, a link ends with a colon.
* **The best of six.** The app takes the line of which the network is surest, new ones first; `RadioWords.fits` refuses what is not Russian, "I thought" of a he as if he were a she, "good morning" in the evening, or "again" about a song which was never played.
* **Measured** with 56 moments: 55 got a line, 29 to 33 of them with a sentence which is not in `hosts.txt` (short links are mostly known ones). 0.8 s for a line on two threads of a server. It is a small model: now and then a line is odd.

## Between two songs

* **The name of the next song** is said at every change (it can be made rarer), over the mix, where nobody sings. The music goes down for the voice.
* **The name of the station** is sung in the key of the ending song; its first note falls on the first beat of a bar.
* **Samplers**: up to ten excerpts of whole bars, 4.3 to 7.6 s each, of the songs to come, and before every one a host says its name ("Дальше: …", "По списку следующим треком будет: …"). A song has up to four best moments (loud,
  sung, coming back, after a rise), and one of them is taken by chance; the songs stand in the order in which tempo and key change least, and are played in that order afterwards. At the end the name of the station is sung over bars of the
  first song, and that song begins on the last hit. With silent hosts, or without memory for a voice, the excerpts go over into each other without words.
* **The start**: "Добро пожаловать в Радио Акежана! Начнём с пробников." Ten songs cannot be listened to while somebody waits, so these samplers are made before (`SamplerShelf`): when the tab of the radio is opened, and again
  while the radio plays. As long as there are none, a host says hello and the samplers come after the first song.
* **The request desk**: a request is searched for while the current song plays: among the own songs, then by Lorraine, then (a mood) by the ears of AutoMix, then in YouTube Music and SoundCloud. At the end of the song the desk opens over bars
  of the song which was asked for, and that song begins.

Samplers and the desk are pieces of their own in the queue (`Breaks`), so the notification and the buttons go on working; they are heard once and are taken out afterwards.

`sounds.py <assets/radio/sounds> pack <folders>` adds sounds a builder has got elsewhere. They stay out of the repository (`.gitignore`), because their licence may not allow it; without them the app uses its own.

## A voice between two songs

What is said before a sampler belongs to the song which ends and to the one which comes (`RadioTune.kt`, `RadioMaker.samplers`):

1. **On the beat.** The words are spoken in two parts, "Дальше:" and the name. Each begins on a beat, or on a half one when they are slow, and is made up to 16 % quicker or 7 % slower to end where the next part, or the next song, begins.
2. **From one tempo to the other.** The last bar of the first song goes from beat to beat a bit more like the next one, when they are less than 19 % apart (70 goes with 140); else it leaves an echo and the next one begins anew.
3. **In the key.** The height of the voice is measured every 5 ms. The cheapest way along the notes of the key is looked for, nearest to what the voice does anyway, the three notes of the chord first; the voice goes 90 % of the way
   there, sliding. During the sentence the notes of the first key fade into those of the second, which is there two beats before its song. When nobody is sure about a key the voice stays as it is.
4. The waves of the voice are laid nearer or farther from each other for that (TD-PSOLA), so its colour and the words stay. Eight lines of both hosts, heard by the same ear: within a quarter of a half tone of the scale 31 → 60 % of the time, on
   the chord 13 → 33 %. It is speech which leans on the notes, not singing.

## Effects for the voices

A dry voice over music sounds glued on. `RadioSound.kt` makes ten effects, all of them out of the voice and the tempo of the song: ROOM, HALL (reverb), SLAP (one quick repeat), ECHO (a repeat on every beat), DOTTED (on every
third eighth), THROW (only the last word flies away), PHONE (the first half as on a telephone), DOUBLE (two more of the same beside it), STUTTER (the first sound three times), DEEP (an octave below).

Which one is taken is said by a network of three layers. It gets the tempo, major or minor, mood and style of the song (the last two from the ears of AutoMix), what is said (a call, a sentence, a greeting) and how
long that takes. `effects.py hear` laid all ten over songs of the Free Music Archive, and [Audiobox Aesthetics](https://github.com/facebookresearch/audiobox-aesthetics) of Meta judged them; `effects.py teach` learned from that,
from how much of the words can still be understood, and from a rule chosen by hand: a call may ring, a sentence with the name of a song must not. The app draws one by chance, the better the likelier, and never the same twice in a row.

On 91 songs, a fifth of them kept aside five times over, the error of the judgement is 0.373 with the network, 0.387 when a call, a sentence and a greeting always get what is usual for them, and 0.732 when nothing is known. So what is said
decides most, and the song changes it a little: that is why the network learns only the difference from a table, and a quarter of it is used. Calls stutter, ring or come from a telephone; sentences stay in a room or throw their last word;
greetings get a quick repeat.

## The jingles of before

The beds are what is left of them.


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

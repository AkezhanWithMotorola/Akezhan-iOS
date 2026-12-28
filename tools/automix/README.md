# mixingbyakezhan

The AutoMix model of AkeHook. It runs on the phone, so AutoMix needs no server, and it is two files: the ears and the taste.

**The ears**, `mixingbyakezhan.onnx`, are one network of 12 MB: Beat This! small, and a pupil which sits on its inner layers, so that a song is heard only once:

* **beat, downbeat** - when every beat and every bar begins: [Beat This! small](https://huggingface.co/jenila-ai/beat-this-small0-onnx) as it is.
* **voice** - when someone sings. Two voices at once give a mix away, so the place is chosen without them. A pupil of HT-Demucs and Silero VAD.
* **style** - what a song sounds like. A pupil of MERT-v2-FullSong.
* **mood** - how energetic, happy and danceable it is. A pupil of Qwen2-Audio-7B-Instruct.

The weights of such different networks cannot be added up into one: they have other shapes and do other things. What can be done is done here: the large ones
answer questions about music, and a small one learns to give the same answers ([ears.py](ears.py)). It learns from what Beat This! already hears; the same lesson
for a network which began with nothing went worse (voice 0.78, a song of the same artist 0.70).

**The taste**, `mixingbyakezhan.json`, is about 13,500 numbers:

* **fits** - would a DJ put these two tracks side by side? Below 0.5 they only fade.
* **length** - for how many beats should they overlap?
* **key** - which of the 24 keys is a song in?
* **bars** - which beat is the first one of a bar? Asked only when the ears are not certain.
* **news** - where does a new part of the song begin? Transitions begin and end there.
* **styles** - how the volume and the bass of both tracks move during the transition.

With AutoMix on, the app looks through the queue and puts a song of the same key and the same or a higher tempo next; of several such songs the one
which is most alike in style and mood. When nothing in the queue goes with the song beat to beat (tempos within 8 %, twice as fast counts as the same), a
recommended one is put in: from the phone first, and on Wi-Fi one which YouTube Music or SoundCloud play after this song. No more than two of them come one
after the other. Without the network and with nothing on the phone the nearest tempo of the queue follows.

## Results

| fits, on DJ sets which were kept aside | AUC | tracks never seen, AUC |
|---|---|---|
| AI Mini-DJ as downloaded | 0.733 | 0.726 |
| rule: difference of tempo | 0.758 | 0.750 |
| **mixingbyakezhan** | **0.80** | **0.80** |

0.5 is a guess, 1.0 is perfect. Starting from the weights of AI Mini-DJ gave the same result as starting from nothing.

**length** can hardly be told from tempo and duration, so it mostly follows the taste in `chosen/transitions.csv`: five transitions
picked by hand from videos of AutoMix on iOS and mixes on Spotify (64, 64, 64, 32 and 32 beats).

| | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|
| in the video | 64 | 64 | 64 | 32 | 32 |
| model before | 32 | 32 | 30 | 31 | 32 |
| model after | 50 | 63 | 59 | 28 | 28 |
| after learning from the other four only | 37 | 42 | 32 | 38 | 38 |

The last line is the honest one: five examples teach these five, not taste in general.

**key**, learned from the 599 tracks of GiantSteps MTG Key and judged by the 603 tracks of GiantSteps Key, no artist in both; after that it learns from all of them:

| | right | sure of | right when sure |
|---|---|---|---|
| strength of the twelve notes, same tracks | 0.57 | 0.53 | 0.76 |
| **convolutions on the spectrum** | **0.61** | **0.49** | **0.79** |

When it is sure and wrong, half of the time the key is a neighbour on the wheel, which sounds well too (0.89 together). The app chooses songs only by keys
it is sure of. Major keys are recognised much worse than minor ones (0.34 against 0.66): only a fifth of the tracks are major.

**bars, news** are small pupils of large models which are too heavy for a phone. Judged by tracks which they never saw, and by the
answers of the large models, not by people:

| | before | now | by chance |
|---|---|---|---|
| bars: the first beat found (558 ends of 339 tracks, by Beat This!) | 0.43 | **0.75** | 0.13 |
| bars: found, when sure (0.44 of them) | | **0.92** | |
| bars: all beats half a beat off | 0.18 | **0.10** | |
| news: the right phase of the eight-bar phrases (487 ends, by CUE-DETR) | | **0.57** | 0.13 |

**voice, style, mood**: 1506 songs of 472 artists from the Free Music Archive, 30 seconds each (1024 of them with the answers for the voice; before, 700 and 400); judged by songs
of artists it never heard, 325 for the style and 208 for the voice, against the answers of the large models, not of people. The pupil of the lesson before heard the same songs:

| | now | before | by chance |
|---|---|---|---|
| voice: someone sings here (AUC, by HT-Demucs and Silero VAD) | **0.92** | 0.90 | 0.50 |
| voice: right | **0.86** | 0.82 | |
| voice in copies without the highest notes, quieter or louder | **0.92** | 0.88 | 0.50 |
| style: rank correlation of "how alike are these two" with MERT-v2 | **0.76** | 0.73 | 0 |
| style: a song of the same artist sounds nearer | **0.84** | 0.83 | 0.50 |
| mood: correlation with Qwen2-Audio, 29 songs: energetic, happy, danceable | 0.69, 0.48, 0.64 | 0.73, 0.49, 0.63 | 0 |

On 206 pieces of 36 other songs, marked separately, both find the voice about equally well: AUC 0.90 against 0.91, right 0.86 against 0.85.

The artists who are left out stay the same in the next lesson (`held.json`), and the numbers of the style are turned to those of the pupil before (`LIKE`), so that the effects of the
radio, which were taught with them, go on working.

Qwen2-Audio needs a minute for a song without a GPU, so it was asked about 135 songs only; what it says of the others is told from MERT (correlation 0.59, 0.59, 0.66).

**The mix** itself, planned by the code of the app for every pair of 48 songs, against the beats of the full Beat This!, and the voices of HT-Demucs at the very same places. "Before" is
the version without these ears, for the same songs:

| | before | now |
|---|---|---|
| pairs which can be mixed on the beat | 157 | **256** |
| beats fall on beats | 0.80 | **0.99** |
| half a beat off | 0.13 | **0.00** |
| the first beats of the bars fall together | 0.44 | **0.86** |
| over a second of two voices at once | 0.26 | **0.15** |

The judge of the beats is the large sister of the network which finds them now, so it may share its mistakes: true numbers are a little lower.

## How it mixes

The end of a song is not waited for: the app looks for the place until which the song plays at full strength and leaves it before that, at the beginning of a part.
There are three ways (`chosen/styles.json`; the lengths and the change of the basses were read off the videos, the filter and the echo were added by hand):

* **takeover** - the usual one: four bars, eight when they are short. The next song comes in on one beat where it plays at full strength and takes the bass at once; the
  ending one goes on without its bass. A quiet beginning of up to half a minute is left out.
* **drop** - the tempos are too far apart, a beat is not certain, or the keys clash: the ending song is filtered into an echo, and the next one comes in at full strength on its
  first beat.
* **blend** - only for a song which stays quiet for long: it comes in thin, without its bass; in the middle the basses change places, and the ending song is filtered out.

Both songs are listened to as soon as the first one has begun to play, so that there is a mix wherever the slider is moved. When it is moved near the end
before that is done, only the pieces next to the mix are listened to. Eleven seconds before the end there is still
time for two bars.

## Training

```
python -m venv v && v/bin/pip install torch numpy scipy pyarrow librosa onnx onnxruntime transformers timm matplotlib
sh download.sh data                       # 1.5 GB
v/bin/python prepare.py data pairs.npz
v/bin/python key.py TRACKS_DIR LABELS.tsv key.json   # see the beginning of key.py

# The taste. What the large models say of a folder of NAME.RATE.raw (mono, 16 bit)...
sh download.sh models teachers
for t in beat cue; do v/bin/python teach.py $t MUSIC models answers; done
# ...what the app hears of it...
(cd ../.. && AUTOMIX_MUSIC=MUSIC AUTOMIX_OUT=heard ./gradlew :app:testDebugUnitTest --tests '*TeachDump*')
# ...and the lesson.
v/bin/python phrases.py heard answers phrases.json
v/bin/python train.py pairs.npz data/minidj key.json phrases.json ../../app/src/main/assets/automix/mixingbyakezhan.json --extra chosen

# The ears, from a folder of NAME.mp3 and a list of the songs (see the beginning of ears.py).
sh download.sh models ears
for t in mert voice qwen; do v/bin/python ears.py teach $t MP3 models said; done
v/bin/python ears.py train MP3 said META.json models/beat/small0.onnx ../../app/src/main/assets/automix/mixingbyakezhan.onnx
```

No GPU is needed. `train.py` takes about two minutes on four cores, `key.py` about ten, `ears.py train` three; the teachers take between five seconds (voice) and a minute (qwen) per song.

## What was looked at and not taken

* [automix-engine](https://github.com/VertexSelection/automix-engine): the idea that both tracks meet at the beginning of a part comes from there; it separates stems with Demucs, which a phone cannot do in time.
* [ai-dj-v4](https://github.com/Uday-461/ai-dj-v4): no licence and no weights.
* [DJtransGAN](https://github.com/ChenPaulYu/DJtransGAN) and [SCNet](https://github.com/starrytong/SCNet): the weights are only on Google Drive, which could not be reached.
* [unified-source-separation](https://github.com/merlresearch/unified-source-separation) (AGPL): separates sources; too heavy for a phone.
* [real_time_plp](https://github.com/groupmm/real_time_plp): follows the beat of live sound; the app hears its files in advance.
* [anira](https://github.com/anira-project/anira): runs large networks inside an audio thread; the networks here are small and do not run there.
* [MERT-v1-95M](https://huggingface.co/m-a-p/MERT-v1-95M): its successor MERT-v2-FullSong is the teacher instead.
* [MuLaCover](https://huggingface.co/HeartMuLa/MuLaCover) and [Magenta RealTime 3](https://huggingface.co/audio-cpp/Magenta-RealTime-3-GGUF): they make new music, gigabytes large, on a GPU.
* [dereverb_bs_roformer](https://huggingface.co/anvuew/dereverb_bs_roformer): takes the reverb out of voices.
* [stable-audio-morph](https://huggingface.co/shoegazerstella/stable-audio-morph-onnx): blurs two sounds into a third one; what is played should stay the songs themselves.
* [FlowFusion](https://github.com/the-data-science-union/DSU-W2025-FlowFusion-Automated-Song-Transitions): the parts which would matter are empty, and there are no weights.
* [automatic-mixing](https://huggingface.co/collections/c4dm/automatic-mixing): one paper, about mixing the instruments of one song.
* [stable-audio-open](https://huggingface.co/stabilityai/stable-audio-open-1.0): makes new sounds from text, does not mix; 5 GB behind a licence form.

## Teaching it your own mixes

Add lines to `chosen/transitions.csv`, or put more `*.csv` files into that folder. One transition per line, lengths of tracks in seconds:

```
bpm_prev,bpm_next,len_prev,len_next,beats
124,126,215,198,32
```

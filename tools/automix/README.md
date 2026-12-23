# mixingbyakezhan

The AutoMix model of AkeHook. It runs on the phone, so AutoMix needs no server, and it is two files: the ears and the taste.

**The ears**, `mixingbyakezhan.onnx`, are one network with two halves which hear the same spectrogram:

* **beat, downbeat** - when every beat and every bar begins: [Beat This! small](https://huggingface.co/jenila-ai/beat-this-small0-onnx) as it is.
* **voice** - when someone sings. Two voices at once give a mix away, so the place is chosen without them. A pupil of HT-Demucs and Silero VAD.
* **style** - what a song sounds like. A pupil of MERT-v2-FullSong.
* **mood** - how energetic, happy and danceable it is. A pupil of Qwen2-Audio-7B-Instruct.

The weights of such different networks cannot be added up into one: they have other shapes and do other things. What can be done is done here: the large ones
answer questions about music, and a small one learns to give the same answers ([ears.py](ears.py)).

**The taste**, `mixingbyakezhan.json`, is about 13,500 numbers:

* **fits** - would a DJ put these two tracks side by side? Below 0.5 they only fade.
* **length** - for how many beats should they overlap?
* **key** - which of the 24 keys is a song in?
* **bars** - which beat is the first one of a bar? Asked only when the ears are not certain.
* **news** - where does a new part of the song begin? Transitions begin and end there.
* **styles** - how the volume and the bass of both tracks move during the transition.

With AutoMix on, the app looks through the queue and puts a song of the same key and the same or a higher tempo next; of several such songs the one
which is most alike in style and mood.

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

**bars, news, style** are small pupils of large models which are too heavy for a phone. Judged by tracks which they never saw, and by the
answers of the large models, not by people:

| | before | now | by chance |
|---|---|---|---|
| bars: the first beat found (558 ends of 339 tracks, by Beat This!) | 0.43 | **0.75** | 0.13 |
| bars: found, when sure (0.44 of them) | | **0.92** | |
| bars: all beats half a beat off | 0.18 | **0.10** | |
| news: the right phase of the eight-bar phrases (487 ends, by CUE-DETR) | | **0.57** | 0.13 |
| style: the nearest song is nearer than ... of the others (874 songs, by CLAP) | | **0.78** | 0.50 |

**The mix** itself, planned by the code of the app for 1790 pairs from the Free Music Archive, with a copy of the model which never saw any of these songs, against the beats
of Beat This!. When it is not certain enough that both are heard on the beat (a quarter of these pairs), the app does not lay the drums over each other:

| | all pairs matched | only when certain |
|---|---|---|
| beats fall on beats | 0.78 | **0.84** |
| half a beat off | 0.21 | **0.10** |
| the first beats of the bars fall together | 0.57 | **0.66** |

## How it mixes

The end of a song is not waited for: the app looks for the place until which the song plays at full strength and leaves it before that, at the beginning of a part.
There are three ways (`chosen/styles.json`; the lengths and the change of the basses were read off the videos, the filter and the echo were added by hand):

* **takeover** - the usual one: four bars, eight when they are short. The next song comes in on one beat where it plays at full strength and takes the bass at once; the
  ending one goes on without its bass. A quiet beginning of up to half a minute is left out.
* **drop** - the tempos are too far apart, a beat is not certain, or the keys clash: the ending song is filtered into an echo, and the next one comes in at full strength on its
  first beat.
* **blend** - only for a song which stays quiet for long: it comes in thin, without its bass; in the middle the basses change places, and the ending song is filtered out.

Both songs are listened to as soon as the first one has begun to play, so that there is a mix wherever the slider is moved. Eleven seconds before the end there is still
time for two bars.

## Training

```
python -m venv v && v/bin/pip install torch numpy scipy pyarrow
sh download.sh data                       # 1.5 GB
v/bin/python prepare.py data pairs.npz
v/bin/python key.py TRACKS_DIR LABELS.tsv key.json   # see the beginning of key.py

# What the large models say of a folder of NAME.RATE.raw (mono, 16 bit)...
v/bin/pip install librosa onnxruntime transformers timm matplotlib
sh download.sh models teachers
for t in beat cue clap; do v/bin/python teach.py $t MUSIC models answers; done
# ...what the app hears of it...
(cd ../.. && AUTOMIX_MUSIC=MUSIC AUTOMIX_OUT=heard ./gradlew :app:testDebugUnitTest --tests '*TeachDump*')
# ...and the lesson.
v/bin/python phrases.py heard answers phrases.json

v/bin/python train.py pairs.npz data/minidj key.json phrases.json ../../app/src/main/assets/automix/mixingbyakezhan.json --extra chosen
```

No GPU is needed. `train.py` takes about two minutes on four cores, `key.py` about ten, `teach.py` about ten seconds per track.

## What was looked at and not taken

* [automix-engine](https://github.com/VertexSelection/automix-engine): the idea that both tracks meet at the beginning of a part comes from there; it separates stems with Demucs, which a phone cannot do in time.
* [ai-dj-v4](https://github.com/Uday-461/ai-dj-v4): no licence and no weights.
* [DJtransGAN](https://github.com/ChenPaulYu/DJtransGAN) and [SCNet](https://github.com/starrytong/SCNet): the weights are only on Google Drive, which could not be reached.
* [unified-source-separation](https://github.com/merlresearch/unified-source-separation) (AGPL): separates sources; too heavy for a phone.
* [real_time_plp](https://github.com/groupmm/real_time_plp): follows the beat of live sound; the app hears its files in advance.
* [anira](https://github.com/anira-project/anira): runs large networks inside an audio thread; the networks here are small and do not run there.
* [stable-audio-open](https://huggingface.co/stabilityai/stable-audio-open-1.0): makes new sounds from text, does not mix; 5 GB behind a licence form.

## Teaching it your own mixes

Add lines to `chosen/transitions.csv`, or put more `*.csv` files into that folder. One transition per line, lengths of tracks in seconds:

```
bpm_prev,bpm_next,len_prev,len_next,beats
124,126,215,198,32
```

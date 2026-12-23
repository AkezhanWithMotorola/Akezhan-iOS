# mixingbyakezhan

The AutoMix model of AkeHook. It is about 3,300 numbers in a JSON file and runs on the phone, so AutoMix needs no server. It has four parts:

* **fits** - would a DJ put these two tracks side by side? Below 0.5 they only fade.
* **length** - for how many beats should they overlap?
* **key** - which of the 24 keys is a song in, by the strength of its notes?
* **styles** - how the volume and the bass of both tracks move during the transition.

Where the beats are is found by the app itself (`service/MixModel.kt`, `service/TrackTone.kt`). With AutoMix on, the app looks
through the queue and puts a song of the same key and the same or a higher tempo next.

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

**key**, on 200 tracks of GiantSteps, each judged by weights which never saw it: right for 57% of them. The model is sure of half of
them, and then it is right in 78% of cases. The app ignores the others. Major keys are recognised worse than minor ones: only 32 tracks were major.

**styles** (`chosen/styles.json`) were read off the curves on the screen of the videos.

## Training

```
python -m venv v && v/bin/pip install torch numpy scipy pyarrow
sh download.sh data                       # 1.5 GB
v/bin/python prepare.py data pairs.npz
v/bin/python key.py TRACKS_DIR LABELS.tsv key.json   # see the beginning of key.py
v/bin/python train.py pairs.npz data/minidj key.json ../../app/src/main/assets/automix/mixingbyakezhan.json --extra chosen
```

It takes about two minutes on four cores; no GPU is needed.

## Teaching it your own mixes

Add lines to `chosen/transitions.csv`, or put more `*.csv` files into that folder. One transition per line, lengths of tracks in seconds:

```
bpm_prev,bpm_next,len_prev,len_next,beats
124,126,215,198,32
```

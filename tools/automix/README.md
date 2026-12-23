# mixingbyakezhan

The AutoMix model of AkeHook. It is 3,200 numbers in a JSON file and runs on the phone, so AutoMix needs no server.

It answers two questions about two neighbouring tracks, knowing only their tempos and lengths:

* **fits** - would a DJ put them side by side? Below 0.5 the tracks only fade.
* **length** - how many beats should they overlap?

Where the beats, the silence and the strong beats are is found by the app itself (`service/MixModel.kt`, `service/TrackAnalyzer.kt`).

## Results on DJ sets which were kept aside

| | fits, AUC | tracks never seen, AUC |
|---|---|---|
| AI Mini-DJ as downloaded | 0.733 | 0.726 |
| rule: difference of tempo | 0.758 | 0.750 |
| **mixingbyakezhan** | **0.80** | **0.80** |

* 0.5 is a guess, 1.0 is perfect. The other tracks of a pair were chosen at random.
* The length is hardly predictable from tempo and duration (60% right, the same as always answering "64 beats or more"), so the app treats it as a hint.
* Starting from the weights of AI Mini-DJ gave the same result as starting from nothing.
* The dataset holds no sound, only times. The model has never heard the music.

## Training

```
python -m venv v && v/bin/pip install torch numpy pyarrow
sh download.sh data                       # 1.5 GB
v/bin/python prepare.py data pairs.npz
v/bin/python train.py pairs.npz data/minidj ../../app/src/main/assets/automix/mixingbyakezhan.json
```

It takes about a minute on four cores; no GPU is needed.

## Teaching it your own mixes

Put `*.csv` files into a folder and add `--extra FOLDER` to the last command. One transition per line, lengths of tracks in seconds:

```
bpm_prev,bpm_next,len_prev,len_next,beats
124,126,215,198,32
```

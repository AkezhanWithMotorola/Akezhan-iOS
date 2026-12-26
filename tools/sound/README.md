# Sound

- `highs.py` teaches the app to give back the highs which MP3, AAC and Opus threw away. The network has 70 592 numbers and only says how loud each of 32 bands
  from 4 to 20 kHz was; the sound for it is copied from some kilohertz lower. Nothing of the song itself is changed.
- `check_ddsp.py` asks DDSP itself (needs `tensorflow-cpu`, `gin-config` and `ddsp/core.py` in `ddspref/`) and writes `check_ddsp.json` for `EffectsTest`.
- `check_highs.json` is made by `highs.py check`; `EffectsTest` compares the app with it.

How far the spectrum from 4 to 20 kHz is from that of the song before it was squeezed, in dB, for 8 songs of artists the network never heard (less is better):

| | squeezed | with the highs given back |
|---|---|---|
| MP3 64 | 23.5 | 17.3 |
| MP3 96 | 15.2 | 12.7 |
| MP3 128 | 10.9 | 10.6 |
| AAC 64 | 17.7 | 14.0 |
| AAC 96 | 11.2 | 10.3 |
| AAC 128 | 9.1 | 8.4 |
| Opus 64 | 8.3 | 8.3 |
| not squeezed | 0.0 | 0.0 |

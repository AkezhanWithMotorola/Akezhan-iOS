# Радио Акежана

The station of AkeHook: the songs of the listener, mixed by AutoMix, with two hosts and jingles. Everything which is heard is made on the phone or lies in the app; no server.

| part | made by | in the app |
|---|---|---|
| hosts, everything with names, time and tempo | [UtrobinTTS](https://huggingface.co/utrobinmv/tts_ru_free_hf_vits_low_multispeaker), voice 0 is Алия, voice 1 is Тимур | `voice.onnx`, 14 MB |
| phrases of the station which never change | [ESpeech-TTS-1 RL-V2](https://huggingface.co/ESpeech/ESpeech-TTS-1_RL-V2), a Russian F5-TTS of 2.7 GB, in the voices of the same two hosts (`words.py`) | recordings |
| jingles | [ACE-Step v1 3.5B](https://github.com/ace-step/ACE-Step) (`jingles.py`, `jingles.json`), 26 made, the best kept | recordings |
| keeping recordings of talk out of the music | [YAMNet](https://huggingface.co/jafet21/yamnetonnx) | `yamnet.onnx`, 4 MB |
| speaking where nobody sings | the voice head of [mixingbyakezhan](../automix), a pupil of HT-Demucs and Silero VAD | is there already |

`small.py` turns the weights of a network into whole numbers of 8 bits: 51 → 14 MB for the hosts and 16 → 4 MB for YAMNet. `clips.py` cuts the recordings, makes
them equally loud and writes `clips.json`.

## Why not...

* **F5-TTS on the phone** ([F5-TTS-ONNX](https://github.com/DakeQQ/F5-TTS-ONNX)). The ready network speaks no Russian, weighs 1.3 GB, and its weights are not for commercial use. A sentence takes
  the processor of a server 50 s. So a Russian one with a free licence recorded the phrases here.
* **[pyannote segmentation 3.0](https://huggingface.co/pyannote/segmentation-3.0) for "does someone sing?"** Asked about 30 songs of artists which the voice head never heard, judged by HT-Demucs:
  area under the curve 0.82, the voice head 0.95, both together 0.95. It knows conversations, not songs. It checked the recorded phrases instead: one voice, nothing cut off.
* **HT-Demucs on the phone.** 316 MB; what it knows about singing is in the voice head already, which is a part of the 12 MB AutoMix listens with.

## Checked

* YAMNet: all of 73 recordings of speech were called talk; of 150 songs 5 were at one place. The radio asks at two places, 20 s and 70 s into the song.
* The hosts say Russian sentences so that Whisper small writes them down almost right. English names are read with Russian letters, with an accent.

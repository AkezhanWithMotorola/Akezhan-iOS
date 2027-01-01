# Third Party Notices

This project incorporates components from the following open-source projects:

## Kyant0/backdrop
- License: Apache License 2.0
- Description: AGSL/RenderEffect backdrop and glass rendering engine for Jetpack Compose
- Vendored and adapted from BitChord (https://github.com/Lorvance)

## BitChord navigation motion
- License: GPL-3.0 (see the project's LICENSE).
- Adapted FloatingBottomBar's spring/stretch and GlassSelectionPill's physics from the supplied BitChord source archive.
- Glass pill motion was originally ported by BitChord from liquid_glass_easy 4.3.4.
- Copyright (c) 2025 Ahmed Gamil; MIT License.

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Inter
- License: SIL Open Font License 1.1 (see app/src/main/assets/licenses/Inter-OFL-1.1.txt)
- Description: interface typeface by The Inter Project Authors, https://github.com/rsms/inter
- Subset to Latin, Greek, Cyrillic, punctuation and symbols.

## AutoMix model (app/src/main/assets/automix/mixingbyakezhan.json)
- Trained by tools/automix/train.py, starting from the weights of AI Mini-DJ by johaness14 (MIT), https://huggingface.co/johaness14/AI_MiniDJ
- Training data: djmix/transitions and djmix/beats-tracks, https://huggingface.co/djmix (no licence is stated there; the data itself is not a part of this repository)
- Keys: learned from 1202 tracks of GiantSteps Key and GiantSteps MTG Key (CC BY-SA 4.0), https://huggingface.co/datasets/ltuncay/chime-giantsteps-key
- Bars and phrases: learned from the answers of Beat This! by CPJKU (MIT), https://github.com/CPJKU/beat_this, and CUE-DETR by ETH DISCO (MIT), https://github.com/eth-disco/cue-detr
- The music which they were asked about (GiantSteps, Free Music Archive) and their weights are not a part of this repository

## AutoMix ears (app/src/main/assets/automix/mixingbyakezhan.onnx)
- Beats and bars are the weights of Beat This! small by CPJKU (MIT), https://github.com/CPJKU/beat_this, as ONNX by jenila-ai, https://huggingface.co/jenila-ai/beat-this-small0-onnx
- The rest was trained by tools/automix/ears.py on the answers of
  - MERT-v2-FullSong by m-a-p, https://huggingface.co/m-a-p/MERT-v2-FullSong, **CC BY-NC 4.0: not for commercial use**
  - HT-Demucs by Meta (MIT), as ONNX by StemSplitio, https://huggingface.co/StemSplitio/htdemucs-onnx
  - Silero VAD (MIT), https://github.com/snakers4/silero-vad
  - Qwen2-Audio-7B-Instruct by Alibaba Cloud (Apache 2.0), as GGUF by second-state and mradermacher, https://huggingface.co/second-state/Qwen2-Audio-7B-Instruct-GGUF
- The music they were asked about comes from the Free Music Archive, https://huggingface.co/datasets/benjamin-paine/free-music-archive-medium; it and the weights of the four are not a part of this repository

## Lyrics word by word (loaded by the app when it is switched on)
- UVR-MDX-NET Inst 1 of Ultimate Vocal Remover (MIT; its authors ask to be named), https://github.com/Anjok07/ultimatevocalremovergui, from the collection of Politrees (MIT), https://huggingface.co/Politrees/UVR_resources
- Tune Studio aligner by tuneperfect, https://huggingface.co/tuneperfect/tunestudio-aligner, made from MahmoudAshraf/mms-300m-1130-forced-aligner and MMS by Meta, **CC BY-NC 4.0: not for commercial use**. Changed: the weights are 8-bit whole numbers (tools/lyrics/shrink.py). `lyrics/letters.onnx` is a pupil of it (tools/lyrics/letters.py) and so under the same licence; its lessons were songs of the Free Music Archive and Russian LibriSpeech (public domain)

## ONNX Runtime
- License: MIT, Copyright (c) Microsoft Corporation, https://github.com/microsoft/onnxruntime

## Sound effects
- Reverbs, chorus, flanger, vibrato and the moving filter follow effects.py and core.py of DDSP by Google Magenta (Apache License 2.0, Copyright The DDSP Authors), https://github.com/magenta/ddsp; rewritten in Kotlin for a stream of music and changed there
- The licence: app/src/main/assets/licenses/ddsp-APACHE-2.0.txt

## Better sound (app/src/main/assets/sound/highs.json)
- Trained from scratch by tools/sound/highs.py; the music it learned from (Free Music Archive) is not a part of this repository
- The idea is that of FlashSR by jakeoneijk, https://github.com/jakeoneijk/FlashSR_Inference; neither its code nor its weights are used

## Sharper covers (app/src/main/assets/cover/upscale.onnx)
- Real-ESRGAN, realesr-general-x4v3, by Xintao Wang and others (BSD 3-Clause License, Copyright (c) 2021, Xintao Wang), https://github.com/xinntao/Real-ESRGAN. Changed: as ONNX, the weights are 16-bit numbers (tools/cover/upscale.py)
- The licence: app/src/main/assets/licenses/Real-ESRGAN-BSD-3-Clause.txt

## Animated covers
- They are streamed from Apple Music and are neither in the app nor in this repository; they belong to Apple and the labels. How to find them is known from https://github.com/m8tec/apple-music-animated-artworks, whose public server is asked when the page of an album says nothing; none of its code is used

## Радио Акежана (app/src/main/assets/radio)
- voice.onnx: Kokoro in Russian by zaakirio (weights under the OpenRAIL licence, code under the Apache License 2.0), https://huggingface.co/zaakirio/kokoro-ru, the voices sveta and dima of studio actors who agreed to it; after Kokoro-82M by hexgrad (Apache License 2.0), https://huggingface.co/hexgrad/Kokoro-82M. Changed: exported with both voices inside, the weights are 8-bit whole numbers. Whoever uses it has to keep to the limits of the licence: app/src/main/assets/licenses/radio-NOTICES.txt
- speech.onnx and words.txt: trained here (tools/radio) on the stress dictionary of ruaccent/accentuator (MIT License), https://huggingface.co/ruaccent/accentuator, on what eSpeak NG (https://github.com/espeak-ng/espeak-ng) says with the rules of kokoro-ru, and on the CMU Pronouncing Dictionary (Copyright 1993-2015 Carnegie Mellon University, BSD 2-Clause), http://www.speech.cs.cmu.edu/cgi-bin/cmudict
- host.onnx and host.bin: ruGPT-3 small by ai-forever (Apache License 2.0), https://huggingface.co/ai-forever/rugpt3small_based_on_gpt2. Changed: taught with the lines of tools/radio/hosts.txt, only the words which are used are left, the weights are 4-bit whole numbers (tools/radio/hosts.py)
- yamnet.onnx: YAMNet by Google (Apache License 2.0, Copyright The TensorFlow Authors), https://github.com/tensorflow/models/tree/master/research/audioset/yamnet, as ONNX by jafet21, https://huggingface.co/jafet21/yamnetonnx. Changed: the weights are 8-bit whole numbers
- The jingles were made with ACE-Step v1 3.5B (Apache License 2.0), https://github.com/ace-step/ACE-Step; neither its code nor its weights are in the app. The voice which sings the name in them was made with RVC (MIT License, Copyright 2023 liujing04 and others), https://github.com/RVC-Project/Retrieval-based-Voice-Conversion-WebUI, taught on speech of the voice above; it is not in the app, either
- The licences: app/src/main/assets/licenses/radio-APACHE-2.0.txt and radio-NOTICES.txt

## Word lists of the keyboard

`app/src/main/assets/keyboard/*.txt` hold the 9000 most frequent words of Russian, English, Ukrainian, German and Polish.
They were made by `tools/keyboard/words.py` from the data of [wordfreq](https://github.com/rspeer/wordfreq) by Robyn Speer, whose data is under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).
Changed: cut to the most frequent words, numbers and rude words left out. The lists stay under CC BY-SA 4.0.

## Gemma 4 E2B (loaded by the listener, not in the app)
- Gemma 4 by Google DeepMind (Apache License 2.0), https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm. Changed for the smaller file: sight, hearing and the words of other languages are left out (tools/gemma)
- LiteRT-LM by Google (Apache License 2.0), https://github.com/google-ai-edge/LiteRT-LM, which runs it

## Web search of Lorraine
- After LorraineWebSearch.kt of LorMusic 1.10.0 (GPL-3.0), rewritten. Results come from DuckDuckGo and Wikipedia

## Checkers
- `app/src/main/assets/checkers/net.bin`: the network of AlphaCheckers-Zero by MadrasLe (Apache License 2.0), https://github.com/MadrasLe/AlphaCheckers-Zero. Changed: the normalisation is folded into the weights, which are 16-bit (tools/checkers/export.py). The search and the rules in Kotlin follow it
- The licence: app/src/main/assets/licenses/AlphaCheckers-Zero-APACHE-2.0.txt

## Notices
- After AlertKit by Ivan Vorobei, sparrowcode (MIT), https://github.com/sparrowcode/AlertKit, drawn anew for Android. The licence: app/src/main/assets/licenses/AlertKit-MIT.txt

## Recommendations, artists and lyrics
- Similar songs come from ListenBrainz Labs (https://labs.api.listenbrainz.org) and are asked for only when they are needed
- Pages of artists are read from Apple Music; nothing of them is in the app
- Lyrics word by word can come from the AMLL TTML DB (https://github.com/amll-dev/amll-ttml-db). The look of Apple Music-like Lyrics was made anew, none of its code is used

## Sound formats
- FFmpeg as a decoder for ALAC, E-AC-3 and TrueHD: media3-ffmpeg-decoder 1.3.1+2 by the Jellyfin project (GPL-3.0), https://github.com/jellyfin/jellyfin-androidx-media, with FFmpeg (LGPL-2.1 or later), https://ffmpeg.org
- In which formats an album exists is read from its open page on Apple Music; nothing that is protected there is loaded or decrypted

## The interface in Swift
- `app/src/main/swiftui`: the rules of layout, springs and curves, system colours, the switch, the slider and the bordered button follow OpenSwiftUI by Kyle-Ye (MIT), https://github.com/OpenSwiftUIProject/OpenSwiftUI, written anew for swift2java. The licence: app/src/main/assets/licenses/OpenSwiftUI-MIT.txt
- Many of the symbols there (`Symbols.swift`) are Material Icons by Google (Apache License 2.0), https://github.com/google/material-design-icons; the others are our own
- The tests of the Swift project (Apache License 2.0 with Runtime Library Exception), https://github.com/swiftlang/swift, and modules of swift-driver (Apache License 2.0 with Runtime Library Exception), https://github.com/swiftlang/swift-driver, were only used to try the translator; nothing of either is in this repository

## The desktop player (pc)
- miniaudio 0.11.22 by David Reid (public domain or MIT No Attribution), https://github.com/mackron/miniaudio, unchanged in pc/engine/third_party
- egui and eframe by Emil Ernerfeldt and contributors (MIT or Apache License 2.0), https://github.com/emilk/egui; Phosphor Icons (MIT), https://github.com/phosphor-icons/core, through egui-phosphor; Inter, see above, as three fixed weights
- Symphonia (Mozilla Public License 2.0), https://github.com/pdeljanov/Symphonia; tract by Sonos (MIT or Apache License 2.0), https://github.com/sonos/tract; lofty, souvlaki, ureq, rustls, rfd, image and what they need
- The whole list with all texts is written by pc/tools/licenses.py and lies beside the program as LICENSES.txt

## Void Linux in the app (void, app/src/main/assets/void, app/src/main/jniLibs)

- The image is the official one of the Void Linux project, `ghcr.io/void-linux/void-musl`, without manuals and translations, and with the small server of AkeHook from `void/server`. Every package in it has a licence of its own; `xbps-query -l` lists them, and how each is built from which source is at https://github.com/void-linux/void-packages. Void Linux is a trademark of its project, which has nothing to do with this app.
- `libproot.so` and `libprootloader.so` are proot, GPL-2.0-or-later, from https://github.com/termux/proot at commit 38186ea, unchanged. Its text: `licenses/proot-GPL-2.0.txt`.
- proot contains talloc 2.4.2 of the Samba project, LGPL-3.0-or-later, https://talloc.samba.org.

How both are built is written in `void/README.md`.

## WebKit in the browser

WPE WebKit for Android, `org.wpewebkit.wpeview:wpeview:0.3.3` from Maven Central, by Igalia and the WebKit project: LGPL-2.1 and BSD. Sources: https://github.com/Igalia/wpe-android and https://github.com/webkit/webkit. Its libraries lie in the app as separate files, and can be replaced in a build of one's own. With it come GLib, GStreamer, FFmpeg, ICU, libsoup, HarfBuzz, Cairo, x264, OpenSSL and others under their own licences, see the folder `tools` of wpe-android and https://gitlab.freedesktop.org/gstreamer/cerbero.

## XNU and PureDarwin

The names and the behaviour of errno, kqueue, Mach time, `os_unfair_lock` and sysctl in the Swift translator were written after the headers of XNU (Apple Public Source License 2.0) as they are in https://github.com/PureDarwin/PureDarwin. No code of XNU is in the app.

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
- Bars, phrases and styles: learned from the answers of Beat This! by CPJKU (MIT), https://github.com/CPJKU/beat_this, CUE-DETR by ETH DISCO (MIT), https://github.com/eth-disco/cue-detr, and CLAP by LAION (Apache 2.0), https://huggingface.co/laion/clap-htsat-unfused
- The music which they were asked about (GiantSteps, Free Music Archive) and their weights are not a part of this repository

#!/bin/sh
# sh download.sh FOLDER            the weights of AI Mini-DJ and the djmix tables, for train.py
# sh download.sh FOLDER teachers   Beat This! and CUE-DETR (250 MB), for teach.py
# sh download.sh FOLDER ears       MERT v2, HT-Demucs, Silero VAD, Beat This! small and Qwen2-Audio (8 GB), for ears.py
set -e
if [ "$2" = ears ]; then
  mkdir -p "$1/mert2" "$1/demucs" "$1/vad" "$1/beat" "$1/qwen"; cd "$1"; hf=https://huggingface.co
  for f in config.json configuration_mert2.py modeling_mert2.py preprocessor_config.json model.safetensors; do curl -fsSL -o "mert2/$f" "$hf/m-a-p/MERT-v2-FullSong/resolve/main/$f"; done
  curl -fsSL -o demucs/htdemucs.onnx "$hf/StemSplitio/htdemucs-onnx/resolve/main/htdemucs.onnx"
  curl -fsSL -o vad/silero_vad.onnx https://raw.githubusercontent.com/snakers4/silero-vad/master/src/silero_vad/data/silero_vad.onnx
  curl -fsSL -o beat/small0.onnx "$hf/jenila-ai/beat-this-small0-onnx/resolve/main/beat_this_small0.onnx"
  # llama-server -m qwen/lm.gguf --mmproj qwen/ears.gguf --host 127.0.0.1 --port 8099 -c 1536 -np 1
  curl -fsSL -o qwen/lm.gguf "$hf/second-state/Qwen2-Audio-7B-Instruct-GGUF/resolve/main/Qwen2-Audio-7B-Instruct-Q4_0.gguf"
  curl -fsSL -o qwen/ears.gguf "$hf/mradermacher/Qwen2-Audio-7B-Instruct-GGUF/resolve/main/Qwen2-Audio-7B-Instruct.mmproj-Q8_0.gguf"
  exit
fi
if [ "$2" = teachers ]; then
  mkdir -p "$1/beat" "$1/cue"; cd "$1"; hf=https://huggingface.co
  curl -fsSL -o beat/beat_this.onnx "$hf/ConceptualMachines/magda-beat-tracker/resolve/main/beat_this.onnx"
  for f in config.json model.safetensors; do curl -fsSL -o "cue/$f" "$hf/disco-eth/cue-detr/resolve/main/$f"; done
  exit
fi
mkdir -p "$1/minidj"; cd "$1"
hf=https://huggingface.co
for f in model_checkpoint.pth scaler.pkl; do curl -fsSL -o "minidj/$f" "$hf/johaness14/AI_MiniDJ/resolve/main/$f"; done
curl -fsSL -o beats.parquet "$hf/datasets/djmix/beats-tracks/resolve/main/data/train-00000-of-00001-0ef46a1edd4e0ef1.parquet"
i=0
for h in 7e3d0806f578ad1a 22aabf93d6e13e0c 3cf6f3820ff18cd9 e64ab490ba2dd3ac b1c0bc9e7c879668 1a7f100bf3d5f9ff 385493fc194b3c8e 2e32cc8afe23f4c8; do
  curl -fsSL -o "t$i.parquet" "$hf/datasets/djmix/transitions/resolve/main/data/train-0000$i-of-00008-$h.parquet"
  i=$((i + 1))
done

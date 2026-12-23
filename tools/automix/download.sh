#!/bin/sh
# sh download.sh FOLDER            the weights of AI Mini-DJ and the djmix tables, for train.py
# sh download.sh FOLDER teachers   Beat This!, CUE-DETR and CLAP (900 MB), for teach.py
set -e
if [ "$2" = teachers ]; then
  mkdir -p "$1/beat" "$1/cue" "$1/clap"; cd "$1"; hf=https://huggingface.co
  curl -fsSL -o beat/beat_this.onnx "$hf/ConceptualMachines/magda-beat-tracker/resolve/main/beat_this.onnx"
  for f in config.json model.safetensors; do curl -fsSL -o "cue/$f" "$hf/disco-eth/cue-detr/resolve/main/$f"; done
  for f in config.json preprocessor_config.json pytorch_model.bin; do curl -fsSL -o "clap/$f" "$hf/laion/clap-htsat-unfused/resolve/main/$f"; done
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

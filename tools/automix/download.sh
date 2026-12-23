#!/bin/sh
# Downloads the weights of AI Mini-DJ and the djmix tables into the folder $1.
set -e
mkdir -p "$1/minidj"; cd "$1"
hf=https://huggingface.co
for f in model_checkpoint.pth scaler.pkl; do curl -fsSL -o "minidj/$f" "$hf/johaness14/AI_MiniDJ/resolve/main/$f"; done
curl -fsSL -o beats.parquet "$hf/datasets/djmix/beats-tracks/resolve/main/data/train-00000-of-00001-0ef46a1edd4e0ef1.parquet"
i=0
for h in 7e3d0806f578ad1a 22aabf93d6e13e0c 3cf6f3820ff18cd9 e64ab490ba2dd3ac b1c0bc9e7c879668 1a7f100bf3d5f9ff 385493fc194b3c8e 2e32cc8afe23f4c8; do
  curl -fsSL -o "t$i.parquet" "$hf/datasets/djmix/transitions/resolve/main/data/train-0000$i-of-00008-$h.parquet"
  i=$((i + 1))
done

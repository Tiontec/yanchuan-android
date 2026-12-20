#!/usr/bin/env bash
set -eu
base=sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17
curl -fsSL --retry 3 "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$base.tar.bz2" -o pack.tar.bz2
echo "7d1efa2138a65b0b488df37f8b89e3d91a60676e416f515b952358d83dfd347e  pack.tar.bz2" | sha256sum -c
tar xjf pack.tar.bz2
zip -j -1 SenseVoice.zip "$base"/{README.md,tokens.txt,model.int8.onnx,LICENSE} app/src/main/assets/SenseVoice-license.txt

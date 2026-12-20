#!/usr/bin/env bash
# Upstream Apache-2.0 binaries with fixed digests. No personal credentials.
set -euo pipefail
cd "$(dirname "$0")/.."
out="$PWD/app/src/main/assets/models"
mkdir -p "$out" app/libs "${CACHE:-build/cache}"
cache="$(cd "${CACHE:-build/cache}" && pwd)"
base=https://github.com/k2-fsa/sherpa-onnx/releases/download
get() {
  local f="$cache/$1"
  if ! echo "$2  $f" | sha256sum -c --status 2>/dev/null; then
    curl --fail --silent --show-error --location --retry 3 --max-time 300 "$3" -o "$f.tmp"
    echo "$2  $f.tmp" | sha256sum -c
    mv "$f.tmp" "$f"
  fi
}
lib=sherpa-onnx-static-link-onnxruntime-1.12.20.aar
get "$lib" c8a88a8390ea699b24c49a31c56e8b2e3515c5cd5a2a49f8555a3b3fd68d253a "$base/v1.12.20/$lib"
cp "$cache/$lib" app/libs/sherpa.aar
voice() {
 local file="sherpa-onnx-streaming-zipformer-$2-mobile.tar.bz2"
 get "$file" "$3" "$base/asr-models/$file"
 mkdir -p "$out/$1" build/samples
 local src="${file%.tar.bz2}"
 tar xjf "$cache/$file" -C "$out/$1" --strip-components=1 "$src"/{encoder-epoch-99-avg-1.int8.onnx,decoder-epoch-99-avg-1.onnx,joiner-epoch-99-avg-1.int8.onnx,tokens.txt,README.md,test_wavs/0.wav}
 mv "$out/$1/test_wavs/0.wav" "build/samples/$1.wav"
}
voice zh zh-14M-2023-02-23 d394cab72b17f788b8b09ffc610f5f070e610fecf022eedca2eae9e38be4f20a
voice en en-20M-2023-02-17 753a5362538539212442efbfb8dd5748db82e35e7deaec5330f49c56e81e40fd
get ink.onnx 5825fc7ebf84ae7a412be049820b4d86d77620f204a041697b0494669b1742c5 https://www.modelscope.cn/models/RapidAI/RapidOCR/resolve/v3.10.0/onnx/PP-OCRv5/rec/ch_PP-OCRv5_rec_mobile.onnx
cp "$cache/ink.onnx" "$out"

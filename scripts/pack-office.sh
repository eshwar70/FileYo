#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
input=third_party/lok/jniLibs/arm64-v8a/liblo-native-code.so
sha=4037e95857e1633bc0f2cefe7c15b89c777d49e63b6959f8c857613aec4f2cc4
echo "$sha  $input" | sha256sum -c -
bash scripts/build-xz.sh
dir=third_party/packed/assets
mkdir -p "$dir"
tmp=$(mktemp "$dir/.engine.XXXXXXXX")
trap 'rm -f -- "$tmp"' EXIT
xz -c --check=crc64 --arm64 --lzma2=preset=9e,lc=2,lp=2,pb=2 "$input" >"$tmp"
xz -dc "$tmp" | cmp "$input" -
mv "$tmp" "$dir/office-engine.xz"

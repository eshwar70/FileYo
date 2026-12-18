#!/usr/bin/env bash
# Run from project root. Use only with a trusted local signing config.
set -euo pipefail
dest=$1
mkdir -p "$dest"
source signing/keystore.properties
export STORE_PASS="$storePassword" KEY_PASS="$keyPassword"
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
for arch in arm64-v8a; do
  apk="app/build/outputs/apk/release/app-$arch-release.apk"
  out="$dest/FileYo-3.1.1-r3-$arch.apk"
  python3 scripts/compact_apk.py "$apk" "$tmp/$arch.apk" "${2:-$tmp/cache}"
  zipalign -P 16 -f 4 "$tmp/$arch.apk" "$tmp/aligned.apk"
  apksigner sign --ks "$storeFile" --ks-key-alias "$keyAlias" --ks-pass env:STORE_PASS --key-pass env:KEY_PASS --v4-signing-enabled false --out "$out" "$tmp/aligned.apk"
  apksigner verify "$out"
  zipalign -c -P 16 4 "$out"
done

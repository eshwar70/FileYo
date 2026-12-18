#!/bin/bash
# Run after assembling release. Both APKs need the same local key.
set -eu
cd "$(dirname "$0")/.."
sdk="$ANDROID_HOME/platforms/android-36/android.jar"
export PATH="$ANDROID_HOME/build-tools/35.0.0:$PATH"
out="$PWD/build/folio-checks"
mkdir -p "$out/classes"
javac --release 17 -cp "$sdk:engine-pdf/build/tmp/kotlin-classes/release" -d "$out/classes" checks/NativeChecks.java
d8 --min-api 31 --lib "$sdk" --output "$out" "$out"/classes/app/folio/checks/*.class
aapt2 link -I "$sdk" --manifest checks/AndroidManifest.xml -o "$out/test.apk"
jar uf "$out/test.apk" -C "$out" classes.dex
source signing/keystore.properties
export storePassword
apksigner sign --ks "$storeFile" --ks-pass env:storePassword --ks-key-alias "$keyAlias" "$out/test.apk"

#!/bin/bash
# Test PDFium on a disposable x86-64 Android emulator before running the full UI.
set -eu
cd "$(dirname "$0")/.."
serial="${1:?Pass a disposable x86-64 emulator serial}"
[[ "$serial" == emulator-* ]] || exit 1
export PATH="$ANDROID_HOME/build-tools/35.0.0:$ANDROID_HOME/platform-tools:$PATH"
out="$PWD/build/cli"
mkdir -p "$out"/classes
sdk="$ANDROID_HOME/platforms/android-36/android.jar"
lib=engine-pdf/build/tmp/kotlin-classes/release
cache="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
std=$(find "$cache/org.jetbrains.kotlin/kotlin-stdlib/2.2.0" -name 'kotlin-stdlib-2.2.0.jar' | head -1)
javac --release 17 -cp "$sdk:$lib:$std" -d "$out/classes" checks/NativePdf.java
jar cf "$out/pdf.jar" -C "$lib" dev
d8 --min-api 31 --lib "$sdk" --output "$out" "$out"/classes/app/folio/checks/*.class "$out/pdf.jar" "$std"
cp third_party/pdf-prebuilt/jniLibs/x86_64/*.so app/src/main/assets/templates/{planner,blank}.pdf "$out"
cd "$out"
function emuCommand() { adb -s "$serial" "$@"; }
emuCommand shell 'mkdir -p /data/local/tmp/folio-test'
emuCommand push classes.dex libpdfium.so liboopdf.so planner.pdf blank.pdf /data/local/tmp/folio-test/
emuCommand shell 'cd /data/local/tmp/folio-test && CLASSPATH=$PWD/classes.dex LD_LIBRARY_PATH=$PWD app_process -Djava.library.path=$PWD /system/bin app.folio.checks.NativePdf $PWD'
emuCommand pull /data/local/tmp/folio-test/saved.pdf "$out/reopened.pdf"
emuCommand pull /data/local/tmp/folio-test/styled.pdf "$out/styled.pdf"

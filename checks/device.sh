#!/bin/bash
# Use only on a disposable Android 12+ virtual device.
set -eu
cd "$(dirname "$0")/.."
serial="${1:?Pass an emulator serial, for example emulator-5554}"
[[ "$serial" == emulator-* ]] || exit 1
function deviceCommand() { "$ANDROID_HOME/platform-tools/adb" -s "$serial" "$@"; }
deviceCommand wait-for-device
until [[ "$(deviceCommand shell getprop sys.boot_completed | tr -d '\r')" = "1" ]]; do sleep 8; done
deviceCommand install --no-incremental -r app/build/outputs/apk/release/app-universal-release.apk
deviceCommand install --no-incremental -t -r build/folio-checks/test.apk
deviceCommand shell am instrument -w app.folio.checks/.NativeChecks | tee build/folio-checks/native.log
deviceCommand shell am start -W -n app.folio.scan/dev.offlineoffice.app.MainActivity
sleep 8
deviceCommand exec-out screencap -p >build/folio-checks/home.png
grep -q 'native PDF checks passed' build/folio-checks/native.log

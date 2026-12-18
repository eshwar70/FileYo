# Building and testing FileYo

FileYo 3.1.1 build 28 is an independent, modified version of [Libreon](https://github.com/jainiakhil/Libreon) by jainiakhil. It uses LibreOfficeKit, the Collabora mobile editor and PDFium locally. The launcher and package name are FileYo and `app.folio.scan`. The internal Kotlin namespace remains `dev.offlineoffice` to match the JNI bindings. It is unaffiliated with Microsoft, Collabora, The Document Foundation or Libreon.

## Saving edits

Enable **Settings → Auto-save on close** to save a changed file when you press Back or close its tab. This option starts off, including on upgrades. It applies to individual files with persistent write permission. A temporary grant, protected document, recovered draft, pending annotation or conflicting change can require a decision. Finish PDF annotations with Done. Close edited tabs individually to auto-save. Use Save as for a separate copy.

Home → PDF creates a blank document. For photos you already have, use Convert files → Images to PDF. OCR in the PDF text editor recognizes existing page images offline. FileYo has no camera access.

## Conversions and PDF editing

Home → Convert files offers 19 conversion types through 21 actions, including DOCX body tables to Excel, batch Office export, streaming multiple images to PDF, Latin OCR from images to Word and PDF table extraction to Excel. PDF editing groups adjacent letters before hit testing. Use Edit text → OCR → Find words for targeted edits on scanned pages. Whole-page reconstruction is optional and restricted to image-only pages.

Edit text → OCR uses bundled ML Kit Text Recognition 16.0.1 (Latin), ScanPixels for ink cleanup and style estimation, and PDFium to create new text objects and preserve annotations. See Guide.md for limitations. The package is app.folio.scan. It updates matching-signed FileYo installations.

## Build

Run commands at the repository root. The standard build below differs from the compact ARM64 release. Without the original signing configuration, use outputs only for local tests. The optional native/lok scripts include system provisioning and automatic license acceptance. Review them before use in an isolated Linux environment.

Use Linux, JDK 17, Python 3.11 or newer and Android SDK platform 36 with Build Tools 35.0.0 and NDK 28.2.13676358. Export JAVA_HOME and ANDROID_HOME. The first build requires internet access to download Gradle, dependencies and the pinned engine packages. Opening a local file in the installed app requires no internet access.

```sh
python3 scripts/engines.py
bash scripts/bridge.sh
bash gradlew :app:assembleRelease testReleaseUnitTest
python3 checks/verify.py app/build/outputs/apk/release/app-universal-release.apk
```

The universal APK includes the two supported 64-bit ABIs. The build also produces one smaller APK per ABI. Install **one** APK. Never merge the split outputs by hand.

- The native office engine and PDFium come from [Libreon v1.1.1](https://github.com/jainiakhil/Libreon/releases/tag/v1.1.1). The script verifies each full APK's pinned SHA-256 and extracts only the native shared objects and engine runtime assets. No upstream DEX, application resources, signature or manifest are reused. The Kotlin app and all three modules compile here. The PDF JNI bridge is built from the modified C++ source, which retains imported documents and their file descriptors through save and close. The two original downloads can also be supplied as `arm64-v8a.apk` and `x86_64.apk` in a cache directory passed to the script.
- To inspect or rebuild the engines, see the original [Libreon source](https://github.com/jainiakhil/Libreon/tree/f432c99683a5af976a5db41dc64282ab076df8ed), the build recipes in native/lok, the [Collabora build notes](https://www.collaboraoffice.org/post/build-code-android/), engine-pdf/src/main/cpp and scripts/fetch-pdfium.sh. The original NDK/CMake configuration is archived as native/pdf-source.gradle.kts. These are alternative native build recipes, separate from the default build.
- The runtime icon JAR contains a subset of AndroidX Compose Material Icons Extended 1.7.8. The compile classpath uses its full API. Run `python3 scripts/icons.py` after adding a new icon, then rebuild. That script can take the original AndroidX AAR path as its first argument.
- The scripts for recreating starter files and testing them use python-docx, openpyxl, python-pptx and PyMuPDF. These Python packages are developer tools only. Generated files are included so building does not depend on these packages.

## Signing and tests

The provided APK is signed using a private local release key. This archive excludes that key and all passwords. A fresh checkout without signing/keystore.properties falls back to an Android debug signing key for local builds. For your own releases, set storeFile (relative to the project root), storePassword, keyAlias and keyPassword in that properties file. Preserve your private key separately. Android requires the same signing key to update an existing installation.

- Run `bash gradlew testReleaseUnitTest` for the JVM tests. Gradle writes per-module reports to build/reports/tests/testReleaseUnitTest.
- Run `bash gradlew -I checks/ui.gradle :app:testReleaseUnitTest --tests '*HomeTest'` to simulate Android 15 with Robolectric. This downloads Android test libraries and uses native graphics. The home screenshot is written to build/preview/home.png.
- After compiling release, run `bash checks/pdf-emulator.sh emulator-5554` with the serial of a disposable x86-64 Android 12+ emulator. This exercises the actual PDF engine using Android app_process, independently of the launcher. Use `python3 checks/style.py` with PyMuPDF to compare the saved PDF heading to the original and check the merged output.
- Run `python3 checks/files.py` to edit and reopen each blank and starter file using independent readers.
- Run `bash checks/build.sh` with a signing/keystore.properties and the same key as the app. After assembling the APK, run `bash checks/device.sh emulator-5554` on a disposable Android 12+ emulator with the specified serial. The test script installs the app and a test-only instrumentation APK, verifies Android routing and a native PDF round trip, then starts the launcher. Device tests are not part of the JVM test count.
- For Office regression checks, create each starter, enter edit mode, edit a paragraph, enter a formula and duplicate a slide respectively. Save, close and reopen each. Check layout and values in an independent viewer. Repeat with legacy files, encrypted files and a provider that offers read-only access. Test print preview and export before depending on them. Use disposable copies.

## Attribution and changes

Source baseline f432c99683a5af976a5db41dc64282ab076df8ed. Changes dated 16 December 2026 include a new identity and home screen, quick creation, four templates, blank PDF creation, pinned recents, safer file handoff, temporary-copy improvements, Office formatting and formula commands, picture insertion, Word replacement, Office export choices, Android printing, in-place PDF text editing, picture placement and page operations, build scripts, and tests. Changes to the app are supplied under GPL-3.0-or-later. See LICENSE, docs/licenses.md and licenses/ for additional notices. The original licenses of the bundled components apply. This package contains source and build recipes for private development. Check the corresponding source and licensing requirements of the native dependencies before any public distribution.

## Optional on-device recognition test

Only run on a disposable device or new test-only installation. Build the app and its tests with the same local key. Set FOLIO_KEYSTORE (absolute path), FOLIO_ALIAS, FOLIO_STORE_PASS and FOLIO_KEY_PASS privately, then run `python3 checks/office/build.py`. Install the newly built universal APK and install build/office-checks/test.apk with adb install -t. Use one new 32-character lowercase hexadecimal token for both commands, with SERIAL and TOKEN replaced.

```sh
adb -s SERIAL shell am instrument -w -e token TOKEN -e kind scan -e phase edit app.folio.officetests/.RoundTrip
adb -s SERIAL shell am instrument -w -e token TOKEN -e kind scan -e phase reopen app.folio.officetests/.RoundTrip
```

The first phase draws a synthetic bitmap-only PDF in a new private test folder, runs the actual Android recognition pipeline and saves the result. The second phase checks the recognized text, modifies it, saves and opens it again. Expect OK scan edit and OK scan reopen. These steps need an Android device and were not executed on the build host.

Repeat both phases with `-e kind word` and a fresh token to check the targeted path. This checks that finding words leaves the revision unchanged, edits a single word, then edits the saved text again and reopens it.

The HomeTest command includes the auto-save tests in checks/extra.

## ARM64 compact release

The standard build keeps the native engine in the Android library directory. For the smaller ARM64 APK, first run the engine and PDF bridge preparation described above. Use XZ Utils 5.4 or newer with the ARM64 filter, libdeflate (tested with 1.19) and the NDK. Put SDK build-tools 35.0.0 on PATH. Set LIBDEFLATE if the library is outside the system search path. Use only a trusted shell-compatible signing configuration. Run the following in the project directory.

```sh
bash scripts/pack-office.sh
bash gradlew -PpackedOffice :app:assembleRelease
# Only with the authorized original signing configuration
bash scripts/compact-release.sh dist
# Only with the exact baseline required by checks/v311r3.py
old=previous/FileYo-3.1.1-arm64-v8a.apk
apk=dist/FileYo-3.1.1-r3-arm64-v8a.apk
python3 checks/v311r3.py "$old" "$apk"
python3 checks/dex_parity.py "$old" "$apk"
bash gradlew -PpackedOffice -I checks/force.gradle testReleaseUnitTest
bash gradlew -PpackedOffice -I checks/force.gradle -I checks/ui.gradle :app:testReleaseUnitTest --tests '*HomeTest'
```

The release comparison uses the signed original ARM64 APK. The last compression step verifies the unchanged entry payloads before alignment and signing. See native/xz/README.md for decoder test instructions. Engine upgrades must update the length and SHA-256 in PackedOffice.kt and the pack script after validating the new library. Test with the phone offline on a fresh install and an upgrade, including low storage, first and repeated Office opens, saving and reopening all four document types, and verifying auto-save preferences. Keep the R8 mapping and signing key private.

### Build 28 UI regression tests

Run the HomeTest classes with checks/ui.gradle and checks/force.gradle. The UI suite uses Android API 35 with native rendering in Robolectric. Run each test class in a separate JVM to reset the Android frame clock. NativePdfTest is a separate diagnostic. On this host the simulated Android PdfDocument native handle remained zero on creation, so verify text and Markdown exports on a physical device as well. The Android instrumentation and local fixture instructions are separate from the host checks.

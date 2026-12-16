# FileYo for Android

Open and edit documents, spreadsheets, presentations and PDFs offline on Android 12 or newer.

**[FileYo 2.2.0 update notes](docs/releases/2.2.0.md)** · The camera scanner has been removed and the app has been optimized to save space. The ARM64 APK is 21.1% smaller than 2.1.0.

## Earlier development source

This branch contains the 1.5.1 development source. The guide, screenshots and build instructions below describe that earlier version, including its scanner.

[User guide](Guide.md) · [Privacy](app/src/main/assets/privacy.txt) · [Third-party notices](docs/notices/NOTICE.md)

<p><img src="docs/screenshots/home.png" alt="FileYo home and templates" width="30%"> <img src="docs/screenshots/scan-edges.png" alt="Adjusting page corners" width="30%"> <img src="docs/screenshots/scan-review.png" alt="Reviewing a scan before saving" width="30%"></p>

*Android 15 UI simulations with synthetic documents.*

## Project status

This source repository excludes installable releases, private signing material and prebuilt document engines. Before distributing binaries, resolve the corresponding source requirements for the native engines and license compatibility of Google ML Kit with the GPL application.

FileYo 1.5.1 (local candidate) is an independent, modified version of [Libreon](https://github.com/jainiakhil/Libreon) by jainiakhil. It uses LibreOfficeKit, the Collabora mobile editor and PDFium locally. The launcher and package name are FileYo and `app.folio.scan`. The internal Kotlin namespace remains `dev.offlineoffice` to match the JNI bindings. It is unaffiliated with Microsoft, Collabora, The Document Foundation or Libreon.

## Camera scanning

Home → Create PDF opens the CameraX scanner. Its only Android permission is camera access. Pinch or use the zoom controls. Done opens review by default. A scan stays in the app's private cache until Save PDF publishes the document to Downloads/FileYo. Enable Settings → Auto-save scans if Done should save immediately. Review → Edit edges uses normalized corners from the original photo, allowing a crop to be expanded again. The perspective transform and optional upscaling share one resampling step. Run `python3 checks/scan_pdf.py` after building to verify the PDF writer with PyMuPDF and JDK 17.

## Conversions and PDF editing

Home → Convert files offers Office export to PDF, up to twelve images to PDF, Latin OCR from images to Word and selectable PDF text to Word. PDF editing groups adjacent letters before hit testing. Use Scan → Find words for targeted edits on scanned pages. Whole-page reconstruction is optional and restricted to image-only pages.

Edit text → Scan uses bundled ML Kit Text Recognition 16.0.1 (Latin), ScanPixels for ink cleanup and style estimation, and PDFium to create new text objects and preserve annotations. See Guide.md for limitations.

## Build

Use Linux, JDK 17, Python 3.11 or newer and Android SDK platform 36 with Build Tools 35.0.0 and NDK 28.2.13676358. Export JAVA_HOME and ANDROID_HOME. The first build requires internet access to download Gradle, dependencies and the pinned engine packages. Opening a local file in the installed app requires no internet access.

```sh
python3 scripts/icons.py
python3 scripts/engines.py
bash scripts/bridge.sh
bash gradlew :app:assembleDebug testReleaseUnitTest
python3 checks/scan_pdf.py
```

The universal APK includes the two supported 64-bit ABIs. The build also produces one smaller APK per ABI. Install **one** APK. Never merge the split outputs by hand.

- The native office engine and PDFium come from [Libreon v1.1.1](https://github.com/jainiakhil/Libreon/releases/tag/v1.1.1). The script verifies each full APK's pinned SHA-256 and extracts only the native shared objects and engine runtime assets. No upstream DEX, application resources, signature or manifest are reused. The Kotlin app and all three modules compile here. The PDF JNI bridge is built from the modified C++ source, which retains imported documents and their file descriptors through save and close. The two original downloads can also be supplied as `arm64-v8a.apk` and `x86_64.apk` in a cache directory passed to the script.
- To inspect or rebuild the engines, see the original [Libreon source](https://github.com/jainiakhil/Libreon/tree/f432c99683a5af976a5db41dc64282ab076df8ed), the build recipes in native/lok, the [Collabora build notes](https://www.collaboraoffice.org/post/build-code-android/), engine-pdf/src/main/cpp and scripts/fetch-pdfium.sh. The original NDK/CMake configuration is archived as native/pdf-source.gradle.kts. These are alternative native build recipes, separate from the default build.
- The runtime icon JAR contains a subset of AndroidX Compose Material Icons Extended 1.7.8. The compile classpath uses its full API. Run `python3 scripts/icons.py` after adding a new icon, then rebuild. That script can take the original AndroidX AAR path as its first argument.
- The scripts for recreating starter files and testing them use python-docx, openpyxl, python-pptx and PyMuPDF. These Python packages are developer tools only. Generated files are included so building does not depend on these packages.

## Signing and tests

Use debug builds on an isolated emulator. Keep the original signing key to update existing installations. Without signing/keystore.properties release artifacts are unsigned. Never upload unsigned or debug-signed builds. For your own releases, set storeFile (relative to the project root), storePassword, keyAlias and keyPassword in that properties file. Preserve your private key separately. Android requires the same signing key to update an existing installation.

- Run `bash gradlew testReleaseUnitTest` for the JVM tests. Gradle writes per-module reports to build/reports/tests/testReleaseUnitTest.
- Run `bash gradlew -I checks/ui.gradle :app:testReleaseUnitTest --tests '*HomeTest'` to simulate Android 15 with Robolectric. This downloads Android test libraries and uses native graphics. The home screenshot is written to build/preview/home.png.
- After compiling release, run `bash checks/pdf-emulator.sh emulator-5554` with the serial of a disposable x86-64 Android 12+ emulator. This exercises the actual PDF engine using Android app_process, independently of the launcher. Use `python3 checks/style.py` with PyMuPDF to compare the saved PDF heading to the original and check the merged output.
- Run `python3 checks/files.py` to edit and reopen each blank and starter file using independent readers.
- Run `bash checks/build.sh` with a signing/keystore.properties and the same key as the app. After assembling the APK, run `bash checks/device.sh emulator-5554` on a disposable Android 12+ emulator with the specified serial. The test script installs the app and a test-only instrumentation APK, verifies Android routing and a native PDF round trip, then starts the launcher. Device tests are not part of the JVM test count.
- For Office regression checks, create each starter, enter edit mode, edit a paragraph, enter a formula and duplicate a slide respectively. Save, close and reopen each. Check layout and values in an independent viewer. Repeat with legacy files, encrypted files and a provider that offers read-only access. Test print preview and export before depending on them. Use disposable copies.

## Attribution and changes

Source baseline f432c99683a5af976a5db41dc64282ab076df8ed. The 1.5.1 local changes of 16 December 2026 add offline privacy and license texts, protect release signing and tighten PDF descriptor handling. Earlier changes dated 16 December 2026 include a new identity and home screen, quick creation, four templates, blank PDF creation, pinned recents, safer file handoff, temporary-copy improvements, Office formatting and formula commands, picture insertion, Word replacement, Office export choices, Android printing, in-place PDF text editing, picture placement and page operations, build scripts, and tests. Changes to the app are supplied under GPL-3.0-or-later. See LICENSE, docs/licenses.md and licenses/ for additional notices. The original licenses of the bundled components apply. The optional native/lok provisioning scripts modify system tools and should only be used in disposable build environments. Check the corresponding source and licensing requirements of the native dependencies before any public distribution.

## Optional on-device recognition test

Only run on a disposable device or new test-only installation. Build the app and its tests with the same local key. Set FOLIO_KEYSTORE (absolute path), FOLIO_ALIAS, FOLIO_STORE_PASS and FOLIO_KEY_PASS privately, then run `python3 checks/office/build.py`. Install the newly built universal APK and install build/office-checks/test.apk with adb install -t. Use one new 32-character lowercase hexadecimal token for both commands, with SERIAL and TOKEN replaced.

```sh
adb -s SERIAL shell am instrument -w -e token TOKEN -e kind scan -e phase edit app.folio.officetests/.RoundTrip
adb -s SERIAL shell am instrument -w -e token TOKEN -e kind scan -e phase reopen app.folio.officetests/.RoundTrip
```

The first phase draws a synthetic bitmap-only PDF in a new private test folder, runs the actual Android recognition pipeline and saves the result. The second phase checks the recognized text, modifies it, saves and opens it again. Expect OK scan edit and OK scan reopen. These steps need an Android device and were not executed on the build host.

Repeat both phases with `-e kind word` and a fresh token to check the targeted path. This checks that finding words leaves the revision unchanged, edits a single word, then edits the saved text again and reopens it.

The HomeTest command includes checks/extra. DeskHomeTest creates an image-only perspective sample. SaveHomeTest simulates a failed write and successful retry with a mock Downloads provider and OCR unavailable.

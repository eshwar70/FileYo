# FileYo for Android

Edit Word documents, spreadsheets, presentations, PDFs, Markdown, and CSV files **100% offline** — no account, no cloud, no internet permission, and no camera permission required. Open a file from Android's file picker, edit, convert, lock or unlock documents, and save safely on your device.

**[FileYo 3.2.7 · Build 37](CHANGELOG.md)** · Android 12+ (`arm64-v8a`) · `87.38 MB` · SHA-256 `dc34af3ef8161e68220ff7d77d916bae18635c70e7c8799a95320c6c4b8fe04b`

[What's New](#whats-new-in-327) · [Screenshots](#screenshots) · [Features](#features) · [Install or Update](#install-or-update) · [Build & Test](#build-and-test) · [Changelog](CHANGELOG.md)

---

## What's New in 3.2.7

- **Redesigned Library & Bottom Navigation:** Editorial **Library** header with quick filter chips (**All · PDF · Sheets · Notes · Word · Starred**), clean rounded One UI cards, and an uninterrupted floating bottom pill (**Home · Open · Convert · Tools**) paired with a detached circular **`+`** button.
- **Rotating `+` → `×` Quick Create Pop-up:** Tap **`+`** to rotate smoothly into **`×`** and open a compact **Create new file** pop-up (`Word`, `Excel`, `Slides`, `Blank PDF`, plus **More formats**).
- **Magnetic Finger-Tracking Convert Carousel (Mix C):** True 1:1 finger-tracking drag with peeking blurred backside panels and a magnetic spring snap — **no Back/Next buttons**, **Cool Mist & Sage** palettes (zero orange/brown), soft tinted file-type icon chips, and the bottom navigation pill visible right underneath.
- **New Themes:** Calm **Samsung One UI 7 Light** palette (`#F3F5F4` / `#006B58` / `#D2F6EB`) and **Warm Slate Blue AMOLED** (`#000000` / `#A6BDD4` / `#172432`). Existing **radial theme-wipe animation** preserved.
- **Grouped Tools Hub & Live Search:** All **9 tools** neatly organized into *Security*, *Edit & Organize*, *Compare & Find*, and *Storage & Sync* with a live **Search tools...** bar and a crisp open-padlock unlock icon.
- **Minimal Settings:** Clean grouped cards (*Appearance*, *Saving*, *Tabs & Fonts*, *Tips & About*) with a compact text-only theme switcher (`Light | Dark | AMOLED | Auto`), cached Office engine size readout, and **Clear saved versions**.
- **Collapsible PDF Mini Page Scrubber:** Drag along the right edge of multi-page PDFs to jump quickly to any page.
- **4.90 MB Smaller APK:** Dropped from `92.28 MB` (3.2.6) to **`87.38 MB`** (3.2.7) via tightened R8/ProGuard rules, XZ `preset=9e` packing, and removing ~19 MB of unreferenced build/source/admin/l10n assets — with zero features or animations removed.

---

## Screenshots

### Light Mode (Samsung One UI 7)
<p align="center">
  <img src="docs/screenshots/3.2.7/home-light.png" width="24%" alt="FileYo 3.2.7 Library in Light Mode">
  <img src="docs/screenshots/3.2.7/convert-light.png" width="24%" alt="FileYo 3.2.7 Convert Carousel Mix C in Light Mode">
  <img src="docs/screenshots/3.2.7/tools.png" width="24%" alt="FileYo 3.2.7 Grouped Tools Hub">
  <img src="docs/screenshots/3.2.7/settings-light.png" width="24%" alt="FileYo 3.2.7 Minimal Settings in Light Mode">
</p>

### Warm Slate Blue AMOLED
<p align="center">
  <img src="docs/screenshots/3.2.7/home-amoled.png" width="31%" alt="FileYo 3.2.7 Library in Warm Slate Blue AMOLED">
  <img src="docs/screenshots/3.2.7/convert-amoled.png" width="31%" alt="FileYo 3.2.7 Convert Carousel Mix C in AMOLED">
  <img src="docs/screenshots/3.2.7/settings-amoled.png" width="31%" alt="FileYo 3.2.7 Minimal Settings in AMOLED">
</p>

*Rendered from the compiled FileYo 3.2.7 Android 15 UI tests.*

---

## Features

| Area | What FileYo Supports |
| --- | --- |
| **Office editing** | Create & edit `DOCX`, `XLSX`, `PPTX`, `ODT`, `ODS`, `ODP` offline with meeting, budget, and project templates. Open legacy `DOC`, `XLS`, `PPT`, and `RTF` through the local Office engine. |
| **PDF reading & editing** | Edit selectable text, highlight, draw freehand ink (with single-step multi-band undo), add visual signatures, arrange/rotate/delete pages, run true pixel-level redaction, fill forms, run offline Latin OCR (ML Kit), and jump fast with the collapsible mini page scrubber. |
| **Lock & Remove file lock** | Under **Tools → Security** (and the active PDF viewer **`⋮`** menu): **Lock file** adds read-only/editing/sheet/workbook protection (with optional SHA-512 password) to OOXML files; **Remove file lock** strips PDF password/permission security (`FPDF_REMOVE_SECURITY`) or Office editing locks. Always saves a new copy — never overwrites the original. |
| **Convert files (21+ actions)** | Swipeable Mix C carousel for **PDF**, **Excel**, **Word**, **Slides**, **CSV**, **JSON**, and **Text** conversions (including batch folder exports, UTF-8 BOM + header for PDF → CSV, and custom sanitized Excel sheet names). |
| **Text, Markdown & CSV** | Edit plain text, Markdown (sandboxed offline preview), and CSV (Text / Table view) with smart charset detection, line endings, and background Replace / Replace All. |
| **Organize & Compare** | Compare document text, compare PDF/image pages visually, search inside up to 25 local files, edit Excel workbook rows, sync folder copies, and manage local storage. |
| **Privacy & Saving** | Zero internet or camera permissions. Optional **Auto-save on close**, **Version history** (with **Clear saved versions**), **Private session** (purges share cache + hides previews), and optional **Keep Office engine unpacked** for faster repeated Office opens. |
| **Keyboard shortcuts** | `Ctrl+O` open · `Ctrl+N` new · `Ctrl+S` save · `Ctrl+W` close tab · `Ctrl+Tab` / `Ctrl+Shift+Tab` switch tabs · `Ctrl+,` settings. |

---

## Install or Update

1. Use an **ARM64** Android device running **Android 12 or newer**. Leave at least 200 MB free after installation (plus extra space if you enable *Keep Office engine unpacked*).
2. Verify the APK checksum with `shasum -a 256 FileYo-3.2.7-arm64-v8a.apk` (expected `dc34af3ef8161e68220ff7d77d916bae18635c70e7c8799a95320c6c4b8fe04b`).
3. Choose **Update** over an older matching-signed installation of `app.folio.scan`. Debug-signed local test builds cannot update a release-signed installation in place without uninstalling first — back up any unsaved drafts before uninstalling.

---

## Build and Test

Requires Linux, JDK 17, Python 3.11+, Android SDK 36, Build Tools 35.0.0, NDK `28.2.13676358`, XZ with the ARM64 filter, and `libdeflate`. Set `JAVA_HOME` and `ANDROID_HOME`.

```sh
python3 scripts/engines.py
bash scripts/bridge.sh
bash scripts/pack-office.sh
bash gradlew -PpackedOffice testReleaseUnitTest :app:assembleRelease
```

To compact, 16 KB align, and verify the APK:

```sh
python3 scripts/compact_apk.py app/build/outputs/apk/release/app-arm64-v8a-release.apk dist/raw.apk build/compact-cache
zipalign -f -P 16 4 dist/raw.apk dist/aligned.apk
```

See [docs/BUILD.md](docs/BUILD.md) for signing precautions, [CONTRIBUTING.md](CONTRIBUTING.md), and [SECURITY.md](SECURITY.md).

---

## License and Credits

An independent modification of [Libreon by jainiakhil](https://github.com/jainiakhil/Libreon/tree/f432c99683a5af976a5db41dc64282ab076df8ed) (baseline `f432c99683a5af976a5db41dc64282ab076df8ed`). Internal namespace `dev.offlineoffice` is retained for JNI. FileYo is unaffiliated with Microsoft, Collabora, The Document Foundation, or Libreon.

App changes are [GPL-3.0-or-later](LICENSE). See [docs/licenses.md](docs/licenses.md), [licenses/](licenses/), and [docs/verification.md](docs/verification.md) for component notices and redistribution notes.

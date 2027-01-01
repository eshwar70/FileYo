# FileYo changes

## 3.2.9 · Build 39

- **AMOLED contrast fixes:** Restored Warm Slate Blue surface container elevation (`#0A0E13`–`#1A222B`) and `errorContainer`/`onErrorContainer` in `Theme.kt`, plus fixed dark-on-dark/invisible controls across Home, Tab Switcher, Settings, Appearance Bar, Font Settings, Tool Hub, Lock/Unlock dialogs, Templates, PDF Viewer/MarkBox/Pages, CSV Table, Find & Replace, Markdown Preview, and Slideshow.
- **Security hardening:** Added password byte zeroing, safe ZIP entry validation, bounded entry/archive decompression limits, and XML secure processing in `FileLock`/`FileUnlock`; cleaned up PDF snapshot/password on failure and close; tightened path validation in `FileAccess`, `TempExports`, and `VersionHistory`; hardened `MarkdownPreview` WebView settings and `MainActivity` saved-state restoration / private-mode export cache cleanup.

## 3.2.8 · Build 38

- **PDF viewer:** Added a floating bottom tool pill and a page preview bubble on the mini scrubber.
- **Home & chrome:** Added inline status pill badges on Home and unified One UI dialog, sheet, and editor chrome.
- **Office security:** Added batch Lock/Unlock for Office files and a low-storage headroom check before unpacking Office archives.
- **Notes & versions:** Added smart auto-save for `.txt`/`.md` notes and a direct atomic `VersionHistory.restoreTo` helper.
- **Tests:** Updated UI tests for the Library header, bottom pill, and swipe-only Convert carousel.

## 3.2.7 · Build 37

Refreshed the app with a **Warm Slate Blue AMOLED** dark theme and a **Samsung One UI 7** light palette, an uninterrupted bottom navigation pill with a detached `+` orb, a finger-tracking **Convert** carousel with Version A file-type icons, a grouped **Tool Hub**, a cleaner **Settings** screen preserving all real settings and the existing theme wipe animation, and a collapsible **PDF page scrubber**.

Reduced APK size by tightening R8 ProGuard keep rules so unused code in `dev.offlineoffice.app.**` can be shrunk and optimized, and switching `scripts/pack-office.sh` to `xz` LZMA2 `preset=9e` (identical decompressed output with a smaller `.xz` payload).

## 3.2.6 · Build 36

Added **Lock file (protect)** under **Tools → Lock file (protect)** to apply read-only editing protection to unencrypted Word, Excel, and PowerPoint OOXML files with an optional SHA-512 password hash. Always saves a new `<name> (locked).<ext>` copy, leaving the original untouched.

Improved exports: `exportWorkbook` now supports optional sanitized/deduplicated `sheetNames`, `PDF_CSV` writes a UTF-8 BOM and `page` header row for Excel compatibility, and `outlineDeck` wraps lines on word boundaries. Added GitHub Actions CI (`.github/workflows/ci.yml`) and guarded `folio.output` in `NativePdfTest.kt`.

## 3.2.5 · Build 35

Added **Remove file lock** under **Tools → Remove file lock** and in the active **PDF viewer `⋮` menu**. Save a new unlocked copy (original file untouched) to remove PDF password/permission security (`FPDF_REMOVE_SECURITY`) or strip editing, workbook, sheet, and modify-verifier locks from unencrypted Word, Excel, and PowerPoint OOXML files.

Also includes reliability, performance, accessibility, and safety fixes across the PDF engine, Office engine, document converters, and app UI while keeping all animations and offline guarantees intact.

## 3.2.4 · Build 34

The Paper Studio launcher icon now keeps a white background in light and dark modes. The ribbon fills 70% of the standard visible height, and Android themed icons can use a single-color silhouette.

This release also includes the motion changes from 3.2.3. Open **Settings → Accent, text size and motion** to choose Standard, Quick or Reduced. Try the new transitions when creating a file, switching themes or moving between conversion cards.

## 3.2.2 · Build 32

The Android build number advances from 29 to 32 with the same package and signing certificate. The APK contains new messages about previewing individual copies and spreadsheet formula errors. In the Android 15 emulator, Tools → Search documents offered selection of up to 25 files at a time. See the [build 32 screenshots](README.md#open-read-and-convert).

**Source and guide** — The 3.2.2 release includes the signed APK only. GitHub’s automatic archives contain build 28 application code. The [existing guide](https://github.com/eshwar70/FileYo/blob/v3.1.1-build.29/Guide.md) covers build 29. Matching build 32 source and documentation were unavailable.

## 3.1.1 · Build 29

- **Home opens on recent files.** Use the star and filters to narrow the list. Templates moved to the top-left menu.
- **Start a new file.** Choose **+ New** for Word, Excel, Slides or PDF. Choose **More formats** for other types or a custom filename.
- **Conversions wrap around.** Swipe past JSON to reach PDF, or go back from PDF to JSON. The arrows work both ways.
- **PDF edits cover more layouts.** Edit adjacent text fragments together, replace rotated text and work with more embedded font subsets. Supported upright scans can include margins. Changing a selected word keeps the scan resolution. Native text editing stays available if OCR fails.

**Source availability** — This release supplies the signed APK and user guide. GitHub’s automatic source archives contain the build 28 application code with updated documentation. The matching build 29 source was unavailable.

## 3.1.1 · Build 28

Fixed the missing paint fill in Settings → Appearance. Two palette layers render during the transition. The incoming layer spreads from the tapped segment without a full-screen screenshot. Rapid reselection restarts the transition. Auto may resolve to the current palette. Disabled animations apply changes immediately.

## Earlier builds

The conversion carousel, batch exports, verified saves, version history, hidden secondary tools, search and recent-file gestures predate this fix. See the [user guide](Guide.md) for limits and the [2.2.0 notes](docs/releases/2.2.0.md) for the earlier scanner removal and package size improvements.

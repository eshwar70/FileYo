# FileYo for Android

Open a document from Android’s file picker, edit it offline and save it back to its provider or to a new location. FileYo combines a Kotlin and Jetpack Compose interface with LibreOfficeKit, the Collabora mobile editor and PDFium.

**3.2.2 · Build 32** · [Releases](https://github.com/eshwar70/FileYo/releases) · [Build 29 guide](Guide.md) · [Changes](CHANGELOG.md) · [Build 28 verification](docs/verification.md)

FileYo 3.2.2 updates the offline Android document editor from build 29 to build 32. The APK includes new controls and messages for searching inside up to 100 saved files, previewing individual copies before saving, and checking spreadsheet formula errors. These changes were identified by comparing the APKs. They have not been tested on a phone.

**Source and guide** — The 3.2.2 release includes the signed APK only. GitHub’s automatic archives contain build 28 application code. The [existing guide](https://github.com/eshwar70/FileYo/blob/v3.1.1-build.29/Guide.md) covers build 29. Matching build 32 source and documentation were unavailable.

## What changed in build 29

- **Home opens on recent files.** Use the star and filters to narrow the list. Templates moved to the top-left menu.
- **Start a new file.** Choose **+ New** for Word, Excel, Slides or PDF. Choose **More formats** for other types or a custom filename.
- **Conversions wrap around.** Swipe past JSON to reach PDF, or go back from PDF to JSON. The arrows work both ways.
- **PDF edits cover more layouts.** Edit adjacent text fragments together, replace rotated text and work with more embedded font subsets. Supported upright scans can include margins. Changing a selected word keeps the scan resolution. Native text editing stays available if OCR fails.

## Earlier appearance update in build 28

Open **⋮ → Settings → Appearance** and select **Light**, **Dark**, **AMOLED** or **Auto**. This patch restores the missing paint fill. Settings renders the previous and incoming palettes together and reveals the new one from the tapped segment, without taking a full-screen bitmap. Tap another segment during the transition to start a new fill. Disabled Android animations produce an immediate change. Auto follows the system and can look identical to the current choice. The dark document pages switch is separate, so you can keep pages white in a dark interface.

<p>
<img src="docs/screenshots/FileYo-3.1.1-r3-to-dark.png" width="40%" alt="Dark palette spreading from the Dark segment across light settings">
<img src="docs/screenshots/FileYo-3.1.1-r3-to-light.png" width="40%" alt="Light palette spreading from the Light segment across dark settings">
</p>

*Mid-transition Robolectric captures on simulated Android 15. The two colors in each image show the fill in progress.*

## Working with files

| Task | Support and limits |
| --- | --- |
| Documents, spreadsheets and slides | Edit DOCX, XLSX, PPTX, ODT, ODS and ODP. Start with a blank file or use meeting, budget and project templates. Recheck layout and formulas when exchanging files. |
| Older and specialist formats | Open DOC, XLS, PPT and RTF through the Office engine. Apple iWork imports are limited. XLSB, VSDX, XPS and DXF previews may show only values, text, drawings, metadata or embedded images. |
| PDF and images | Edit selectable text, add annotations and arrange pages. Import existing images. Use Latin OCR to find words in image-only pages. Camera scanning was removed. Font matching is approximate. Never rely on image masking alone for secure redaction. |
| Text and data | Edit plain text, Markdown and CSV. Use search, tags and file actions to find and organize documents. |
| Recents | Hold and drag to reorder. Swipe for sharing or confirmed deletion. Removing a recent entry leaves the file intact and can be undone while the message remains on Home. Eligible app-owned downloads have a five-second deletion countdown. Other providers may delete immediately after confirmation. |
| Controls | The conversion carousel supports swipes and explicit navigation buttons. Appearance uses labeled segments. Hide unused tools collapses fixed groups of secondary commands. Expand them again from the menu. |

Use **Open with** or share a supported file to FileYo from another app. Android decides which choices appear and whether you can set a default. A shared attachment may be read-only.

### Saving and recovery

Manual save is the default. **Auto-save on close** works for individual eligible tabs with persistent write access. Finish annotations first. Temporary grants, conflicting edits, recovery and protected files may require a decision. Timed saving for text, Markdown and CSV is separate from private recovery drafts. Optional history retains 1, 3, 5 or 10 previous versions per file within a shared 100 MB limit. Restore via **Saved versions → Save a copy**. Disabling history leaves prior copies in place.

### Convert files

The carousel starts at **PDF**, followed by **Excel**, **Word**, **Text**, **PowerPoint**, **CSV** and **JSON**. [Conversion.kt](app/src/main/java/dev/offlineoffice/app/doc/Conversion.kt) defines 19 conversions. [ConversionPages.kt](app/src/main/java/dev/offlineoffice/app/ui/ConversionPages.kt) splits Office to PDF into three choices, giving 21 picker actions.

- Export Word, Excel or PowerPoint to PDF. Combine images or render text and Markdown as PDF.
- Extract PDF or image tables to Excel. Import CSV or TSV as text, preserving leading zeros. Unencrypted DOCX body tables become separate text-only sheets. Flatten nested tables first. Formatting and formulas are not reconstructed.
- Convert PDFs to editable Word text, approximate Word tables, Word page images or slide images. Page images keep the visual layout but are not editable paragraphs. Images, text and Markdown can also become Word documents.
- Extract PDF or image text, export PDF tables to CSV, or turn CSV and TSV rows into JSON arrays.

For batches, choose a destination folder and review the verified and failed counts. Retry failures individually. Verified writes compare a SHA-256 digest with the provider's readback. Check important exports in the intended viewer. OCR may miss cells, and encryption, macros, signatures or complex layouts may not survive conversion.

## Install or update

1. Choose **FileYo-3.2.2-arm64-v8a.apk** from Releases for a Galaxy S25 Ultra or compatible ARM64 device running Android 12 or newer. This installer is ARM64 only. Its 92,531,707 bytes are about 92.53 decimal MB. Installed use is higher because the first Office open expands the engine locally. Leave at least 200 MB free after installation plus space for documents.
2. Compare the APK with the release checksum using `shasum -a 256 FileYo-3.2.2-arm64-v8a.apk`. Expect `b8c9906c28d286e657235c302945a749b832592a31cf345919d3ce848c81ca85`.
3. Back up important work, open the APK and review Android’s prompt for the browser or file manager used. Allow that source only if trusted. Revoke the permission afterward. Keep Play Protect enabled.
4. Choose **Update** over an older matching-signed installation of `app.folio.scan`. If Android reports a conflict, check the version and signer. Keep your existing app and private data intact. Uninstalling can erase drafts and history.

## Offline use and troubleshooting

No account, internet permission or camera permission is required. Documents, private working copies and OCR are handled on the device. Android storage providers and sharing destinations can independently use the network. Select local folders for fully offline work. Private session settings do not erase existing drafts.

If Office takes time to open, check free space and let extraction finish. Clearing the engine cache requires another extraction. If a save cannot be verified, use **Save as** in a writable local folder and reopen the result. For recognition errors, use a clear upright image and review names and amounts.

## Build and test the build 28 source

Use Linux, JDK 17, Python 3.11+, SDK 36, Build Tools 35.0.0, NDK 28.2.13676358, XZ with the ARM64 filter and libdeflate. Set JAVA_HOME and ANDROID_HOME. The first build downloads dependencies. The [build guide](docs/BUILD.md) includes standard and compact builds, signing precautions and device checks.

```sh
python3 scripts/engines.py
bash scripts/bridge.sh
bash scripts/pack-office.sh
bash gradlew -PpackedOffice -I checks/force.gradle testReleaseUnitTest
bash gradlew -PpackedOffice -I checks/force.gradle -I checks/ui.gradle :app:testReleaseUnitTest --tests '*HomeTest'
```

See [host checks](checks/), [historical results](checks/results.txt), [contributing](CONTRIBUTING.md) and [security](SECURITY.md). A release build can fall back to a debug key. Never distribute that output as an update.

## License and credits

An independent modification of [Libreon by jainiakhil](https://github.com/jainiakhil/Libreon/tree/f432c99683a5af976a5db41dc64282ab076df8ed), baseline `f432c99683a5af976a5db41dc64282ab076df8ed`. The internal namespace dev.offlineoffice is retained for JNI. FileYo is unaffiliated with Microsoft, Collabora, The Document Foundation or Libreon.

App changes are [GPL-3.0-or-later](LICENSE). Component terms remain in force. Review [dependencies](docs/licenses.md), [notices](licenses/) and [source availability](docs/verification.md) before redistribution.

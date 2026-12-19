# FileYo for Android

Edit Word documents, spreadsheets, presentations and PDFs offline. Open a file from Android’s file picker, make your changes and save a copy. No FileYo account is required.

**[Download FileYo 3.2.2 for ARM64](https://github.com/eshwar70/FileYo/releases/download/v3.2.2/FileYo-3.2.2-arm64-v8a.apk)** · Android 12 or later · 92.53 MB · Build 32

[Release notes](https://github.com/eshwar70/FileYo/releases/tag/v3.2.2) · [Installation](#install-or-update) · [User guide for build 29](Guide.md) · [Changelog](CHANGELOG.md)

## Open, read and convert

<p align="center">
  <img src="docs/screenshots/3.2.2/home.png" width="31%" alt="FileYo Home with recent documents">
  <img src="docs/screenshots/3.2.2/pdf.png" width="31%" alt="A sample coastal survey PDF with a daily distance chart in FileYo">
  <img src="docs/screenshots/3.2.2/convert.png" width="31%" alt="FileYo conversion options">
</p>

**Home** keeps recent files and open tabs together. **PDF** shows the original page alongside editing and annotation tools. **Convert** lets you choose an output format first, then select a source such as Word, Excel, images or EPUB.

## Start a project and review your files

<p align="center">
  <img src="docs/screenshots/3.2.2/drawer.png" width="31%" alt="Templates for meeting notes, a budget, project slides and a daily planner">
  <img src="docs/screenshots/3.2.2/table.png" width="31%" alt="Walking distances and locations in the CSV table preview">
  <img src="docs/screenshots/3.2.2/tools.png" width="31%" alt="Document tools for comparing files, organizing PDFs and searching documents">
</p>

- Open the **top-left menu** for a DOCX, XLSX, PPTX or PDF template.
- Open a CSV and switch between **Text** and **Table** to check how values line up.
- Choose **Tools → Search documents** to select up to 25 files at a time. The same menu offers page comparison, PDF organization and workbook row editing.

*All six screenshots show the published 3.2.2 APK on an Android 15 ARM64 emulator. The coastal survey, checklist and walking distances are sample files.*

## About build 32

FileYo 3.2.2 updates the previous GitHub release, 3.1.1 build 29, using the same signing certificate. We checked installation, launch, sample PDF and text opening, CSV table preview and menu navigation on the emulator. Physical-device upgrades, editing, export and recovery were not tested for this release.

## Install or update

1. Choose **FileYo-3.2.2-arm64-v8a.apk** from Releases for a Galaxy S25 Ultra or compatible ARM64 device running Android 12 or newer. This installer is ARM64 only. Its 92,531,707 bytes are about 92.53 decimal MB. Installed use is higher because the first Office open expands the engine locally. Leave at least 200 MB free after installation plus space for documents.
2. Compare the APK with the release checksum using `shasum -a 256 FileYo-3.2.2-arm64-v8a.apk`. Expect `b8c9906c28d286e657235c302945a749b832592a31cf345919d3ce848c81ca85`.
3. Back up important work, open the APK and review Android’s prompt for the browser or file manager used. Allow that source only if trusted. Revoke the permission afterward. Keep Play Protect enabled.
4. Choose **Update** over an older matching-signed installation of `app.folio.scan`. If Android reports a conflict, check the version and signer. Keep your existing app and private data intact. Uninstalling can erase drafts and history.

## Offline use and troubleshooting

No account, internet permission or camera permission is required. Documents, private working copies and OCR are handled on the device. Android storage providers and sharing destinations can independently use the network. Select local folders for fully offline work. Private session settings do not erase existing drafts.

If Office takes time to open, check free space and let extraction finish. Clearing the engine cache requires another extraction. If a save cannot be verified, use **Save as** in a writable local folder and reopen the result. For recognition errors, use a clear upright image and review names and amounts.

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

- Export Word, Excel or PowerPoint to PDF. Combine images or render text and Markdown as PDF.
- Extract PDF or image tables to Excel. Import CSV or TSV as text, preserving leading zeros. Unencrypted DOCX body tables become separate text-only sheets. Flatten nested tables first. Formatting and formulas are not reconstructed.
- Convert PDFs to editable Word text, approximate Word tables, Word page images or slide images. Page images keep the visual layout but are not editable paragraphs. Images, text and Markdown can also become Word documents.
- Extract PDF or image text, export PDF tables to CSV, or turn CSV and TSV rows into JSON arrays.

For batches, choose a destination folder and review the verified and failed counts. Retry failures individually. Verified writes compare a SHA-256 digest with the provider's readback. Check important exports in the intended viewer. OCR may miss cells, and encryption, macros, signatures or complex layouts may not survive conversion.

## Source availability

The 3.2.2 download is the signed APK. GitHub’s generated source archives contain the **build 28** application code. The [user guide](Guide.md) covers **build 29**. Matching build 32 source and documentation were unavailable. See the [build 28 verification report](docs/verification.md) for historical tests and dependency limitations.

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

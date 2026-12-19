# FileYo 3.2.4 for ARM64 Android

This APK is intended for 64-bit ARM devices running Android 12 or later, including the Galaxy S25 Ultra. Install it over FileYo 3.2.3 with the same signing certificate. Keep backups of important work.

## Paper Studio launcher icon

The full-color icon uses a white background in light and dark modes. The ribbon uses 70% of the standard visible height. Android themed icons may replace the colors with a system tint and show the ribbon silhouette. Launcher masks and scaling vary by device.

## Motion in 3.2.3

In Settings, expand **Accent, text size and motion**. Choose **Standard** for the full transitions or **Quick** for shorter ones. Reduced motion and Android's system animation controls can skip animations. If nothing moves, check both settings. Battery Saver can suppress decorative shimmer.

The New button expands into the creation menu. Appearance changes spread from the option you tap. Swipe the conversion cards horizontally or tap a side preview. Drag files by the handle. A completed circle and tick confirms a successful save.

## Changes in 3.2.2

Document tools now contains Compare documents, Compare pages, PDF organizer, Search documents, Excel rows, Sync copies and Device storage. If you hide unused tools, tap Show more tools. Convert files keeps JSON and Markdown as inputs. Open pictures in read-only preview. Shared plain text can be saved as a text file.

## First Office document

All engine bytes are included. No internet connection or separate download is needed. Leave at least 200 MB free after installation, plus room for your documents. Each new Office engine process expands and verifies the bundled engine. The expanded 161.9 MB copy is unlinked after loading. Android can continue using the blocks until that process exits. Expect slower cold opens. PDF viewing and editing skip this step. The APK size is different from total on-device storage. Runtime files, Android compilation, recovery, copies, optional versions and your documents take additional space.

## What's new in 3.2.1

- Hold the six-dot handle on grid cards to reorder within the current group. Swipe to share or request deletion. Search inside up to 100 recent files. PDF OCR searches up to 20 pages per file. The optional search cache lives in memory until you close search.
- From PDF editing, try Edit table or reflow lines for compatible native text. Create form creates a one-page copy with new fields on a rendered background. In compression, choose Keep interactive objects to avoid flattening supported documents. Keep the original and reopen the result.
- In Word, reopen Outline after changes to refresh headings. In Excel, try fx, Quick chart or Compare documents. Quick chart inserts a picture. Use the engine chart command for an editable chart.
- Supported PPTX decks have selected transitions and local MP4 playback. Object animation timelines are unsupported.
- Choose printed appearance for supported conversions when layout matters more than editability.

## Saving edits

Enable **Settings → Auto-save on close** to save a changed file when you press Back or close its tab. This option defaults to off. Your existing 3.0.0 setting is retained. It applies to individual files with persistent write permission. A temporary grant, protected document, recovered draft, pending annotation or conflicting change can require a decision. Finish PDF annotations with Done. Close edited tabs individually to auto-save. Use Save as for a separate copy.

Home → + New → PDF creates a blank document. For photos you already have, use Convert files → Images to PDF. OCR in the PDF text editor recognizes existing page images offline. FileYo has no camera access.

## Reading and deleting files

* Pages start light independently of the app theme. Enable **Settings → Dark document pages** for dark reading. PDF color inversion is display-only.
* With auto-save off, Back from a changed document prompts you to save, discard or cancel. Finish a pending annotation first if prompted.
* In Recent files, tap **⋮** beside the file. **Remove from recent files** clears its history entry. **Delete file** asks for confirmation before deleting the stored document. The open document menu also offers deletion. This can be permanent. Unsaved edits, permission restrictions or changes to the file can prevent deletion. Use the system Files app if needed.
## Keep PDF alignment

Work from an original or backup. Rescanning a previously distorted PDF cannot recover its original layout.

* **For a digital bill with selectable text**, choose **Edit text** and tap a blue outline. FileYo groups adjacent letters so you can edit a phrase. It tries the original font and offers a substitute when needed. Keep the new text close to the original length. Long replacements may be compressed to fit. Check the result at high zoom.
* **For an image-only scan**, choose **Edit text → OCR → Find words**. Finding words does not rewrite the page. Tap an amber word and correct it. Only that region is cleaned in the scan. The replacement is saved as selectable PDF text that you can edit again via a blue outline. Repeat Find words if needed for another word.
* **Use Save as** to keep the original. Reopen the copy and check it before sharing. Use Undo before saving if a change looks wrong.
* **Rebuild this page** and **Rebuild image-only pages** are optional full reconstructions. They can change fonts, line spacing and alignment. Avoid them for bills, tables and forms.

Offline Latin OCR works best with clean, upright pages containing one full-page image. It may miss words or include nearby lines. Fonts, color, weight and slant are estimated from pixels. Exact font recovery is not guaranteed. Mixed graphics, tiled scans, invisible OCR, scripts outside the model and text inside embedded graphics can limit editing. A targeted edit may increase the saved PDF size if the scan must be re-encoded.

## Settings for 3.1

* **Version history** starts off. Enable it to retain one, three, five or ten earlier versions per file before eligible in-place saves, subject to a shared 100 MB cap. Under **Saved versions**, use **Save a copy** to recover a version. Turning the switch off leaves previous copies in private storage. **Clear versions** removes them. This is independent of deleting a document.
* **Hide unused tools** starts off. It collapses selected secondary commands. Use the menu expansion controls or turn it off to see all tools. This uses fixed groups and does not track how you work.
* **Recovery interval** controls private drafts. **Timed text auto-save** separately writes eligible text, Markdown and CSV files. Office and PDF use manual save or the existing **Auto-save on close** setting.

## Document tools

* Compare saved files for line differences or exact matches. Compare pages for visual changes in PDF and image previews. A match in extracted text does not establish identical formatting. Use the original document to confirm changes.
* Search a selection of local files. Add tags from Recent files. Storage shows private data use.
* Use PDF organizer for selected pages, merging, numbering, watermarks and handouts. In a PDF, **Compress** targets 1, 2 or 5 MB. It writes a separate image PDF in Downloads/FileYo. Targets are estimates. Compression can reduce readability and removes interactive content and protection. OCR can add searchable text. Check results before sharing. Treat image masking as a visual tool. Do not rely on it for confidential redaction or signature validity.

## Convert files

Choose a conversion and files. For batches, select a destination folder. Retry failed items separately. Android providers may need their own connection. Use on-device storage for offline work.

* Export Office files to PDF. Reorder existing photos and set paper, margins and quality before creating a PDF.
* PDF to Word offers editable text or page pictures. Pictures preserve appearance but have no editable paragraphs. PDF to PowerPoint uses slide pictures.
* Extract tables from PDFs and images into Excel. Review column alignment and totals. Recognition can miss cells, especially with faint borders and rotated text. CSV and TSV conversions keep values as text.
* Other choices include image text recognition, plain text to Word, text and Markdown to PDF, and CSV or TSV to Excel.

For important documents, first save a copy and reopen it in the intended reader. Advanced Office objects, tracked edits, macros and encrypted or signed files may change during export.

## Home gestures

* Open ⋮ → Settings → Appearance. The single control offers Light, Dark, AMOLED and Auto. Auto follows Android. Dark uses slate, while AMOLED uses black surfaces and pastel highlights. A wipe spreads from your selection when animations are enabled and a snapshot is available. Document pages stay light by default.
* In Recent or Starred, hold a file and drag vertically. Release to set the new position. Use Reset order to return to the regular sort. The order is local. It never moves the actual files.
* Swipe right at least 28% of the row to share a copy through Android. Swipe left for the deletion prompt. FileYo checks permission and unsaved edits. Confirmed removal shrinks the row. If the storage provider does not permit deletion, use its Files app. Removing a recent entry only forgets the shortcut.
* A circle and check animate on starring a file and after a successful manual save. The star returns after the animation.
* Edit tags to group recent files into collections. The folder chips filter recent entries where Android supplies a parent path.

## New workflows

**Review before saving** is in the open document menu. It compares a temporary copy of your draft with the available original and shows extracted text and metadata. Visual movement, hidden objects and encrypted content may be missed.

**Private session** in Settings hides task previews and skips new recent entries, saved versions and recent copies for files opened in this mode. Recovery and open tabs are retained until you close them. Existing history stays. Private mode is separate from the optional Version history and Auto-save switches.

**Document tools** includes a saved search set of up to 25 selected links, a storage breakdown with cleanup of old shared copies, and Sync copies. Sync runs only on request, compares saved bytes and keeps both versions if they differ. Select on-device locations for offline operation. Files up to 256 MiB each are supported. An Android provider may handle uploads independently. FileYo cannot confirm remote sync.

**Convert files** offers 31 conversion types, including editable Word tables from PDF, PDF to CSV and Markdown to Word. Review the destination and table boundaries before exporting. Use Document tools → Excel rows to enter records or edit eligible workbooks in a separate copy.

**PDF** offers field review, scan fitting, selected-line preservation, bookmark splitting for supported outlines and additional export checks. Scanned page reconstruction and compressed output can change image detail or move content. Keep important originals. PDF protection and certificate validity may be lost after export.

**Other files** include bounded previews for email, EPUB, CBZ, ZIP, some diagram and XPS content, uncompressed TIFF and basic ASCII DXF lines. XLSB shows an inventory. These previews are limited. The coverage workbook lists unsupported variants.

## Changes in build 27

- **Appearance** is under the three-dot menu. The application and paper colors can be set independently. The color choices apply to the app UI. Original document colors, images and Android’s system picker may differ. Auto follows the device’s light or dark theme. Large text and narrow screens can scroll the appearance bar sideways.
- **Convert files** starts with PDF. Swipe horizontally or tap Next and Back for Excel, Word, Text, PowerPoint, CSV, JPG and PNG. Scroll inside a card for more actions. Word to Excel imports each DOCX body table as its own sheet of text. Nested tables and formatting are unsupported. Word has options for editable text, approximate tables or page pictures. The source and destination pickers still support batches. A check appears for a verified conversion. Failed batches offer retry.
- **Save feedback** includes a closing ring and animated tick. Check the destination name and reopen important files. FileYo cannot observe a remote provider’s upload queue.
- **Private search** can keep compact fingerprints for text in saved sets. It checks the source bytes before filtering. Disable indexing to clear it. A fingerprint can reveal information about a file. Keep the switch off for sensitive documents.
- **Sync copies** can remember file and destination links when the provider grants access. Check folder access before syncing again. It does not overwrite a different file with the same name. It runs on request. For completely offline use, select folders stored on the device.
- **Workbook rows** support safe edits on a copy of an eligible XLSX. Protected, merged, validated, calculated and otherwise unsupported cells can be locked. Check formulas in a spreadsheet reader after reopening.
- Review OCR suggestions against the original image. Confidence is an estimate. Text recognition uses the bundled Latin model. Encrypted exports and signed documents need special care. Retain a protected original.
- Specialist file previews are partial. They may show text, metadata, a drawing or an embedded image without reproducing the entire document. The coverage sheet lists limits.

## Paper Studio launcher icon

The full-color icon uses a white background in light and dark modes. The ribbon uses 70% of the standard visible height. Android themed icons may replace the colors with a system tint and show the ribbon silhouette. Launcher masks and scaling vary by device.

## Motion and deletion

- Drag a recent file after holding the row. Let go to keep the new order. A short vertical swipe scrolls. Horizontal swipes offer share and delete.
- Removing a recent entry keeps the file. Tap Undo while the message is visible to restore the entry. Leaving Home ends that opportunity.
- Deleting a file affects the document itself. For eligible app-owned Downloads, the confirmation starts a five-second countdown. Tap Undo before it expires to keep the file. Provider deletes can be permanent immediately after confirmation.
- Use the search icon to expand the search field. Matching names and tags are highlighted.
- Transitions use Android’s display clock. Android animation settings affect the effects. Some effects are also reduced in battery saver. The app does not force a refresh rate.

## Changes in build 28

Go to ⋮ → Settings → Appearance. Choose Light, Dark, AMOLED or Auto. The selected palette spreads from the button across Settings. A new selection starts a fresh fill, even during an earlier change. Auto can match the current palette. When Android animations are disabled the selection takes effect immediately.

## Files first and PDF editing in build 29

Open the top-left menu for Meeting notes, Monthly budget, Project update and Daily planner. Choose + New for a blank file. Use the star to toggle favorites. Tap Recent for recently closed files and open tabs. The filter icon holds document types, folders and tags. Swipe right to share or left to request deletion.

PDF editing can now handle some pages with margins around an upright scan. The original scan resolution is retained when a selected word is changed. Native text remains available if the optional OCR operation fails. Adjacent text fragments can be edited as a unit. Subset font checks also consider glyphs used by the identical font on adjacent pages.

Use a copy and review changes before replacing important documents. Support is limited for text inside nested drawings, outlined text, encrypted documents, rotated or tiled scans, non-Latin OCR, missing font glyphs and complex layouts. OCR is not an exact reconstruction of an original font.

## Build 29

- Tap **+ New** for Word, Excel, Slides or PDF. Choose **More formats** for other file types or a custom filename. The button expands into the panel over 250 ms. Android handles choosing where to save.
- Open **Templates** from the top-left menu. Recent files are the focus of Home. Use the filter and star controls to narrow the list.
- Swipe past JSON to return to PDF. Swipe back from PDF for JSON. The arrow buttons also wrap.
- PDF text editing handles more split text, rotated replacements, and shared font subsets. If the file lacks a glyph, try a different font where offered. Review the saved copy before replacing the original.

## What's new in version 3.2.0, build 30

- **Home** — Open Recent to switch between list and grid or toggle thumbnails. Grid groups starred documents and dates. Grid drag stays within a group. Tap the thumbnail for a larger preview. A missing thumbnail can mean the provider is unavailable or an Office file lacks an embedded cover. The memory cache holds up to 8 MiB.
- **Select files** — Open the file menu for selection, then share or star multiple entries. Search can inspect up to 100 supported recent files on request.
- **Appearance** — In Settings, expand Accent, text size and motion to choose Mint, Blue, Lilac or Wallpaper. Use Reduced for fewer effects or Quick for shorter transitions. Theme and document color remain independent.
- **Resume reading** — Restore positions in recently closed PDFs and text files. Office attempts to restore the last page, sheet or slide and zoom. It cannot restore the exact caret. Turn it off in Settings to start at the beginning when reopening a closed document. Private sessions skip recent history.
- **PDF** — Review suspected blank or duplicate pages before removal. Matches compare small rendered images, so always inspect the originals. Pen-only ink accepts a stylus, with pressure grouped into three widths. Use the comparison slider to inspect supported text edits. Automatic preview is limited to small unprotected documents.
- **Office** — During editing use Find a tool to search formatting and document commands. On spreadsheets, select a range and choose Σ Stats. It uses plain decimal numbers from the selection and lists how many values were skipped. Tap Sum, Average or Count to copy. In slide decks, Play creates a temporary PDF for a static presentation. Use the laser and tap the center for controls. Selected transitions and MP4 files are supported in 3.2.1.
- **Convert** — Find searches 31 conversion choices grouped into 8 outputs. Pin favorites and optionally preview single copies before saving. A preview may contain only an excerpt or a first page. Some file types cannot open automatically.
- **Export limits** — DOCX outlines and slide conversions use text and headings. Spreadsheet exports are limited to supported visible sheets. EPUB export supports small unencrypted UTF-8 text chapters. Image format support depends on device codecs. The emergency PDF text writer supports printable ASCII, line breaks and tabs with simplified formatting.

In build 30, conversion history is optional and holds up to 20 verified route names with their times. Private mode pauses and hides history. Choose a quality level for supported image conversions. Compare documents can also list cell differences in simple XLSX files.

Extract original JPEGs handles a limited set of unencrypted PDFs. The exported bytes may include hidden or cropped portions of images and embedded metadata. Check before sharing. Always keep the source and review sensitive exports independently.

Check **Alignment guides** when fitting scan text to its original position. Guides appear only on the edited side of the preview.

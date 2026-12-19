# FileYo 3.1.1 for ARM64 Android

This APK is intended for 64-bit ARM devices running Android 12 or later, including the Galaxy S25 Ultra. Install it over FileYo 3.1.0 or 3.1.1 builds 26 through 28 with the same signing certificate. Keep backups of important work.

## First Office document

All engine bytes are included. No internet connection or separate download is needed. Leave at least 200 MB free after installation, plus room for your documents. The first Word, Excel or PowerPoint open unpacks the engine into private storage and takes longer. FileYo verifies the engine before loading it. Android can clear this cache. If that happens, Office will prepare it again from the installed APK. PDF viewing and editing do not need this step.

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
* Inspect a document for details and possible invoice lines. Search a selection of local files. Add tags from Recent files. Storage shows private data use.
* Edit a picture and export a new PNG, JPEG or PDF. The editor works at a maximum edge of 1,800 pixels. Keep your original for full resolution.
* Use PDF organizer for selected pages, merging, numbering, watermarks and handouts. In a PDF, **Compress** targets 1, 2 or 5 MB. It writes a separate image PDF in Downloads/FileYo. Targets are estimates. Compression can reduce readability and removes interactive content and protection. OCR can add searchable text. Check results before sharing. Treat image masking as a visual tool. Do not rely on it for confidential redaction or signature validity.

## Convert files

Choose a conversion and files. For batches, select a destination folder. Retry failed items separately. Android providers may need their own connection. Use on-device storage for offline work.

* Export Office files to PDF. Reorder existing photos and set paper, margins and quality before creating a PDF.
* PDF to Word offers editable text or page pictures. Pictures preserve appearance but have no editable paragraphs. PDF to PowerPoint uses slide pictures.
* Extract tables from PDFs and images into Excel. Review column alignment and totals. Recognition can miss cells, especially with faint borders and rotated text. CSV and TSV conversions keep values as text.
* Other choices include image text recognition, plain text to Word, text and Markdown to PDF, and CSV or TSV to JSON.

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

**Convert files** offers 19 conversion types, including editable Word tables from PDF, PDF to CSV and Markdown to Word. Review the destination and table boundaries before exporting. For Excel row entry or mail merge, open Templates & mail merge. Row entry creates a new workbook. It does not change existing Excel rows.

**PDF** offers field review, scan fitting, selected-line preservation, bookmark splitting for supported outlines and additional export checks. Scanned page reconstruction and compressed output can change image detail or move content. Keep important originals. PDF protection and certificate validity may be lost after export.

**Other files** include bounded previews for email, EPUB, CBZ, ZIP, some diagram and XPS content, uncompressed TIFF and basic ASCII DXF lines. XLSB shows an inventory. These previews are limited. The coverage workbook lists unsupported variants.

## Changes in build 27

- **Appearance** is under the three-dot menu. The application and paper colors can be set independently. The color choices apply to the app UI. Original document colors, images and Android’s system picker may differ. Auto follows the device’s light or dark theme. Large text and narrow screens can scroll the appearance bar sideways.
- **Convert files** starts with PDF. Swipe horizontally or tap Next and Back for Excel, Word, Text, PowerPoint, CSV and JSON. Scroll inside a card for more actions. Word to Excel imports each DOCX body table as its own sheet of text. Nested tables and formatting are unsupported. Word has options for editable text, approximate tables or page pictures. The source and destination pickers still support batches. A check appears for a verified conversion. Failed batches offer retry.
- **Save feedback** includes a closing ring and animated tick. Check the destination name and reopen important files. FileYo cannot observe a remote provider’s upload queue.
- **Private search** can keep compact fingerprints for text in saved sets. It checks the source bytes before filtering. Disable indexing to clear it. A fingerprint can reveal information about a file. Keep the switch off for sensitive documents.
- **Sync copies** can remember file and destination links when the provider grants access. Check folder access before syncing again. It does not overwrite a different file with the same name. It runs on request. For completely offline use, select folders stored on the device.
- **Workbook rows** support safe edits on a copy of an eligible XLSX. Protected, merged, validated, calculated and otherwise unsupported cells can be locked. Check formulas in a spreadsheet reader after reopening.
- Review OCR suggestions against the original image. Confidence is an estimate. Text recognition uses the bundled Latin model. Encrypted exports and signed documents need special care. Retain a protected original.
- Specialist file previews are partial. They may show text, metadata, a drawing or an embedded image without reproducing the entire document. The coverage sheet lists limits.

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

# FileYo 1.5.0

Install one APK over your existing FileYo 1.4.0 or Folio Scan installation with the same signature. Choose ARM64 for the Galaxy S25 Ultra. The universal APK additionally supports x86-64. Both require Android 12 or newer.

## Scan and choose what to save

1. Tap **Create PDF** and grant camera access. Keep all four paper edges in view with a little space around them. Use pinch, minus, plus or the zoom ratio to reset. Tap the preview to focus.
2. Take each photo. **Auto crop** looks for page edges and straightens the image. Tap it to switch to **Full frame** for a photo or borderless original. Cropped images smaller than 1,600 pixels on their longest side are enlarged by up to 1.5× during perspective correction. Enlarging does not restore missing detail.
3. Tap **Done** to review the pages. If **Settings → Auto-save scans** is enabled, Done saves immediately after queued pages finish. Tap the **Review** thumbnail instead to check the pages first.
4. Use **Previous** and **Next** to inspect each page. Choose **Edit edges**, drag each of the four circles onto the paper corners, then tap **Apply**. **Reset** restores the current crop, **Auto** recalls the detected corners and **Full frame** selects the whole photograph. You can expand a crop because the original remains available until the scan is closed.
5. **Delete** removes the selected scan page after confirmation. **Add page** returns to the camera. Choose **Save PDF** to save a dated PDF in **Downloads/FileYo** and open it. On Back or Close, select **Save PDF**, **Discard** or **Cancel**. Back while adjusting edges cancels those adjustments first.

The default is to review before saving. Scanning uses temporary app-private files for original photos and previews. These are cleaned up when the session ends. Android can clear the cache under storage pressure. After an abrupt interruption, cached drafts may remain until cleanup. No camera photos are added to the gallery. No existing downloads are automatically deleted.

The visible page comes from the photo. Bundled Latin OCR adds searchable words where possible. Unsupported characters stay visible in the image. Check fine print and names. When lighting or contrast hides an edge, use **Edit edges** or retake the photo against a contrasting background.

## Reading and deleting files

* Pages start light independently of the app theme. Enable **Settings → Dark document pages** for dark reading. PDF color inversion is display-only.
* Back from a changed document prompts you to save, discard or cancel. Finish a pending annotation first if prompted.
* In Recent files, tap **⋮** beside the file. **Remove from recent files** clears its history entry. **Delete file** asks for confirmation before deleting the stored document. The open document menu also offers deletion. This can be permanent. Unsaved edits, permission restrictions or changes to the file can prevent deletion. Use the system Files app if needed.
## Keep PDF alignment

Work from an original or backup. Rescanning a previously distorted PDF cannot recover its original layout.

* **For a digital bill with selectable text**, choose **Edit text** and tap a blue outline. Folio groups adjacent letters so you can edit a phrase. It tries the original font and offers a substitute when needed. Keep the new text close to the original length. Long replacements may be compressed to fit. Check the result at high zoom.
* **For an image-only scan**, choose **Edit text → Scan → Find words**. Finding words does not rewrite the page. Tap an amber word and correct it. Only that region is cleaned in the scan. The replacement is saved as selectable PDF text that you can edit again via a blue outline. Repeat Find words if needed for another word.
* **Use Save as** to keep the original. Reopen the copy and check it before sharing. Use Undo before saving if a change looks wrong.
* **Rebuild this page** and **Rebuild image-only pages** are optional full reconstructions. They can change fonts, line spacing and alignment. Avoid them for bills, tables and forms.

Offline Latin OCR works best with clean, upright pages containing one full-page image. It may miss words or include nearby lines. Fonts, color, weight and slant are estimated from pixels. Exact font recovery is not guaranteed. Mixed graphics, tiled scans, invisible OCR, scripts outside the model and text inside embedded graphics can limit editing. A targeted edit may increase the saved PDF size if the scan must be re-encoded.

## Convert files

Choose **Convert files** below **Open file**. Pick a conversion, select the source and save to a new destination.

* **Office to PDF** exports Word, Excel or PowerPoint documents. Check pagination and fonts before distributing.
* **Images to PDF** combines up to 12 images, one per page.
* **Images to Word** turns Latin text from photos into an editable DOCX.
* **PDF to Word** extracts selectable text. For scans, use a copy and rebuild the image-only pages first.

Word conversion preserves text and page breaks. It does not reproduce page design, images or table grids. Keep the original for visual fidelity. The app requires no account or network connection. Cloud storage providers in the Android picker may need their own connection.

# FileYo dependencies

FileYo is a modified build of Libreon under [GPL-3.0-or-later](../LICENSE). The component list below is adapted from Libreon. The engine notices are also bundled with this source package in [licenses](../licenses) and in the app assets.

See the [additional notices](notices/NOTICE.md).

## Runtime

The scanner uses Google ML Kit Text Recognition 16.0.1 under [Google’s terms](https://developers.google.com/ml-kit/terms). The SDK is fetched at build time.

| Library | Use | License | Notes |
|---|---|---|---|
| LibreOffice core (via LibreOfficeKit) | docx/xlsx/pptx engine | MPL-2.0 (some files dual MPL-2.0 / LGPL-3.0+) | Bundled externals each carry their own license (e.g. ICU: Unicode, Boost: BSL-1.0, libxml2: MIT, HarfBuzz: MIT, cairo: MPL-1.1/LGPL-2.1, NSS: MPL-2.0); the full list is generated from the LOK build in M0 |
| Collabora Online browser front-end | Office editing UI in a local WebView | MPL-2.0 | Only local assets; online-only features stripped |
| librevenge, libodfgen, libetonyek, libvisio (bundled with LibreOffice) | Apple Pages/Numbers/Keynote import (read-only); Visio import is part of the Collabora build | MPL-2.0 / LGPL-2.1+ dual licence | Built from the bundled tarballs in the LibreOffice tree |
| PDFium (via bblanchon/pdfium-binaries) | PDF render, forms, save | BSD-3-Clause / Apache-2.0 | Includes FreeType (FTL), libjpeg-turbo (IJG/BSD), OpenJPEG (BSD-2), lcms2 (MIT), zlib (zlib); binaries packaging is MIT |
| AndroidX CameraX 1.4.2 and ExifInterface 1.3.2 | Camera preview, photo capture and JPEG orientation | Apache-2.0 | Scanner only |
| commonmark-java 0.24.0 (`commonmark`, `commonmark-ext-gfm-tables`, `commonmark-ext-gfm-strikethrough`, `commonmark-ext-task-list-items`) | Markdown → HTML for the preview | BSD-2-Clause | Pure Java, no transitive dependencies |
| Kotlin stdlib, kotlinx.coroutines | Language/runtime | Apache-2.0 | |
| AndroidX (Compose, Material 3, Activity, Lifecycle, Room, DataStore, WebKit) | UI and persistence | Apache-2.0 | |


## Test tools

The test suites use JUnit 4.13.2 and optionally Robolectric 4.16.1. The independent file checks use python-docx, python-pptx, openpyxl and PyMuPDF. These tools are separate from the installed application.

## On-device recognition

This build includes [Google ML Kit text recognition](https://developers.google.com/ml-kit/vision/text-recognition/v2/android), bundled Latin model 16.0.1. See [ML Kit terms](https://developers.google.com/ml-kit/terms) for this separate dependency.

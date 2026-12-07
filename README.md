# PDF Creator — offline native Android PDF toolkit

A genuinely native Android application (Kotlin + Jetpack Compose, no WebView anywhere) that
creates, converts, edits, secures and manages PDF documents **entirely on device**. The
manifest declares **no `INTERNET` permission**, so the app physically cannot phone home.

Design language follows the supplied UI reference (light surfaces `#F7F9FC`, primary blue
`#1677E8`, rounded cards, soft shadows, blue full-width primary buttons, four-tab bottom
navigation) and the feature organisation of PDF24 Tools.

---

## 1. What is implemented (verified by tests / build)

| Area | Tools | Status |
|---|---|---|
| Create | Images → PDF (original quality engine), Text → PDF | ✅ implemented |
| Organize | Merge (with bookmarks), Split (9 modes), Organize/reorder, Remove, Extract, Extract range, Duplicate, Rotate, Insert blank pages, Page-size adjustment | ✅ implemented |
| Optimize | Compress (real image resampling + re-encode + metadata strip, custom DPI/quality), Optimize hub, Flatten forms, Linearize, Remove metadata | ✅ implemented |
| Edit | Add text, Add image, Watermark (text), Sign (drawn signature), Page numbers, Header & footer, Redact (**destructive content-stream removal**), Crop, Edit workspace with undo/redo | ✅ implemented |
| Convert | PDF → Images (JPG/PNG/WEBP, 72–600 DPI, page ranges), PDF → Text, Extract embedded images | ✅ implemented |
| Secure | Protect (AES/RC4 128-bit + permission flags), Unlock (authorised password), Metadata editor, Remove metadata | ✅ implemented |
| Advanced | PDF information/inspection, Bookmarks (write outline), Compare (structure), Form filling (AcroForm), Overlay PDFs | ✅ implemented |
| System | File manager (open/rename/delete/share/search/sort/multi-select), Recent, Favorites, Settings, 6 languages, light/dark/system theme, persistent defaults | ✅ implemented |

Everything listed above is wired to a real engine and a real screen. Nothing in the catalogue is
a stub. The one honest limitation is OCR (see §7).

### Explicitly **not** shipped
* **OCR** — no ML Kit / Tesseract model is bundled (models add 10–20 MB and require bundling
  decisions). PDF → Text therefore works only on documents that already contain a text layer.
* **PDF → Word / Excel / HTML, PDF/A conversion** — no reliable offline engine; not advertised in
  the UI, and not marked as available in the tool catalogue.
* **Cloud import/export** — intentionally excluded (offline-first requirement).

---

## 2. Original-quality Images → PDF (the priority requirement)

`ImageToPdfEngine` implements a lossless-first pipeline:

1. **Pixel dimensions are never reduced.** DPI only changes the physical page footprint
   (`pixels ÷ DPI × 72` points). A 4000×3000 image stays 4000×3000 at any DPI setting.
2. **JPEG is embedded byte-for-byte.** `JPEGFactory.createFromStream()` places the original
   DCT stream into the PDF; the embedded bytes are identical to the source file.
3. **PNG keeps alpha.** Embedded through `LosslessFactory` with an SMask; never converted to
   JPEG.
4. **EXIF orientation** is respected (rotation/flip matrix), and the per-image rotate buttons in
   the UI feed the same pipeline.
5. Chunked region decoding (`BitmapRegionDecoder` helper in `ImageCodec`) supports very large
   images without loading the full bitmap twice.
6. `ORIGINAL_QUALITY` mode is the default; `FIT_IMAGE_TO_PAGE` / `FIT_PAGE_TO_IMAGE` / custom
   layouts are opt-in, and even then the embedded pixels are unchanged.

`ImageToPdfOptions.isLossless` exposes this contract to the UI, which shows the
"Original Quality — original pixels, original encoding, no downsampling" label only when it holds.

Tests that pin the behaviour: `ImageToPdfQualityTest` (JVM) and `ImageToPdfInstrumentedTest`
(device, uses real Bitmaps + `PDFRenderer`).

---

## 3. Redaction is real

`PageRedactor` parses the page content stream (`PDFStreamParser`), tracks the graphics state
(CTM, text matrix, font size), drops every text-showing operator, vector rectangle and XObject
invocation that intersects the marked rectangle, then rewrites the **entire** content stream in
`AppendMode.OVERWRITE` with a solid black rectangle. Because the operators no longer exist in the
file, the text cannot be extracted or copied from the output — it is not a black overlay.
Covered by `redaction removes text from the output content stream`.

---

## 4. Architecture

```
com.arena.pdfcreator
├── core/            Result types, progress + cancellation, PDF/image models
├── pdf/             Engine layer (PDFBox-Android): ImageToPdf, Merge, Split, PageOps,
│                    Compress, PdfToImages, Edit, PageRedactor, Security, Extract,
│                    PageNormalizer, AdvancedEngines (bookmarks/form/overlay)
├── file/            FileStore: SAF import, publishing, temp workspaces, exports
├── database/        Room (documents, history, tool favorites)
├── datastore/       DataStore preferences (language, theme, defaults)
├── domain/          DocumentRepository (single source of truth)
├── di/              Hilt modules
└── ui/
    ├── theme/       Colour tokens, typography, PdfCreatorTheme
    ├── designsystem Reusable cards, buttons, headers, dialogs, empty states
    ├── i18n/        AppStrings for en/bn/ar/es/fr/de + composition local
    ├── navigation/  Routes, ToolCatalog, AppNavHost
    ├── shell/       Bottom navigation
    ├── home/        Dashboard, tool directory, More
    ├── tools/       One screen + view model per tool family
    ├── filemanager/ File manager
    ├── settings/    Settings, language, appearance, about, privacy
    └── preview/     PDF preview
```

* **MVVM + Clean separation** — Compose screens never touch PDFBox; `BaseToolViewModel` /
  `SinglePdfToolViewModel` own progress, cancellation, history and error mapping.
* **Coroutines + Flow** everywhere; all heavy work on `Dispatchers.IO`.
* **No work on the main thread**, progress dialogs with cancel for every long operation.
* Original user files are never modified: engines read a working copy and write a new file.

---

## 5. Build

```bash
# Requirements: JDK 17, Android SDK 34
./gradlew :app:assembleDebug        # debug APK
./gradlew :app:testDebugUnitTest    # JVM engine tests
./gradlew :app:assembleRelease      # unsigned release APK
./gradlew :app:bundleRelease        # AAB
```

CI (`.github/workflows/android-ci.yml`) runs unit tests, assembles debug + release and lints on
every push to an `arena/**` branch.

`local.properties` must contain `sdk.dir=...` when building from Android Studio.

---

## 6. Dependencies & licences

| Dependency | Licence | Purpose |
|---|---|---|
| Apache PDFBox-Android 2.0.27.0 (`com.tom-roush:pdfbox-android`) | Apache 2.0 | all PDF parsing/writing |
| AndroidX Core/Activity/Lifecycle/Navigation/Compose/Material3 | Apache 2.0 | UI + platform integration |
| Hilt 2.51.1 | Apache 2.0 | dependency injection |
| Room 2.6.1 | Apache 2.0 | local persistence |
| DataStore 1.1.1 | Apache 2.0 | preferences |
| WorkManager 2.9.0 | Apache 2.0 | background scheduling |
| kotlinx-coroutines 1.8.1 | Apache 2.0 | concurrency |
| JUnit4, Truth, Robolectric, MockK (tests only) | EPL/Apache | testing |

No analytics, no ad SDKs, no network libraries.

---

## 7. Known limitations (documented, not hidden)

* OCR is not bundled — PDF → Text requires an existing text layer.
* Standard PDF base-14 fonts are Latin-1; non-Latin text added by the editor is substituted with
  `?` (embedded-font support for CJK/Bengali/Arabic glyphs is future work).
* Compress cannot beat a file that contains no raster images; when the output would be larger the
  app keeps the new file but reports `NOT_SUPPORTED` as a warning.
* Compare reports structural differences (page count, geometry, metadata), not a pixel diff.
* Linearize performs a clean rewrite with object streams; full byte-offset linearization hints are
  not written.

---

## 8. Testing

* `PageRangeTest` — parsing, odd/even, equal parts, chunking, validation.
* `PdfEngineInstrumentationTest` — merge order/content, split modes, page removal/reorder/rotate,
  blank insertion, protection + password enforcement, unlock, metadata write/remove, compression
  readability, edit overlays, **redaction content removal**, flatten, linearize, inspection,
  A4 normalization, output-naming collision safety, PDF header sniffing.
* `ImageToPdfQualityTest` — pixel-dimension preservation, DPI independence, JPEG stream identity.
* `app/src/androidTest` — Compose UI tests for the dashboard, tool navigation, settings, language
  and theme switching (run with `./gradlew connectedDebugAndroidTest` on a device/emulator).

Report of what was verified where: see `IMPLEMENTATION_REPORT.md`.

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
| Create | Images → PDF (original quality engine), Text → PDF (embedded Unicode fonts) | ✅ implemented |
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

1. **Pixel dimensions are never reduced and images are never silently downsampled.**
   `ImageCodec.decodeFull()` contains no subsampling path at all. DPI only changes the
   physical page footprint (`pixels ÷ DPI × 72` points): a 4000×3000 image is embedded as
   4000×3000 at any DPI setting.
2. **JPEG is embedded byte-for-byte.** `JPEGFactory.createFromStream()` places the original
   DCT stream into the PDF; a test extracts the embedded stream and asserts it is
   byte-identical to the source file.
3. **PNG keeps alpha.** Embedded losslessly with a soft mask (`SMask`); never re-encoded to
   JPEG. `decodeFull()` explicitly requests an alpha-capable decode and marks alpha-capable
   formats as having alpha, so transparency from a transparent PNG/WebP is not dropped.
4. **EXIF orientation** is honoured (rotation/flip), and the per-image rotate buttons in the
   UI feed the same pipeline.
5. **Very large images stay lossless.** If a single full-resolution decode does not fit,
   `decodeStripsAssembled()` rebuilds the full-resolution bitmap region-by-region so the
   guaranteed result is untouched resolution. Above 6 MP the embed is written **row by row**
   into a Flate stream that PDFBox spills to its scratch file, keeping peak memory near a
   single row buffer instead of several whole-image copies.
6. **Genuine limits are reported, not hidden.** Beyond ~120 MP a lossless decode cannot be
   guaranteed on a phone, so the engine raises a clear `OUT_OF_MEMORY` error explaining that
   embedding without downsampling is impossible. It never degrades the image silently.
7. `ORIGINAL_QUALITY` mode is the default; `FIT_IMAGE_TO_PAGE` / `FIT_PAGE_TO_IMAGE` / custom
   layouts are opt-in, and even then the embedded pixels are unchanged.

`ImageToPdfOptions.isLossless` exposes this contract to the UI, which shows the
"Original Quality — original pixels, original encoding, no downsampling" label only when it holds.

Tests that pin the behaviour:

* `ImageToPdfQualityTest` (JVM, drives the **real** `ImageToPdfEngine.create()` against
  pre-encoded JPEG/PNG fixtures) — byte-identical JPEG stream, lossless PNG, DPI independence
  at 72/96/150/200/300/600, rotation page geometry, EXIF detection, full-resolution large-image
  embed, streamed large-image embed, page count for 1/2/3/9 images per page including the
  incomplete final group, and output integrity with unchanged source files.
* `ImageToPdfDeviceQualityTest` (instrumentation, **executed on an API 30 emulator** in CI) —
  real PNG alpha as an `SMask`, 90°/180°/270° rotation at full resolution, EXIF rotation
  applied, byte-identical JPEG on device, and Bengali text embedded + extractable.

**Why the split:** Robolectric's `BitmapFactory` never reports `hasAlpha()`, so no `SMask` can
exist on the JVM, and its `Bitmap.createBitmap(…, matrix, …)` reports mapped bounds without
carrying pixel data, so a rotated embed cannot be verified there. Those assertions therefore
run on a device rather than being faked in the JVM suite.

---

## 3. Unicode text support (Bengali / Arabic / Latin)

The editor no longer uses PDF Base-14 fonts for non-Latin script.

* Three **SIL Open Font License** Noto fonts are bundled in `app/src/main/assets/fonts`
  (Latin, Bengali, Arabic) together with their `OFL.txt` licence.
* `UnicodePdfText` embeds them as CID Type0 fonts with a **ToUnicode CMap**, so text is both
  rendered correctly in external viewers and stays selectable/extractable.
* The Noto **script** fonts do not contain the Latin block (verified glyph-by-glyph), so text
  is segmented into per-codepoint script runs and each run is drawn with the font that owns it.
  Mixed input such as `Hello বাংলা World 123` therefore renders correctly.
* Arabic/Hebrew runs are reordered for visual display (right-to-left layout at run level).
* Applied to **Add text, Watermark, Page numbers, Header & footer** (all via `EditEngine`) and to
  **Text → PDF** (`UnicodePdfText.writePlainTextPdf`) with line wrapping and pagination.
* Pure Latin-1 text keeps the original Base-14 path, so existing output is unchanged.
* Bookmark/outline titles are no longer Latin-1 sanitised (PDF outlines are UTF-16), so Bengali
  bookmark titles survive.
* **Unsupported characters are never replaced with `?`.**

Tested with real Bengali text — `বাংলা ভাষায় PDF তৈরি এবং সম্পাদনা` — through the real engines, then
re-extracted from the produced PDF (`UnicodePdfTextTest`, JVM) and on a device
(`ImageToPdfDeviceQualityTest`). A `?` substitution fails those assertions.

**Shaping limitation (documented, not hidden):** PDFBox maps codepoints through the font cmap
and does not apply OpenType GSUB/GPOS shaping. Bengali conjuncts and Arabic ligatures are
present, legible and extractable, but are **not typographically joined**.

---

## 4. Redaction is real

`PageRedactor` parses the page content stream (`PDFStreamParser`), tracks the graphics state
(CTM, text matrix, font size), drops every text-showing operator, vector rectangle and XObject
invocation that intersects the marked rectangle, then rewrites the **entire** content stream in
`AppendMode.OVERWRITE` with a solid black rectangle. Because the operators no longer exist in the
file, the text cannot be extracted or copied from the output — it is not a black overlay.
Covered by `redaction removes text from the output content stream`.

---

## 5. Architecture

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

## 6. Build

```bash
# Requirements: JDK 17, Android SDK 34
./gradlew :app:assembleDebug        # debug APK
./gradlew :app:testDebugUnitTest    # JVM engine tests
./gradlew :app:assembleRelease      # unsigned release APK
./gradlew :app:bundleRelease        # AAB
```

CI (`.github/workflows/android-ci.yml`) runs on every push to an `arena/**` branch and on pull
requests. Every gate is real — a failure fails the workflow:

1. unit tests (`:app:testDebugUnitTest`)
2. debug APK + instrumented-test compilation (`:app:assembleDebug :app:assembleDebugAndroidTest`)
3. release APK assembly (`:app:assembleRelease`)
4. lint (`:app:lintDebug`, parsed from the XML report; fails on Error/Fatal)
5. offline check of the **merged** manifest (fails if `INTERNET` is present)

Compile errors and failing tests are promoted to GitHub check annotations
(`scripts/ci-report.py`, `scripts/ci-annotate-tests.py`). Build artifacts upload only after the
build succeeds. A separate best-effort job runs the instrumentation suite on an API 30 emulator
and reports whether it actually executed.

`local.properties` must contain `sdk.dir=...` when building from Android Studio.

---

## 7. Dependencies & licences

| Dependency | Licence | Purpose |
|---|---|---|
| Apache PDFBox-Android 2.0.27.0 (`com.tom-roush:pdfbox-android`) | Apache 2.0 | all PDF parsing/writing |
| Noto Sans, Noto Sans Bengali, Noto Sans Arabic (bundled TTF) | **SIL Open Font License 1.1** | embedded Unicode text (§3); licence text shipped in `assets/fonts/OFL.txt` |
| AndroidX Core/Activity/Lifecycle/Navigation/Compose/Material3 | Apache 2.0 | UI + platform integration |
| Hilt 2.51.1 | Apache 2.0 | dependency injection |
| Room 2.6.1 | Apache 2.0 | local persistence |
| DataStore 1.1.1 | Apache 2.0 | preferences |
| WorkManager 2.9.0 | Apache 2.0 | background scheduling |
| kotlinx-coroutines 1.8.1 | Apache 2.0 | concurrency |
| JUnit4, Truth, Robolectric, MockK (tests only) | EPL/Apache | testing |

No analytics, no ad SDKs, no network libraries.

---

## 8. Known limitations (documented, not hidden)

* OCR is not bundled, and the tool is deliberately **not** advertised in the catalogue (a
  non-functional tool must not be shown). PDF → Text requires an existing text layer.
* **No OpenType shaping.** Bengali conjuncts and Arabic ligatures are embedded, legible and
  extractable, but not typographically joined — see §3.
* **CJK is not covered.** The three bundled Noto fonts cover Latin, Bengali and Arabic. Other
  scripts are not embedded; they are not silently turned into `?` on the Unicode path, but a
  script with no bundled font will not render as intended.
* **~120 MP lossless decode ceiling.** Above it the app reports a clear error instead of
  silently downsampling (by design — see §2 point 6).
* Compress cannot beat a file that contains no raster images; when the output would be larger the
  app keeps the new file but reports `NOT_SUPPORTED` as a warning.
* Compare reports structural differences (page count, geometry, metadata), not a pixel diff.
* Linearize performs a clean rewrite with object streams; full byte-offset linearization hints are
  not written.

---

## 9. Testing

Current suite (all green in CI):

* `PageRangeTest` — parsing, odd/even, equal parts, chunking, validation.
* `PdfEngineInstrumentationTest` — merge order/content, split modes, page removal/reorder/rotate,
  blank insertion, protection + password enforcement, unlock, metadata write/remove, compression
  readability, edit overlays, **redaction content removal**, flatten, linearize, inspection,
  A4 normalization, output-naming collision safety, PDF header sniffing.
* `ImageToPdfQualityTest` — the real `ImageToPdfEngine` end to end: byte-identical JPEG stream,
  lossless PNG, DPI independence, rotation geometry, EXIF detection, full-resolution and streamed
  large-image embeds, page count/grouping for 1/2/3/9 images per page plus incomplete final groups,
  and output integrity.
* `UnicodePdfTextTest` — Bengali/Arabic/mixed-script text round-trips through the real engines and
  real PDF text extraction (never `?`), for text, watermark, header/footer, page numbers,
  Text → PDF and bookmark titles.
* `ImageReorderTest` — drag-and-drop ordering semantics (move to start/middle/end, no-op drop,
  out-of-range ignored, add/remove after reorder, per-image rotation follows the image).
* `ToolCatalogTest` — unique ids/routes, all categories populated, search, and that no
  non-functional OCR tool is advertised.
* `app/src/androidTest` (executed on an API 30 emulator in CI):
  `DashboardUiTest` (Compose UI), `ImagesToPdfDragReorderInstrumentedTest` (real long-press drag
  gesture) and `ImageToPdfDeviceQualityTest` (alpha `SMask`, 90/180/270 rotation, EXIF, JPEG byte
  identity and Bengali text on a real Android runtime).

Report of what was verified where: see `IMPLEMENTATION_REPORT.md`.

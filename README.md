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
| Create | Images → PDF (original quality engine, **no image-count limit**), Text → PDF (embedded Unicode fonts) | ✅ implemented |
| Organize | **Manage PDF Pages** (thumbnail grid, multi-select, delete one/many/range, insert blank or pages from another PDF at start/middle/end, drag reorder, save as a *new* PDF), Merge (with bookmarks), Split (9 modes), Organize/reorder, Remove, Extract, Extract range, Duplicate, Rotate, Insert blank pages, Page-size adjustment | ✅ implemented |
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

## 2b. Images → PDF: two-column grid and unbounded batches

The batch screen is a responsive **two-column card grid** (`LazyVerticalGrid(GridCells.Fixed(2))`)
inside one vertically scrolling screen — the previous horizontal strip cropped every thumbnail and
could not be read on a small display.

* Each image is its own rounded card on the light surface: the whole image is visible
  (`ContentScale.Fit`, original aspect ratio, never cropped), with its number, pixel size and file
  size below the preview.
* Every control lives in its own row **under** the preview, so nothing overlaps the image:
  remove, rotate left / rotate right, move earlier / move later, and a drag handle. The card itself
  toggles selection, which is shown as a highlighted border and a position badge.
* **Long-press drag reordering works inside the grid** (two axes: a row is two positions), tiles
  shift aside while dragging, the grid auto-scrolls at the top/bottom edge, and the order is
  committed once on release — the PDF is written in exactly the displayed order.
* The grid ends with an **Add Images** tile.
* Cell keys are stable per-image ids, so a reorder never recreates cards.

**No image-count limit.** The gallery picker uses the platform maximum on API 33+ and an
uncapped document picker below it; a folder import (`OpenDocumentTree`) covers batches of
hundreds of files that no picker dialog can express. The only boundaries are the device's:

| Guard | Behaviour |
|---|---|
| Import | one URI at a time, state flushed every 8 items, unreadable files skipped and counted |
| Previews | downsampled to the cell size and held in one **byte-budgeted LRU cache** (`heap/6`, 4–16 MB) — never one bitmap per image in ViewModel state |
| Export | images decoded **sequentially** and released after each page; above 6 MP the engine streams rows into the PDF instead of holding a full bitmap; JPEG sources are embedded as original DCT bytes |
| PDFBox | `MemoryUsageSetting.setupMixed(24 MB)` + a scratch directory in app cache, so page buffers spill to disk instead of the heap |
| Storage | import refuses below 64 MB free; export refuses below `batch/2 + 64 MB`; a missing-space condition is reported as `INSUFFICIENT_STORAGE`, never a crash |
| Cleanup | stale working files (>6 h) and temp files are cleared on app start, on `Dispatchers.IO` |

Quality is untouched by all of this: no downsampling of exported pixels, no DPI / page-size /
orientation / margin change, no recompression, and transparency is preserved.

---

## 2c. Manage PDF Pages (new tool)

Registered in the tool catalogue (`manage_pages`, Organize category) with its own route, screen and
ViewModel. Pick a PDF and you get a three-column thumbnail grid of **every** page (rendered at
display size through the same bounded preview cache), with:

* multi-select (tap), select all / none, and a per-card delete button with its own confirmation;
* delete the selection, or delete a **custom range** (`2-5,8`) — always behind a confirmation that
  names the pages;
* insert **blank pages** (count via slider) and insert **pages from another PDF**, at the
  beginning, the middle, the end, or right after the selected page;
* long-press **drag reordering** plus per-card earlier/later buttons;
* **save as a new PDF**: the picked document is never modified or replaced. Saving always writes
  `<name>_pages.pdf` into the app library, and asks for confirmation first.

Preservation guarantees (all verified by `PageManagerEngineTest`): surviving pages keep their own
page objects — content streams, fonts, images, annotations, geometry and rotation are copied, not
re-rendered, so nothing is rasterized or recompressed. Inheritable `/MediaBox`, `/CropBox`,
`/Resources` and `/Rotate` are materialised onto each page before the tree is rewritten, so pages
that inherit their size from a page-tree node do not change size. Document metadata is carried
over, and bookmarks keep their destinations — only entries pointing at a deleted page are dropped
(their children are promoted). Pages copied **across** documents go through PDFBox `importPage`,
which re-encodes that page's *content stream* (losslessly) and needs the source document open until
the output is written; pages kept in place are copied byte for byte.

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
├── core/            Result types, progress + cancellation, PDF/image models,
│                    image/ImageThumbnails (byte-budgeted preview LRU)
├── pdf/             Engine layer (PDFBox-Android): ImageToPdf, Merge, Split, PageOps,
│                    PageManager (delete / insert / reorder plans), Compress, PdfToImages,
│                    Edit, PageRedactor, Security, Extract, PageNormalizer, PageThumbnails
│                    (bounded page-preview LRU), AdvancedEngines (bookmarks/form/overlay)
├── file/            FileStore: SAF import, publishing, temp workspaces, exports
├── database/        Room (documents, history, tool favorites)
├── datastore/       DataStore preferences (language, theme, defaults)
├── domain/          DocumentRepository (single source of truth)
├── di/              Hilt modules
└── ui/
    ├── theme/       Colour tokens, typography, PdfCreatorTheme
    ├── designsystem Reusable cards, buttons, headers, dialogs, empty states,
    │                rememberImageThumbnail / rememberPageThumbnail (off-main-thread previews)
    ├── i18n/        AppStrings for en/bn/ar/es/fr/de + composition local
    ├── navigation/  Routes, ToolCatalog, AppNavHost
    ├── shell/       Bottom navigation
    ├── home/        Dashboard, tool directory, More
    ├── tools/       One screen + view model per tool family, plus GridDragReorder
    │                (shared long-press drag controller for every multi-column grid)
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
./gradlew clean testDebugUnitTest assembleDebug lintDebug   # full verification in one pass
./gradlew clean :app:assembleDebug                          # debug APK only
./gradlew :app:assembleRelease                              # unsigned release APK
./gradlew :app:bundleRelease                                # AAB
```

The debug APK lands at `app/build/outputs/apk/debug/app-debug.apk` (application id
`com.arena.pdfcreator.debug`, minSdk 24).

CI (`.github/workflows/android-ci.yml`) runs on every push to an `arena/**` branch and on pull
requests. Every gate is real — a failure fails the workflow:

0. the full verification command in one Gradle invocation
   (`clean testDebugUnitTest assembleDebug lintDebug`)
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
* Pages copied **between** documents (Merge, Extract, Manage PDF Pages inserts) are re-encoded by
  PDFBox `importPage`: the page's content stream is rewritten (losslessly) and inherited resources
  are materialised onto the page first. Pages that stay in their own document are copied as-is.
* Manage PDF Pages never edits the picked file. Its output is always a new `_pages.pdf` in the app
  library; there is no "overwrite the original" path.
* A blank page inserted next to a page inherits that page's size — there is no per-insert custom
  page size picker in this tool (use Page size adjustment for that).

---

## 9. Testing

Current suite (all green in CI):

* `PageRangeTest` — parsing, odd/even, equal parts, chunking, validation.
* `PdfEngineInstrumentationTest` — merge order/content, split modes, page removal/reorder/rotate,
  blank insertion, **duplicate (exactly one copy per page)**, **extract**, **insert from another PDF
  at a given position**, protection + password enforcement, unlock, metadata write/remove,
  compression readability, edit overlays, **redaction content removal**, flatten, linearize,
  inspection, A4 normalization, output-naming collision safety, PDF header sniffing.
* `ImageToPdfQualityTest` — the real `ImageToPdfEngine` end to end: byte-identical JPEG stream,
  lossless PNG, DPI independence, rotation geometry, EXIF detection, full-resolution and streamed
  large-image embeds, page count/grouping for 1/2/3/9 images per page plus incomplete final groups,
  and output integrity.
* `UnicodePdfTextTest` — Bengali/Arabic/mixed-script text round-trips through the real engines and
  real PDF text extraction (never `?`), for text, watermark, header/footer, page numbers,
  Text → PDF and bookmark titles.
* `ImageReorderTest` — drag-and-drop ordering semantics through the production `reorderImages`
  (move to start/middle/end, no-op drop, out-of-range ignored, add/remove after reorder,
  per-image rotation follows the image, 200-image and 30-drag chains lose nothing).
* `PageManagerEngineTest` — the real `PageManagerEngine` on real documents: delete one/many/range,
  blank inserts at start/middle/end with their own geometry, inserts from a second PDF, the same
  source page twice, reordering, combined delete+insert+reorder, page geometry and rotation
  survival, **inherited media boxes**, metadata carry-over, bookmark survival through a reorder and
  pruning of bookmarks to deleted pages, an untouched source file, and a 60-page plan.
* `ManagePagePlanTest` — the editing rules of the Manage PDF Pages plan: counts, order, insert
  position, range specs against *current* positions, and that a plan can never be emptied.
* `GridSlotMathTest` — the two-column drag geometry: half-slot tipping point, row/column deltas,
  clamping at both ends, tiles that shift aside, and that every drag leaves exactly one tile per
  slot (no overlaps, no gaps).
* `ImageThumbnailsTest` — preview decode budget: power-of-two sample sizes, decoded long edge at or
  just above the cell size, never upscaled, cache keys invalidate on content change.
* `ToolCatalogTest` — unique ids/routes, all categories populated, search, and that no
  non-functional OCR tool is advertised.
* `app/src/androidTest` (executed on an API 30 emulator in CI):
  `DashboardUiTest` (Compose UI), `ImagesToPdfDragReorderInstrumentedTest` (two-column layout
  assertions, a real long-press-and-drag gesture that moves a tile a full row, a no-op drag inside
  one slot, and per-card control tags) and `ImageToPdfDeviceQualityTest` (alpha `SMask`, 90/180/270 rotation, EXIF, JPEG byte
  identity and Bengali text on a real Android runtime).

Report of what was verified where: see `IMPLEMENTATION_REPORT.md`.

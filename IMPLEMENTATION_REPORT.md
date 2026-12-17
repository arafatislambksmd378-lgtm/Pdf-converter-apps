# PDF Creator — implementation & verification report

Historical feature report for PR #9 (base `2094a44`). See §10 for the installation investigation and [README §6](README.md#6-install-build-and-release) for current signing and delivery.
Previous rounds: PR #6 (`arena/aa95bc50-…`, merge base `0b0e4e9`)

## Current maintenance update

The image batch workflow remains uncapped by image count and the Manage PDF Pages tool is already
registered and implemented. Large untransformed PNG/WebP sources above the streaming threshold
now use bounded `BitmapRegionDecoder` regions written directly to PDFBox scratch-backed Flate
streams; this avoids allocating a full-resolution bitmap while preserving pixel dimensions and
alpha. The image engine regression suite now checks 50, 51, 100, 200 and 500 pages. Validation for
this update is pending: the initial requested Gradle run was terminated when its 3 GiB daemon was
killed by the environment, and a retry is blocked by the installed Java 27 runtime. CI now uploads
the verified `app-debug.apk` as the `debug-apk` artifact so it can be downloaded from the run.

## 1. Verification environment (read this first)

The authoring sandbox has **no JDK, no Android SDK and no root**, and outbound network is limited
to GitHub / npm / PyPI, so `dl.google.com` and Maven Central are unreachable. A local `./gradlew`
build is therefore not possible in that environment.

Everything is compiled, executed and verified on **GitHub Actions**
(`.github/workflows/android-ci.yml`, `ubuntu-latest`, JDK 17, `gradle/actions/setup-gradle`), which
downloads the real Android SDK 34, AGP 8.5.2, Kotlin 1.9.24, Compose BOM 2024.06.00 and
PDFBox-Android 2.0.27.0.

**Latest verified run of the *previous* round — merge commit `34dfe28`** (the run for this round is
recorded in §9):

| Gate | Result |
|---|---|
| Unit tests (`:app:testDebugUnitTest`) | **69 tests, 0 failures, 0 errors, 0 skipped** (6 suites) |
| Debug APK + instrumented-test compilation | success |
| Release APK assembly (unsigned) | success |
| Lint | **No lint errors** (Error/Fatal gate) |
| Merged manifest offline check | **INTERNET-free** |
| Instrumentation tests on API 30 emulator | **executed, success** |

Historical artifacts only (do **not** install): `apk-builds` (`app-debug.apk`, `app-release-unsigned.apk`) and `reports`
(JUnit XML, lint HTML/XML, `*.log`).

### A defect in the *old* CI that hid every failure

The previous workflow used `continue-on-error: true` on release assembly and lint, and ended lint
with `exit 0`. It also gated diagnostics incorrectly: GitHub runs `run:` blocks with `bash -e`, so a
failing `./gradlew` aborted the step **before** the error-reporting script ran. That is why earlier
failures reported only "0 tests" with no cause. The workflow now prefixes each build step with
`set +e`, promotes compiler errors to check annotations (both Kotlin `e: file://…/Foo.kt:12:34` and
javac formats, with a Gradle-tail fallback), and fails closed when lint produces no XML report.

## 1b. Scope of this round

Five requests, in the order they were made:

1. Images → PDF thumbnails: horizontal strip → responsive two-column card grid, whole image visible,
   per-card controls that never overlap the preview, drag-and-drop reorder kept, "Add Images" tile
   at the end, existing design language and bottom navigation untouched. UI-only.
2. Remove the 50-image limit entirely (50 / 100 / 200 / 500+), with sequential decoding, immediate
   bitmap release, bounded caches, PDFBox scratch files, and recoverable errors instead of crashes.
3. New tool **Manage PDF Pages**: thumbnails, page numbers, multi-select, delete one/many/range with
   confirmation, insert blank and insert from another PDF at start/middle/end, drag reorder, save as
   a **new** PDF, no recompression or rasterization, metadata and bookmarks preserved.
4. Optimize for a 3 GB RAM / 64 GB device: memory management, bounded caches, OOM handling,
   efficient PDFBox patterns, temp cleanup, `Dispatchers.IO`, lazy layouts, no full-resolution
   thumbnail decodes, fewer recompositions, progress and cancellation, stability with large batches
   and corrupt files.
5. Audit every catalogued tool, complete what is genuinely incomplete, and document real limitations
   instead of shipping fake buttons — plus tests and verification for all of the above.

No new dependencies were added; the PDF generation engine, its quality guarantees, DPI / page size /
orientation / margin behaviour and the JPEG original-data embedding path were not changed.

## 2. What is genuinely implemented (engine + screen + route)

| # | Tool | Engine | Screen | Route |
|---|---|---|---|---|
| 1 | Images → PDF | `ImageToPdfEngine` | `ImagesToPdfScreen` + success screen | ✅ |
| 2 | Text → PDF | `UnicodePdfText.writePlainTextPdf` | `TextToPdfScreen` | ✅ |
| 3 | Merge PDF (+bookmarks) | `MergePdfEngine` | `MergePdfScreen` | ✅ |
| 4 | Split PDF (8 modes) | `SplitPdfEngine` | `SplitPdfScreen` | ✅ |
| 5 | Organize / reorder / extract / remove | `PageOpsEngine` | `OrganizePagesScreen` | ✅ |
| 6 | Rotate pages | `PageOpsEngine` | `RotatePagesScreen` | ✅ |
| 7 | Insert blank pages | `PageOpsEngine` | `InsertPagesScreen` | ✅ |
| 8 | Duplicate pages | `PageOpsEngine` | `DuplicatePagesScreen` | ✅ |
| 9 | Page size adjustment | `PageNormalizer` | `PageSizeScreen` | ✅ |
| 10 | Compress PDF | `CompressEngine` | `CompressPdfScreen` | ✅ |
| 11 | Optimize hub / Flatten / Linearize / Remove metadata | `ExtractEngine`, `PdfInspector`, `SecurityEngine` | respective screens | ✅ |
| 12 | Add text / image / Watermark / Sign / Page numbers / Header-footer / Redact / Crop | `EditEngine`, `PageRedactor`, `PageNormalizer` | `EditWorkspaceScreen` + dedicated screens | ✅ |
| 13 | PDF → Images (JPG/PNG/WEBP, DPI, ranges) | `PdfToImagesEngine` | `PdfToImagesScreen` | ✅ |
| 14 | PDF → Text | `ExtractEngine.toText` | `PdfToTextScreen` | ✅ |
| 15 | Extract embedded images | `ExtractEngine.extractImages` | `ExtractImagesScreen` | ✅ |
| 16 | Protect / Unlock / Metadata edit / Remove metadata | `SecurityEngine` | `ProtectPdfScreen`, `UnlockPdfScreen`, `MetadataScreen` | ✅ |
| 17 | PDF information / Bookmarks / Compare / Form filling / Overlay | `PdfInspector`, `BookmarkEngine`, `FormEngine`, `OverlayEngine` | respective screens | ✅ |
| 18 | File manager, recent, favorites, settings, language, appearance, about, privacy | Room, DataStore | screens | ✅ |

34 catalog entries, all with unique ids and routes (`ToolCatalogTest`).

## 3. Corrections delivered in PR #6

### 3.1 Image quality preservation (`ImageCodec.kt`, `ImageToPdfEngine.kt`)

Verified defects and their fixes:

1. **Silent downsampling.** `decodeFull()` had an `inSampleSize` loop, so a large image was decoded
   at reduced resolution — directly breaking the Original Quality promise. It now contains no
   subsampling path. Above ~120 MP it raises a clear `OUT_OF_MEMORY` error stating that embedding
   without downsampling is impossible. It never degrades silently.
2. **Transparency could be lost.** `BitmapFactory` may return an *opaque* `ARGB_8888` bitmap for a
   transparent PNG/WebP, and `LosslessFactory` writes an `SMask` only when `Bitmap.hasAlpha()` is
   true. `decodeFull()` now decodes with `inPremultiplied=false` / `inScaled=false` and marks
   alpha-capable formats as having alpha.
3. **Full-resolution memory cost.** `LosslessFactory` allocates a whole-image RGB `byte[]` **plus**
   an alpha `byte[]` **plus** a full-size Deflater output. New `ImageCodec.writeStreamed()` keeps a
   single row buffer alive and writes compressed rows straight into the PDF scratch file
   (`COSStream.createRawOutputStream()` spills to disk). Wired into the export path for images above
   6 MP, with a fallback to the standard path if streaming cannot complete.
4. **Strip decoding is integrated, not merely a helper.** `decodeStripsAssembled()` is called from
   `decodeFull()` whenever a single whole-image decode fails, so the lossless guarantee holds at
   full resolution.

### 3.2 Page count (`ImageToPdfEngine.kt`)

`create()` returned `request.images.size` while the document is built from `groups`. Five images at
2-per-page reported **5** pages for a 3-page PDF. Now `pageCount = groups.size`, with regression
tests for 1, 2, 3 and 9 images per page and the incomplete final group, each asserting both
`PdfOperationResult.pageCount` and the actual per-page object counts.

### 3.3 Unicode PDF text (`UnicodePdfText.kt` — new)

Previously impossible: Base-14 fonts plus `Latin1.sanitize()` turned every non-Latin character into
`?`. Now three OFL Noto fonts are bundled and embedded as CID Type0 fonts with a ToUnicode CMap.
Because the Noto script fonts do **not** contain the Latin block, text is segmented into per-codepoint
script runs (so `Hello বাংলা World 123` works), Arabic/Hebrew runs are reordered for display, and
the path is applied to Add text, Watermark, Page numbers, Header/Footer, Text → PDF and bookmark
titles. Unsupported characters are never replaced with `?`.

**Shaping limitation:** PDFBox maps codepoints through the font cmap and applies no OpenType
GSUB/GPOS, so Bengali conjuncts and Arabic ligatures are present, legible and extractable but not
typographically joined.

### 3.4 Drag-and-drop reordering (`ImagesToPdfScreen.kt`)

Long-press drag with a live slot badge, elevated dragged tile and gap indicator. The move is
committed **once on drop** — committing mid-gesture rebuilds the list and cancels the drag. The
existing move-left/right buttons remain. Ordering reaches the engine unchanged.

### 3.5 CI quality gates

Described in §1. No required gate is masked by `continue-on-error`; lint fails on Error/Fatal and
fails closed when no report is produced; artifacts upload only after success; the instrumentation
job reports whether tests actually executed.

## 4. Quality guarantees that are actually tested

| Requirement | How it is verified |
|---|---|
| Pixel dimensions never reduced | `ImageToPdfQualityTest.A_jpeg…` (240×180), `B_png…` (160×120), `E_large image…` (3000×2000 embedded as 3000×2000) |
| JPEG embedded byte-for-byte | `A_jpeg original encoded bytes are embedded without re-encoding` — raw `DCTDecode` stream compared to the source file |
| PNG stays lossless, never JPEG | `B_png…` filter assertion (`doesNotContain DCTDecode`) |
| PNG alpha preserved | `ImageToPdfDeviceQualityTest.pngAlphaIsPreservedAsSoftMaskOnDevice` — real `SMask` on device |
| DPI must not change stored pixels | `C_dpi…` — 72/96/150/200/300/600 all embed 400×250; page width shrinks as DPI rises |
| Rotation | `D_rotation…` (JVM page geometry) + `userRotationEmbedsFullResolutionRotatedPixels` (device, 90/180/270) |
| EXIF orientation | `D_exif orientation is detected…` (JVM) + `exifOrientationIsAppliedAtFullResolutionOnDevice` (200×100 → 100×200) |
| Large images never silently downsampled | `E_large image…`, `E_streamed large image…`, `E_decodeFull never silently downsamples - reports a clear error instead` |
| Strip assembly keeps resolution | `E_strip assembly preserves full source resolution` |
| Page count == generated pages | `F_…` ×4 (1/2/3/9 per page, incomplete final group) |
| Output integrity | `G_output pdf opens, embeds every image and leaves sources unchanged` |
| Merge preserves page content & order | `merge preserves page count and order` |
| Split produces real separate files | `split every page…`, `split equal parts…`, `extract odd pages`, custom ranges |
| Page ops are real | `remove pages`, `reorder pages` (text order), `rotate pages`, `insert blank pages` |
| Protection actually encrypts | `protect produces an encrypted…` — open without password fails, with it succeeds |
| Unlock really decrypts | `unlock removes security` (`isEncrypted == false`) |
| Metadata write/remove | `metadata write and remove` |
| Redaction is destructive | `redaction removes text from the output content stream` — marker absent from extracted text |
| Editing produces valid PDFs | `add text image watermark and page numbers…` |
| Normalization | `page normalizer rewrites media box to A4` |
| No silent overwrites | `output naming never overwrites existing files` |
| Robust input handling | `looks like pdf rejects non pdf files`, `inspector validates…` |
| Bengali text never becomes `?` | `UnicodePdfTextTest` ×10 + `bengaliTextIsEmbeddedAndExtractableOnDevice` |
| Reordering semantics | `ImageReorderTest` ×8 + `ImagesToPdfDragReorderInstrumentedTest` (real gesture) |
| No non-functional OCR tool | `ToolCatalogTest.noOcrToolIsAdvertisedWhileOcrIsUnavailable` |

### Why some assertions are device-only

Robolectric's `BitmapFactory` never calls `setHasAlpha`, so no `SMask` can be produced on the JVM,
and `ShadowLegacyBitmap.createBitmap(…, matrix, …)` reports mapped bounds without carrying pixel
data, so a rotated embed cannot be verified there. Asserting those on the JVM would assert a fake.
They live in `ImageToPdfDeviceQualityTest` (instrumentation), which **did execute on the emulator**.

Bugs found and fixed while getting these tests green (recorded for transparency):

1. `EditEngine` grouped document-wide operations (watermark) by `pageIndex = -1`, throwing
   *"Page out of range: -1"*. Fixed with an explicit `isPageScoped()` filter, then by applying
   watermarks to every page explicitly.
2. The first quality-test rewrite used `java.awt`/`javax.imageio`, which are **not** on the Android
   unit-test classpath. Replaced with real pre-encoded fixtures under
   `app/src/test/resources/fixtures` (real DCT data, a real alpha channel, a real EXIF tag).
3. `rawStream()` read a `COSStream` after `PDDocument.close()`. Assertions now run inside a
   `withImage {}` scope.
4. The Bengali watermark test asserted reading order for a 45° rotated watermark composed of several
   text runs; extractors sort rotated text objects by position, so order is not a render property.
   It now asserts both pages carry it and that no `?` occurred.
5. Kotlin smart-cast failure on delegate-backed state inside the drag placement `when`.

## 5. Offline / privacy

* `AndroidManifest.xml` declares **no `INTERNET` permission** and actively strips
  `INTERNET`/`ACCESS_NETWORK_STATE` merged in from libraries (`tools:node="remove"`). CI verifies the
  **merged** manifest, not just the source one.
* No storage permissions: images come from the **Android Photo Picker**, PDFs from the
  **Storage Access Framework**.
* No Firebase, cloud APIs, analytics, ad SDKs or accounts. No network library is on the classpath.

**Honest scope note:** no physical device was available, so airplane-mode behaviour is evidenced by
the merged-manifest gate and by the absence of any network API in the processing code — not by a
literal flight-mode session on hardware.

## 6. Screens delivered

Dashboard with logo, title, tagline, settings, search, two-column tool grid with per-tool star and a
four-tab bottom bar; Images to PDF (picker → **two-column card grid** with rotate /
**drag-reorder** / remove / move-earlier-later per card → page settings → Create PDF); success screen
with real size, page count, thumbnail and Save/Share/Open; **Manage PDF Pages** (thumbnail grid,
multi-select, delete / range delete, blank + foreign inserts, drag reorder, save as new PDF);
Organize / Rotate / Insert / Duplicate / Page-size grids (now uncapped, thumbnails from a bounded
cache, drag reorder wired on Organize); Merge; Split (8 modes); Compress (3 levels + custom
DPI/quality); Edit hub + workspace with undo/redo; PDF to Images; Protect; File manager; Settings;
Language (6 languages); Appearance; About; Privacy.

Theming uses the specified palette (`#1677E8`, `#EAF4FF`, `#F7F9FC`, `#182235`, `#718096`,
`#16A34A`, `#DC2626`, `#E4EAF2`) with a dark scheme, Material 3 components and rounded cards.

## 7. Reproducing the build

```bash
./gradlew clean testDebugUnitTest assembleDebug lintDebug   # the full verification pass
./gradlew clean :app:assembleDebug   # app/build/outputs/apk/debug/app-debug.apk (debug-signed)
./gradlew :app:assembleRelease       # unsigned release APK
./gradlew :app:bundleRelease         # AAB
```

CI runs the full verification pass as its **first** build step
(`.github/workflows/android-ci.yml`, step *Verify - clean testDebugUnitTest assembleDebug lintDebug*)
and fails the job if `app/build/outputs/apk/debug/app-debug.apk` is missing afterwards. The existing
per-gate steps (unit tests, debug + instrumented assembly, release assembly, lint XML gate, offline
merged-manifest check) are unchanged and still produce their own logs and annotations.

The historical `apk-builds` download was retired. Only a signed and device-verified `app.apk` from a versioned release is intended for installation.

## 8. Honest status list

**Fully implemented:** everything in §2.
**Not implemented, and not advertised in the UI:** OCR; PDF → Word/Excel/HTML; PDF/A conversion.
**Limited by design:** no OpenType shaping (§3.3); only Latin/Bengali/Arabic fonts are bundled;
~120 MP lossless decode ceiling; compare is structural, not a pixel diff; linearization is a clean
rewrite with object streams rather than byte-offset hints; pages copied **between** documents are
re-encoded by PDFBox `importPage` (content stream rewritten losslessly, inherited resources
materialised first) while pages kept in their own document are copied as-is (§9.4); Manage PDF Pages
never overwrites the picked file — its output is always a new `_pages.pdf`, and a blank insert takes
the size of the neighbouring page rather than a custom size.

---

## 9. This round: implementation and verification

### 9.1 Images → PDF: two-column grid (`ImagesToPdfScreen.kt`, `GridDragReorder.kt`)

`ImagesGridContent` is a single `LazyVerticalGrid(GridCells.Fixed(2))` inside the screen's existing
scroll container: a full-width summary header, then one card per image, then the **Add Images** tile
as the last cell. Each card shows the whole image (`ContentScale.Fit`, `aspectRatio(1f)` preview box
on `#F4F6FA`, never cropped), its position badge, pixel size, file size, and a control row *below*
the preview: rotate left, move earlier, drag handle, move later, rotate right, remove. Selection is
a tap on the card, shown as a 2 dp primary border — no control sits on top of the image.

Reordering moved into a shared controller, `ui/tools/GridDragReorder.kt`:

* `rememberGridDragState(gridState, itemCount, onMove, columns, headerItems, spacing)` — one
  long-press gesture per cell via `detectDragGesturesAfterLongPress`; the list is reordered **once,
  on release**, so it is never rebuilt underneath an active drag;
* finger movement → slot delta using the **measured** cell size (`onSizeChanged`), with a
  configuration-derived fallback before the first measurement, so it works at any width/column count;
* other tiles shift one slot aside (`GridSlotMath.shiftSlots` / `shiftOffset`) to open the gap, and
  the dragged tile is lifted (`zIndex`, scale, shadow);
* auto-scroll near the top/bottom edge, with the resulting layout shift added back to the drag offset
  so the drop target stays under the finger;
* `try/finally` around the gesture: a cell that leaves the composition mid-drag can never leave a
  tile stuck as dragged.

The geometry is pure (`GridSlotMath`) and unit-tested; the gesture is device-tested.
`ReorderableImageGrid` and `LazyGridScope.imageCards` exist so the instrumented test drives the
**same** cells the screen renders, and cell keys are stable per-image ids, so a reorder never
recreates cards.

`PageOpsScreens.PageGrid` was rebuilt on the same primitives (four columns, lazy, bounded-height,
drag-to-reorder wired to `PageOpsViewModel.movePage`, which was previously dead code — the Organize
screen could not actually change the order it saved).

### 9.2 No image-count limit (`ImagesToPdfViewModel.kt`, `FileStore.kt`, `ImagesToPdfScreen.kt`)

The `PickMultipleVisualMedia(50)` cap is gone. The picker now uses
`maxOf(2, MediaStore.getPickImagesMaxLimit())` on API 33+ and an uncapped
`OpenMultipleDocuments("image/*")` below it, plus a folder import (`OpenDocumentTree` +
`FileStore.listImagesInTree`, depth ≤ 6) for batches no picker dialog can express.

Import is **streaming**: one URI at a time on `Dispatchers.IO`, `cacheImageFor` + `ImageCodec.dimensions`
(header decode only), state flushed every 8 items, per-item progress (`Reading image n of N` /
`Imported n of N`), `coroutineContext.ensureActive()` between items, and a cancel button that keeps
what was already imported. Undecodable files are skipped and counted, and the first failure is
reported with the skip count instead of aborting the batch.

The ViewModel holds no large objects: `SelectedImage` carries a path, dimensions, size, rotation and
a stable id — never a bitmap. Previews come from `core/image/ImageThumbnails`, a byte-budgeted LRU
(`maxMemory/6`, clamped to 4–16 MB) of previews subsampled to the cell size, decoded off the main
thread by `rememberImageThumbnail`; removal and clear evict the cache entries and delete the imported
copy (`FileStore.deleteImportedImage`). `pdf/PageThumbnails` does the same for page renders, with a
`preload` path that reuses one `PdfRenderer` for many pages.

Storage and memory guards, all reported as recoverable errors:
`FileStore.importUri` refuses below 64 MB free; `createPdf` refuses below `totalBytes/2 + 64 MB`
(`INSUFFICIENT_STORAGE`, new error code + message); `PdfIo.memoryUsage()` =
`MemoryUsageSetting.setupMixed(24 MB).setTempDir(cacheDir/scratch)` is now used by `PdfIo.open`,
`PdfIo.newDocument`, `PDFMergerUtility.mergeDocuments` and the image engine's working document, so
page buffers spill to disk; `PdfCreatorApp` clears stale work files (>6 h) and temp files on
`Dispatchers.IO` at startup.

### 9.3 Manage PDF Pages (`PageManagerEngine.kt`, `ManagePagesScreen.kt`, `ManagePagePlan.kt`)

Registration: `Routes.ManagePages` (`tool/manage_pages`), a `ToolCatalog` entry in
`ToolCategory.ORGANIZE` (`Icons.Filled.ViewAgenda`), a `ToolGraph` composable, a Hilt provider for
`PageManagerEngine`, and the dashboard/More title map. `ToolCatalogTest` (unique ids/routes,
`tool/` prefix, ≥30 tools, no OCR) still passes with the new entry.

The screen edits a **plan** (`ManagedPage` list + selection + insert position), never a file. All
editing rules live in the pure `ManagePagePlan` object (delete, range delete, blank insert, foreign
insert, move, moveBy, insert position, reset), which is what makes them unit-testable without
Android; `PageManagerEngine.apply` turns the plan into bytes in one pass when the user saves.

Engine semantics, verified against real documents by `PageManagerEngineTest`:

* surviving pages keep their own `PDPage` objects — only the page **tree** is rewritten, so content
  streams, fonts, images, annotations, geometry and rotation are copied, not re-rendered;
* inheritable `/MediaBox`, `/CropBox`, `/Resources`, `/Rotate` are materialised onto each page first
  (tested with a page tree whose intermediate node holds the media box — the pages keep 300×500 pt);
* a plan that uses the same source page twice gets a real copy (`importPage`), because one page
  object may appear in a tree only once;
* blank pages are created with the requested geometry; foreign pages are imported with their source
  document kept open until the output is written (PDFBox's contract), then closed in `finally`;
* the catalog is untouched, so metadata, AcroForm, page labels and named destinations survive;
* bookmarks are rebuilt **only** when pages were deleted, and only to drop entries whose target page
  is gone (children are promoted); with no deletions the original outline object is left alone, and
  destinations follow their page through a reorder;
* an empty plan or an out-of-range page is rejected with `NO_PAGES_SELECTED` and no output file is
  written; a free-space reading below `input + 32 MB` is rejected as `INSUFFICIENT_STORAGE`;
* `PdfIo.saveTo` writes a temp file and renames, so the picked document is never modified — the UI
  also asks "Save as a new PDF?" first and always writes `<name>_pages.pdf`.

The UI never lets the plan become empty: deleting the last remaining page is refused
(`ManagePagePlan.delete` returns `removed = 0`), which the screen reports instead of showing an
empty document.

### 9.4 Two real defects found by the audit, and fixed

`PageOpsEngine` used `importPage`, which **already appends** the imported page to the page tree:

* `Op.DUPLICATE` then called `doc.addPage(imported)` again → the same page node landed in `/Kids`
  twice and `/Count` grew by 2, so duplicating 2 pages of a 4-page document produced 8 pages instead
  of 6;
* `Op.INSERT_FROM_PDF` passed the imported page to `insertBefore` → each inserted page appeared both
  at the requested position and again at the end, so inserting 2 pages into a 3-page document
  produced 7 pages instead of 5.

Both are fixed (`importPageAt` detaches the appended node before inserting it; the duplicate path no
longer re-adds) and covered by new page-count **and** content assertions in
`PdfEngineInstrumentationTest` (`duplicate pages adds exactly one copy per selected page`,
`extract pages writes only the selected pages`, `inserting pages from another document puts them at
the requested position`, `inserting from another document at the end appends once`). Neither path had
any test before, which is why the defect survived.

Honest note on cross-document copies: PDFBox `importPage` re-encodes the copied page's **content
stream** (Flate, lossless) and does not carry inherited `/Resources`, which is why the engine
materialises inherited attributes onto the page before importing it. Images referenced by the page
are not re-encoded. Pages that stay inside their own document (delete / reorder / Manage PDF Pages
of a single file) are copied as-is.

### 9.5 Audit of the catalogued tools

Every screen was read and traced to its engine call. All of Merge, Split, Compress/Optimize, Edit
workspace, Watermark, Header/Footer, Add text, Add image, Sign, Page numbers, Crop/Redact, Protect,
Unlock, PDF → Images, PDF → Text, Extract images, Text → PDF, Bookmarks, Compare, Form filling,
Overlay, Flatten, Remove metadata, PDF info, Linearize and the page-operations family are wired to
real engines through `SinglePdfToolViewModel.runOnInput` / `BaseToolViewModel.runTool`, publish their
output through `FileStore.publish`, record history, and map failures to `AppError` with a dialog.
What was genuinely broken (the two `PageOpsEngine` defects above, the dead `movePage`, the 48/60-page
grid caps, the eager 60-thumbnail render into ViewModel state) is fixed. Nothing was invented:
`GenericToolScreen` remains unrouted, and the limitations in §8 (including "Compare is structural,
not a pixel diff" and "linearize is a clean rewrite") stay documented in the UI where they apply.

### 9.6 Tests added or changed in this round

Nothing was removed, skipped or weakened; the instrumented drag test was rewritten because the
layout it pinned (a horizontal `LazyRow`) no longer exists, and its assertions are strictly stronger
(layout geometry of the two-column grid, a real long-press drag that moves a tile a full row, a no-op
drag inside one slot, per-card control tags, and no image lost or duplicated).

| Suite | New / changed |
|---|---|
| `PageManagerEngineTest` (new, 16 tests) | delete one/many/range, blank inserts ×3 positions, foreign inserts, duplicate source page, reorder, combined ops, geometry + rotation, inherited media box, metadata, bookmarks (survive / pruned), untouched source file, 60-page plan |
| `ManagePagePlanTest` (new, 28 tests) | plan semantics for every edit, insert-position rules, range specs against current positions, never-empty guarantee |
| `GridSlotMathTest` (new, 18 tests) | two-column drag geometry, clamping, shift-aside, one-tile-per-slot invariant |
| `ImageThumbnailsTest` (new, 11 tests) | preview decode budget, power-of-two sample sizes, no upscaling, cache keys |
| `PdfEngineInstrumentationTest` | +4 tests for duplicate / extract / insert-from-PDF page counts and content |
| `ImageReorderTest` | now calls the production `reorderImages`; +2 tests (200 images, 30-drag chain) |
| `ImagesToPdfDragReorderInstrumentedTest` | rewritten for the vertical two-column grid; long-press gesture now holds past the timeout before moving, which `detectDragGesturesAfterLongPress` requires |

### 9.7 PR #9 results

[PR #9 merge run](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/actions/runs/48459183352)
passed the combined Gradle command, 148 JVM tests, debug and instrumentation assembly, unsigned
release assembly, lint and the offline check. The API 30 job **timed out waiting for the emulator
to boot**. `continue-on-error` on the job and step hid that failure. This run is not evidence of
an install, launch or device test pass.

## 10. Installation investigation

[Android 14 reproduction with the original downloads](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/actions/runs/48935811872/job/150508732699)
used the recorded SHA-256 digests of the archives and the public `d21c041` asset. The latter was
28,158,316 bytes, SHA-256 `57a0c69eb58f93736ed4b597ee2869585fb0f8e7b905fc63e40d79385da9ead9`.

| API 34 AVD, `adb install -r` | Observed result |
|---|---|
| Original unsigned release (base ID) | `INSTALL_PARSE_FAILED_NO_CERTIFICATES`; `apksigner` exit 1 |
| PR #8 debug installed, then PR #9 GitHub Release debug | `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (signatures differ) |
| PR #9 build job debug installed, then PR #9 release job debug **from the same workflow** | `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (signatures differ) |
| PR #9 release job debug with no previous copy | `Success`, cold launch `Status: ok`, `MainActivity` resumed |

Both variants were version 1.0 (code 1), SDK 24/34, with ARM64, ARMv7, x86 and x86-64 libraries.
Different application IDs are different apps, not a signature conflict. The actual conflicting
updates targeted the **same** `.debug` ID. A missing certificate and a mismatched signer are two
distinct, reproduced failure modes. There was no failing phone log or physical Infinix test to
identify which one occurred on that phone. An unchanged code 1 was not a downgrade in these tests.

The old verifier searched for a signature block and a substring of the package name. Neither
proves a valid signer or exact ID, and shell pipelines could hide verifier errors. The workflow now
uses `apksigner verify` and `aapt` exit statuses and checks their parsed output and the APK bytes.

The first mandatory [device run](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/actions/runs/48936126321)
also exposed a Canvas error rotating a non-premultiplied PNG, uninitialized PDFBox font assets before
`MainActivity`, and a dashboard test that matched five favorite buttons. The fixes scope premultiplied
decoding to Canvas transforms, initialize PDFBox at application start, and check the exact add/remove
tool IDs. The >6 MP path was also passing `null` instead of an alpha stream; it now attaches the
row-buffered mask. No tests were dropped.

[Run 48937604713](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/actions/runs/48937604713)
recorded 148 JVM tests, 19 device tests on each of APIs 30 and 34, and an Android 14 release-variant
rehearsal: fresh install, launch, 1 → 2 update without changing the first install time, relaunch and
a 52-image SAF import with 51-page export. This run stopped at the **test selector** for the search
placeholder, which isn't exposed as text to UI Automator. The test now enters Manage PDF Pages via
All Tools. These were not distributable binaries.

[PR #10 Android 14 ADB run](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/actions/runs/48954115106/job/150568035522)
at `659922d` passed the full rehearsal with `com.arena.pdfcreator` 1.0.1, codes 1 → 2. The same
commit passed 148 JVM tests and 19 device tests on each of APIs 30 and 34; its publish job skipped
because no owner signing secrets exist yet:

* `adb install -r app.apk` → `Success`, cold launch `Status: ok`, dashboard resumed.
* Installed the lower-code fixture and launched it, then `adb install -r app.apk` → `Success`
  without uninstalling the fixture. First install time unchanged and dashboard resumed again.
* Loaded 52 images, rotated, reordered, deleted and created 51 pages with full pixel dimensions
  and 50 byte-identical JPEG streams. Imported that PDF, inserted a blank, reordered and deleted,
  saved a new 51-page PDF, and verified its contents and the unchanged original.
* `adb install --abi arm64-v8a app.apk` and launch also passed using the AVD's native bridge.
  This is not a physical ARM phone test. The temporary test signer is not a release identity.

A separate run showed Android's **Pixel Launcher isn't responding** dialog, mentioning
`com.google.android.apps.nexuslauncher`, over an app that had installed and launched. That dialog
belongs to the launcher. The test now dismisses it with **Wait** only: never **Close app**, and
never skipping the dashboard or resumed-activity assertion. Releases additionally require the owner
secrets `ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD`; the CI check reports
**Publication blocked** and skips upload when they are absent. It never substitutes a key.

The release pipeline and its verification conditions are described in
[README §6](README.md#6-install-build-and-release); the evidence for any particular distribution is
linked from that release, not inferred from a Gradle build.

## 11. Merged verification state

[PR #10](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/pull/10) was merged as
`2da6871`. [Main CI run 48957043011](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/actions/runs/48957043011)
passed `Build, test, lint`, `Device tests (API 30)` and `Device tests (API 34)` (19/19 each) and the
Android 14 rehearsal at the merge commit:

* `com.arena.pdfcreator` 1.0.1, code 2, universal `arm64-v8a, armeabi-v7a, x86, x86_64`; v2 + v3.
* Fresh `adb install -r` → `Success`; cold launch `Status: ok`, dashboard visible and resumed.
* Lower-code install and launch passed. In-place update to code 2 → `Success` with the same
  `firstInstallTime`, then launch passed again.
* 52-image import with two columns, rotation, reordering and deletion → 51 pages; pages and 50 JPEG
  streams unchanged. Manage PDF Pages insert, reorder, delete and export → 51 pages, both PDFs read
  back by a separate reader. ARM64 native-bridge install and launch passed.

The publish job was skipped, and the `No release` warning records why: the owner's
`ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD` are not configured. **No signed
com.arena.pdfcreator APK exists yet.** The merge did not create one and this report does not treat
the emulator test key as a distribution key. The earlier `apk-latest` debug asset remains reference
only. After the owner saves both secrets, a run of Android CI on `main` produces the signed
`android-2` release. Its certificate SHA-256, APK SHA-256 and size are recorded in that run's
annotations and the release body.

Not verified: any physical Infinix device, its storage, or its previous installation state; and
behavior on vendor-modified Android. The emulator runs standard Google APIs images with the screen
at 720×1800. Exact numbers for the shipped APK cannot be stated until it is signed.

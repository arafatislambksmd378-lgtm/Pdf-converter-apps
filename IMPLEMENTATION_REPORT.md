# PDF Creator — implementation & verification report

Branch: `arena/aa95bc50-pdf-converter-apps` · Pull request: #6 → `main`
Merge base: `0b0e4e9` (PR #4 merge) · Main at finalisation: `55022ff` (PR #5 merge)

## 1. Verification environment (read this first)

The authoring sandbox has **no JDK, no Android SDK and no root**, and outbound network is limited
to GitHub / npm / PyPI, so `dl.google.com` and Maven Central are unreachable. A local `./gradlew`
build is therefore not possible in that environment.

Everything is compiled, executed and verified on **GitHub Actions**
(`.github/workflows/android-ci.yml`, `ubuntu-latest`, JDK 17, `gradle/actions/setup-gradle`), which
downloads the real Android SDK 34, AGP 8.5.2, Kotlin 1.9.24, Compose BOM 2024.06.00 and
PDFBox-Android 2.0.27.0.

**Latest verified run — merge commit `34dfe28`:**

| Gate | Result |
|---|---|
| Unit tests (`:app:testDebugUnitTest`) | **69 tests, 0 failures, 0 errors, 0 skipped** (6 suites) |
| Debug APK + instrumented-test compilation | success |
| Release APK assembly (unsigned) | success |
| Lint | **No lint errors** (Error/Fatal gate) |
| Merged manifest offline check | **INTERNET-free** |
| Instrumentation tests on API 30 emulator | **executed, success** |

Artifacts: `apk-builds` (`app-debug.apk`, `app-release-unsigned.apk`) and `reports`
(JUnit XML, lint HTML/XML, `*.log`).

### A defect in the *old* CI that hid every failure

The previous workflow used `continue-on-error: true` on release assembly and lint, and ended lint
with `exit 0`. It also gated diagnostics incorrectly: GitHub runs `run:` blocks with `bash -e`, so a
failing `./gradlew` aborted the step **before** the error-reporting script ran. That is why earlier
failures reported only "0 tests" with no cause. The workflow now prefixes each build step with
`set +e`, promotes compiler errors to check annotations (both Kotlin `e: file://…/Foo.kt:12:34` and
javac formats, with a Gradle-tail fallback), and fails closed when lint produces no XML report.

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
four-tab bottom bar; Images to PDF (picker → thumbnails with rotate/**drag-reorder**/remove → page
settings → Create PDF); success screen with real size, page count, thumbnail and Save/Share/Open;
Merge; Split (8 modes); Compress (3 levels + custom DPI/quality); Edit hub + workspace with undo/redo;
PDF to Images; Protect; File manager; Settings; Language (6 languages); Appearance; About; Privacy.

Theming uses the specified palette (`#1677E8`, `#EAF4FF`, `#F7F9FC`, `#182235`, `#718096`,
`#16A34A`, `#DC2626`, `#E4EAF2`) with a dark scheme, Material 3 components and rounded cards.

## 7. Reproducing the build

```bash
./gradlew clean :app:assembleDebug   # app/build/outputs/apk/debug/app-debug.apk (debug-signed)
./gradlew :app:testDebugUnitTest     # JVM engine tests
./gradlew :app:assembleRelease       # unsigned release APK
./gradlew :app:bundleRelease         # AAB
```

The debug APK from CI is installed from the `apk-builds` artifact of the latest successful run.
Release signing requires your own keystore; the project ships no key material, by design.

## 8. Honest status list

**Fully implemented:** everything in §2.
**Not implemented, and not advertised in the UI:** OCR; PDF → Word/Excel/HTML; PDF/A conversion.
**Limited by design:** no OpenType shaping (§3.3); only Latin/Bengali/Arabic fonts are bundled;
~120 MP lossless decode ceiling; compare is structural, not a pixel diff; linearization is a clean
rewrite with object streams rather than byte-offset hints.

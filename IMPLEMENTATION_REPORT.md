# PDF Creator — implementation & verification report

Branch: `arena/36a5317e-pdf-converter-apps` · Base: `808337649ab972ca2427619790b1f8003ef2204f` (main)

## 1. Verification environment (read this first)

The sandbox this project was authored in has **no Android SDK, no JDK and no Gradle
distribution**, and outbound network is limited to GitHub/npm/PyPI, so `dl.google.com` and
Maven Central are unreachable from it. A local `./gradlew` build is therefore not possible here.

Everything is instead compiled, executed and verified on **GitHub Actions** (`.github/workflows/android-ci.yml`,
`ubuntu-latest`, JDK 17, `gradle/actions/setup-gradle`), which downloads the real Android SDK 34,
AGP 8.5.2, Kotlin 1.9.24, Compose BOM 2024.06.00 and PDFBox-Android 2.0.27.0. Compile errors were
fed back into this session as check-run annotations and fixed iteratively (18 rounds).

**Latest green run** (push of the final route/ToolCatalog commit):

```
Build, test, lint :: success
  Unit tests + assemble debug (+ compile instrumented tests) = success
  Assemble release (unsigned)                                = success
  Lint                                                       = success
Notice: 33 tests, 0 failures, 0 errors, 0 skipped
```

Artifacts on every run: **`apk`** (contains `app-debug.apk` — installable — and
`app-release-unsigned.apk`) and, when something fails, `test-reports` with the JUnit XML. An **AAB** is produced by `./gradlew :app:bundleRelease` (not run in CI to keep
the pipeline short); release signing requires your own keystore — see §6.

## 2. What is genuinely implemented (engine + screen + route)

| # | Tool | Engine | Screen | Route registered |
|---|---|---|---|---|
| 1 | Images → PDF | `ImageToPdfEngine` | `ImagesToPdfScreen` + success screen | ✅ |
| 2 | Text → PDF | `TextToPdfViewModel.writeTextPdf` | `TextToPdfScreen` | ✅ |
| 3 | Merge PDF (+bookmarks) | `MergePdfEngine` | `MergePdfScreen` | ✅ |
| 4 | Split PDF (8 modes) | `SplitPdfEngine` | `SplitPdfScreen` | ✅ |
| 5 | Organize / reorder / extract / remove | `PageOpsEngine` | `OrganizePagesScreen` | ✅ |
| 6 | Rotate pages | `PageOpsEngine` | `RotatePagesScreen` | ✅ |
| 7 | Insert blank pages | `PageOpsEngine` | `InsertPagesScreen` | ✅ |
| 8 | Duplicate pages | `PageOpsEngine` | `DuplicatePagesScreen` | ✅ |
| 9 | Page size adjustment | `PageNormalizer` | `PageSizeScreen` | ✅ |
| 10 | Compress PDF | `CompressEngine` | `CompressPdfScreen` | ✅ |
| 11 | Optimize hub / Flatten / Linearize / Remove metadata | `ExtractEngine`, `PdfInspector`, `SecurityEngine` | respective screens | ✅ |
| 12 | Add text / Add image / Watermark / Sign / Page numbers / Header-footer / Redact / Crop | `EditEngine`, `PageRedactor`, `PageNormalizer` | `EditWorkspaceScreen` + dedicated screens | ✅ |
| 13 | PDF → Images (JPG/PNG/WEBP, DPI, ranges) | `PdfToImagesEngine` | `PdfToImagesScreen` | ✅ |
| 14 | PDF → Text | `ExtractEngine.toText` | `PdfToTextScreen` | ✅ |
| 15 | Extract embedded images | `ExtractEngine.extractImages` | `ExtractImagesScreen` | ✅ |
| 16 | Protect / Unlock / Metadata edit / Remove metadata | `SecurityEngine` | `ProtectPdfScreen`, `UnlockPdfScreen`, `MetadataScreen` | ✅ |
| 17 | PDF information / Bookmarks / Compare / Form filling / Overlay | `PdfInspector`, `BookmarkEngine`, `FormEngine`, `OverlayEngine` | respective screens | ✅ |
| 18 | File manager, recent, favorites, settings, language, appearance, about, privacy | Room, DataStore | screens | ✅ |

`ToolCatalogTest.everyToolHasUniqueIdAndRoute` plus the route-registration check in the build keep
the catalogue and the nav graph in sync (34 catalog routes == 34 `composable(...)` entries, verified
by an automated scan before the final commit).

## 3. Quality guarantees that are actually tested

| Requirement | How it is verified |
|---|---|
| Image pixel dimensions never reduced | `ImageToPdfQualityTest.embedded png keeps exact source dimensions` (1200×800 embedded as 1200×800) |
| DPI must not change stored pixels | `ImageToPdfQualityTest.dpi choice does not change stored pixel count` (72/150/300/600 all embed 640×480) |
| PNG stays lossless (no DCT/JPEG) | filter check in the same test |
| JPEG embedded as original DCT stream | `JPEGFactory.createFromStream` path + filter assertion in the engine |
| Merge preserves page content & order | `merge preserves page count and order` (5 pages, text order asserted) |
| Split produces real separate files | `split every page…`, `split equal parts…`, `extract odd pages`, custom ranges |
| Page ops are real | `remove pages`, `reorder pages` (text order), `rotate pages` (rotation attribute), `insert blank pages` |
| Protection actually encrypts | `protect produces an encrypted…` — opening **without** the password fails, **with** it succeeds |
| Unlock really decrypts | `unlock removes security` (`isEncrypted == false`) |
| Metadata write/remove | `metadata write and remove` (title/author cleared) |
| Redaction is destructive | `redaction removes text from the output content stream` — `SECRETMARKER` is absent from the extracted text of the output |
| Editing produces valid PDFs | `add text image watermark and page numbers…` (extracted text contains the overlay + watermark + `n / total`) |
| Normalization | `page normalizer rewrites media box to A4` |
| No silent overwrites | `output naming never overwrites existing files` |
| Robust input handling | `looks like pdf rejects non pdf files`, `inspector validates…` |

Two real product bugs were found by these tests and fixed (recorded here for transparency):
1. `EditEngine` grouped document-wide operations (watermark) by their `pageIndex = -1`, which threw
   *“Page out of range: -1”* for any watermark request. Fixed with an explicit `isPageScoped()` filter.
2. After that fix, watermarks were silently skipped. Fixed by applying them to every page explicitly.

Earlier, the same loop caught a PDFBox-Android API mismatch (`AccessPermission.cannotModify()`,
`PDPageContentStream` arities, `PDDocument.addPage(index, page)` which does not exist, etc.); those
were reconciled against the library's actual 2.0.27 sources.

## 4. Offline / privacy

* `AndroidManifest.xml` declares **no `INTERNET` permission** and actively strips
  `INTERNET`/`ACCESS_NETWORK_STATE` merged in from libraries (`tools:node="remove"`). The app cannot
  perform network I/O even if a library tried.
* No storage permissions either: images come from the **Android Photo Picker** and PDFs from the
  **Storage Access Framework** (`OpenDocument`/`OpenDocumentTree`), which need none.
* No Firebase, no cloud APIs, no analytics, no ad SDKs, no accounts.

## 5. Screens delivered (matching the reference)

Splash-free dashboard with logo, title, tagline, settings icon, search bar, two-column tool grid with
per-tool star, four-tab bottom bar; Images to PDF (drop zone → thumbnails with rotate/reorder/remove →
page settings → Create PDF); PDF-created success screen with real file size, page count, first-page
thumbnail, Save/Share/Open/Create-another; Merge (total pages, per-file page counts, reorder, bookmark
toggle); Split (all modes, page thumbnails selectable); Compress (three levels + custom DPI/quality);
Edit hub + workspace with undo/redo; PDF to Images (format/DPI/quality/ranges); Protect (password,
confirm, show/hide, permission checkboxes); File manager (recent/favorites/all, search, sort,
multi-select delete, rename, share); Settings; Language (6 languages, instant switch); Appearance
(light/dark/system); About; Privacy.

Theming uses the specified palette (`#1677E8`, `#EAF4FF`, `#F7F9FC`, `#182235`, `#718096`,
`#16A34A`, `#DC2626`, `#E4EAF2`) with a matching dark scheme, Material 3 components and consistent
rounded cards/shadows.

## 6. Producing the APK / AAB yourself

```bash
# in Android Studio or any machine with SDK 34 + JDK 17
./gradlew :app:assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:bundleRelease            # app/build/outputs/bundle/release/app-release.aab
```
For a signed release, add a `signingConfigs { release { ... } }` block with your keystore
(the project ships no key material, by design).

Pre-built unsigned APKs from CI: the `apk` artifact of the latest successful workflow run.

## 7. Honest status list

**Fully implemented:** everything in §2.
**Not implemented (and not advertised in the UI):** OCR; PDF → Word/Excel/HTML; PDF/A conversion.
**Limited by design:** editor fonts are PDF base-14 (Latin-1 only), so non-Latin text added by the
editor is sanitised; compare is structural (page count/geometry/metadata), not a pixel diff;
linearization is a clean rewrite with object streams rather than byte-offset hints.

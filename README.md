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
   `decodeStripsAssembled()` rebuilds the full-resolution bitmap region-by-region. Above 6 MP,
   untransformed PNG/WebP files are decoded in bounded regions and written **row by row**
   directly into Flate streams that PDFBox spills to its scratch file, keeping bitmap memory
   bounded independently of image height.
6. **Genuine limits are reported, not hidden.** Operations that require a full-resolution
   transformed bitmap have a 120 MP decode ceiling and report `OUT_OF_MEMORY` instead of
   silently downsampling. Untransformed large PNG/WebP files use region streaming and
   are not subject to that full-bitmap ceiling.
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
* `ImageToPdfDeviceQualityTest` (instrumentation, required on API 30 and 34 in CI) —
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
| Export | images decoded **sequentially** and released after each page; above 6 MP the engine streams rows into the PDF instead of allocating a second full RGB buffer; JPEG sources are embedded as original DCT bytes |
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

## 6. Install, build and release

### Installing on Android

Use **`app.apk`** from a published `android-<versionCode>` [release](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/releases).
After the first signed release the [stable APK link](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/releases/latest/download/app.apk)
points to this file. Each release lists its SHA-256, certificate fingerprint, size, version and CI run.
No release asset means signing or a gate has not completed. Do **not** install an Actions ZIP, an
unsigned intermediate, a legacy debug APK or a test APK.

* Release ID: `com.arena.pdfcreator`. Minimum Android 7.0 (API 24); compile/target Android 14
  (API 34). One APK for ARM64, ARMv7, x86 and x86-64. Photo Picker and the Storage Access Framework
  handle file access; no network or broad storage permission is needed.
* The old `com.arena.pdfcreator.debug` is a **separate app**. The release can coexist with it but
  cannot inherit its private library. Export/share documents **before** removing any old app.
  To update the release, install the next `app.apk` over it without uninstalling.
* If Android asks, allow installs from the specific browser or file manager opening the APK.
  For a precise failure, run `adb install -r app.apk`. `UPDATE_INCOMPATIBLE` means a different
  signer for that ID: check the certificate; don't wipe the app to hide the error. `NO_CERTIFICATES`
  means to check the file and download source, not rename it. For `VERSION_DOWNGRADE` use a newer
  release. For `INSUFFICIENT_STORAGE` check `adb shell df -h /data`.

### One-time owner setup (before publishing)

Only use your existing **release** signing key for an existing distribution. Back up the keystore
and password separately in secure locations. Never put them in Git, CI artifacts, chat or logs.
If you have **never** issued a release for this ID, generate a key **once** on a trusted computer:

```bash
keytool -genkeypair -keystore "$HOME/pdfcreator.p12" -storetype PKCS12 -alias pdfcreator \
  -keyalg RSA -keysize 3072 -validity 14600 -dname 'CN=PDF Creator Release'
```

Set **repository secrets** under [Settings → Secrets and variables → Actions](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/settings/secrets/actions):

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64 of the binary `.p12` or `.jks` file, not a path |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Only if the alias differs from `pdfcreator` |
| `ANDROID_KEY_PASSWORD` | Only if the private key password differs from the store password |

For example, from a local checkout with owner-authorized `gh` (the second command prompts):

```bash
base64 < "$HOME/pdfcreator.p12" | tr -d '\r\n' | gh secret set ANDROID_KEYSTORE_BASE64
gh secret set ANDROID_KEYSTORE_PASSWORD
keytool -list -v -keystore "$HOME/pdfcreator.p12" -alias pdfcreator
```

For an independent pin, set repository **variable** `ANDROID_CERT_SHA256` to the public SHA-256
fingerprint printed by `keytool` (with or without colons). Protect `main` and the release tags. After
setup choose **Actions → Android CI → Run workflow → main**. A push to `main` also runs publication.
If both secrets are absent, CI explicitly reports **Publication blocked**, verifies the app on the
emulator only, and skips release signing, APK upload and publication. Partial or invalid credentials
fail the job. A passing verification-only run is **not** a release. At `2da6871` this is the
current state: [main CI](https://github.com/arafatislambksmd378-lgtm/Pdf-converter-apps/actions/runs/48957043011)
passed every build and device check, and correctly skipped publication.

### What CI verifies

The workflow keeps `./gradlew clean testDebugUnitTest assembleDebug lintDebug`, separate unit,
debug and instrumented assembly, lint XML and merged manifest checks, and `:app:assembleRelease`.
Connected tests run on API 30 and 34 with KVM. Missing tests and emulator failures fail CI.

The release job uses the highest published `android-N` plus one, starting at code **2**. Keep the
release history intact. `apkVersionName` lives in `gradle.properties`. Gradle produces a private
intermediate only. `scripts/sign-apk.sh` aligns and signs it with v2 and v3 **outside** Gradle;
`scripts/verify-apk.py` checks the actual compiled manifest, native ELF/ABI coverage, ZIP integrity,
alignment, signature, certificate and checksum. Both the candidate and the prior downloaded APK must
verify with the same certificate. For the first distribution only, a lower-code build of the same
source is signed as an update fixture. It is never published.

`scripts/test-apk.py` installs and launches the candidate on a clean Android 14 AVD, then sets up
the lower version and updates it with `adb install -r app.apk`. It verifies the installed version,
first install time, resumed dashboard, folder import of 52 images, grid controls, creation of a
51-page PDF and Manage PDF Pages edits. A separate host reader checks both PDFs. When available,
the AVD's ARM64 native bridge also runs an explicit ARM64 install and launch. Only the verified
candidate goes to publication; the uploaded GitHub asset digest must match before leaving draft.
Pull requests and development branches rehearse with an isolated emulator-only key, **never** with
release secrets, and cannot upload any APK.

A branch is verified **once**, by the `pull_request` run for its commit; pushes to `arena/**`
branches do not start a second full suite. Only `main` pushes and manual dispatches trigger the
release path, so a green PR check is the gate for merging and no unreviewed branch can publish.

### Local development and verification

```bash
# JDK 17, Android SDK 34; specify sdk.dir in local.properties if necessary.
./gradlew clean testDebugUnitTest assembleDebug lintDebug
./gradlew :app:connectedDebugAndroidTest  # with a running emulator
# Deliberately separate dev app: com.arena.pdfcreator.debug (PDF Creator (Dev))
./gradlew :app:assembleDebug

# Verify a downloaded release (Python 3.11+, SDK Build Tools 35+ on PATH).
sha256sum -c app.apk.sha256
python3 scripts/verify-apk.py app.apk  # can also pass --cert-sha256, --version-code, --version-name
adb install -r app.apk
adb shell am start -W -n com.arena.pdfcreator/.MainActivity
```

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

The existing suite last passed on the recorded CI run; validation of the current streaming update
is pending its next workflow run:

* `PageRangeTest` — parsing, odd/even, equal parts, chunking, validation.
* `PdfEngineInstrumentationTest` — merge order/content, split modes, page removal/reorder/rotate,
  blank insertion, **duplicate (exactly one copy per page)**, **extract**, **insert from another PDF
  at a given position**, protection + password enforcement, unlock, metadata write/remove,
  compression readability, edit overlays, **redaction content removal**, flatten, linearize,
  inspection, A4 normalization, output-naming collision safety, PDF header sniffing.
* `ImageToPdfQualityTest` — the real `ImageToPdfEngine` end to end: byte-identical JPEG stream,
  lossless PNG, DPI independence, rotation geometry, EXIF detection, full-resolution and streamed
  large-image embeds, batches of 50/51/100/200/500 images, page count/grouping for 1/2/3/9 images
  per page plus incomplete final groups, and output integrity.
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
* `app/src/androidTest` (required on API 30 and 34 in CI):
  `DashboardUiTest` (Compose UI), `ImagesToPdfDragReorderInstrumentedTest` (two-column layout
  assertions, a real long-press-and-drag gesture that moves a tile a full row, a no-op drag inside
  one slot, and per-card control tags) and `ImageToPdfDeviceQualityTest` (alpha `SMask`, 90/180/270 rotation, EXIF, JPEG byte
  identity and Bengali text on a real Android runtime).

Report of what was verified where: see `IMPLEMENTATION_REPORT.md`.

The Android CI build uploads the verified installable Debug APK as the `debug-apk` workflow
artifact. Run `Android CI` with `workflow_dispatch`, then download that artifact from the completed
run's **Artifacts** section.

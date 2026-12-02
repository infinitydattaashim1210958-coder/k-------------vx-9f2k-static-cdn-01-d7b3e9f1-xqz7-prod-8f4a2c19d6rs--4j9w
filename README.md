# CloudShelf — Native Android PDF, Office & Productivity Studio

Kotlin + Jetpack Compose + Rust (`libartefact.so`) Android application (`com.cloudshelf.reader`) combining a GitHub-backed encrypted PDF cloud library with Artefact's native document engine, Liquid Glass design system (`:backdrop`), and personal productivity suite.

## Repository layout

- `android-app/` — Android Gradle project (`:app` and `:backdrop` modules; open in Android Studio or build with Gradle 8.10.2 / JDK 17)
- `engine/` — Rust document & imaging workspace (`artefact-mobile`, `artefact-mobile-bindgen`, `pdfcraft-*`, `wordcraft`, `deckcraft`, `gridcraft`, `lightcraft`, vendored patches under `engine/vendor/`, `Cargo.lock`, `rust-toolchain.toml`, fonts, Lucide licenses, and `ocrs` `.rten` models)
- `catalogue.json` — versioned book catalogue (`schemaVersion: 1`) fetched by CloudShelf from `main`
- `docs/` — architecture migration plan, feature integration matrix, dependency compatibility, attribution, and integration progress logs
- `.github/workflows/android-ci.yml` — CI pipeline running Rust engine tests, JVM unit tests, Android Lint, Stub Debug APK, and Full Native Debug APK (`libartefact.so` + UniFFI + OCR models)
- `server.mjs` / `package.json` — lightweight Node.js workspace & catalogue console on port `3000` for web preview environments

## Owner workflow: add a new book (no APK rebuild)

1. Upload the PDF as a **Release asset** on this repository.
2. Compute SHA-256 of the file:
   ```bash
   sha256sum my-book.pdf
   ```
3. Add an entry to `catalogue.json` on `main`:

```json
{
  "id": "unique-book-id",
  "title": "Book Title",
  "authors": ["Author Name"],
  "description": "Optional description",
  "categoryIds": ["general"],
  "language": "en",
  "coverUrl": null,
  "releaseTag": "1.1.2",
  "assetName": "my-book.pdf",
  "downloadUrl": "https://github.com/OWNER/REPO/releases/download/TAG/my-book.pdf",
  "fileSize": 12345678,
  "sha256": "64-char-hex-sha256",
  "pageCount": 190,
  "publishedAt": "2026-11-20",
  "featured": false,
  "tags": ["tag1"]
}
```

4. Commit & push `catalogue.json`. Users pull-to-refresh or wait for background sync — the new book appears without an APK update.

## Build & install

### GitHub Actions (CI builds both Stub & Full Native APKs)

1. Go to **Actions** → **Build CloudShelf Android APK** → **Run workflow**
2. Wait for `rust-engine-tests`, `build-and-test`, and `build-native-apk` to complete
3. Download `CloudShelf-Native-Debug-APK` (full native `libartefact.so` + `.rten` OCR + Office/Photo engines) or `CloudShelf-Debug-APK` (Kotlin fallback stub mode)

### Local builds

**Full Native Build (requires JDK 17, Android SDK 35, NDK r27, Rust `1.99.0`, `cargo-ndk`):**
```bash
cd engine
cargo test --locked -p artefact-mobile
cd ../android-app
gradle assembleDebug
# APK: android-app/app/build/outputs/apk/debug/app-debug.apk
```

**Kotlin-Only Stub Mode (no Rust/NDK required):**
```bash
cd android-app
gradle testDebugUnitTest lintDebug assembleDebug -Pcloudshelf.skipRust=true
```

**Node.js Workspace Console (preview environment):**
```bash
npm run lint
npm run build
npm run dev   # http://0.0.0.0:3000
```

## Security model (summary)

- Offline PDFs are stored **only** in app-private `noBackupFilesDir`
- Encryption: **AES-256-GCM**, chunked streaming format `CSPDF1`
- Per-book DEK wrapped by a master key inside **Android Keystore**
- SHA-256 verified before encryption and cached online playback
- Catalogue URLs and PDF download URLs must be HTTPS and on an explicit host allowlist
- Online reading uses a **bounded 150 MB LRU temporary cache** (`OnlinePdfCacheManager`)
- Removing an offline copy never deletes reading progress, bookmarks, or annotations
- `DocumentUriHelper.shareFile` blocks sharing files inside `noBackupFilesDir`

**Limits:** Rooted devices / instrumentation / screenshots can still expose content while it is rendered. This is not DRM.

## Document engines & features

- **Dual-mode PDF engine (`PdfDocumentEngine`)**: uses native Rust `pdfcraft` via `ArtefactNativeBridge` + UniFFI when `libartefact.so` is bundled (search, text selection, outline, reading blocks/reflow, AcroForm filling, PKCS#12 digital signatures & honest crypto verification, OCR, PDF page tools), with automatic Android `PdfRenderer` / `PdfDocument` fallback in stub builds.
- **Office & Multi-Format**: Word (`.docx`, `.docm`, `.dotx`, `.doc`, `.odt`, `.rtf`, `.md`, `.txt`), Spreadsheets (`.xlsx`, `.xlsm`, `.xlsb`, `.xls`, `.ods`, `.csv`, `.tsv`), Presentations (`.pptx`, `.ppsx`, `.potx`, `.ppt`), EPUB, CBZ comics, and images.
- **Productivity & Imaging**: Room v3 Notes & Folders, Mind Map, To-Do & Shopping Lists, Thought of the Day, AAC Voice Memos, Non-destructive Photo Editor, Document Scanner, translucent `QuickPreviewActivity`, and 4 Home-Screen Widgets.

## Tests & verification status

- **JVM unit tests (`android-app/app/src/test/java/com/cloudshelf/reader/`)**: `SecurityAndCatalogueTest`, `ReaderAndAnnotationTest`, `ProductivityAndMigrationTest`, `OfficeAndSpreadsheetTest`, `QuickPreviewAndPdfToolsTest` (source implemented; live execution requires JDK + Gradle).
- **Rust tests (`engine/`)**: `cargo test --locked -p artefact-mobile` (source & `Cargo.lock` + `vendor/` complete; live execution requires Rust `1.99.0`).
- Release signing secrets are not configured in CI (debug APK builds only).

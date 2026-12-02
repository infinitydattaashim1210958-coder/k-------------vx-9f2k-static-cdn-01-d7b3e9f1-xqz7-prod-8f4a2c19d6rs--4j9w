# CloudShelf × Artefact Architecture Migration Plan

## 1. Guiding Principles

1. **CloudShelf Ownership**: `com.cloudshelf.reader` remains the sole application ID, namespace, and product identity.
2. **Zero Regression on Cloud Core**: GitHub `catalogue.json` sync (`LibraryRepositoryImpl`), `OnlinePdfCacheManager` (150 MB bounded LRU + SHA-256), and `OfflineVaultManager` (`CSPDF1` chunked AES-256-GCM + AndroidKeyStore DEK wrapping) remain authoritative.
3. **Non-Destructive Room Upgrades**: `CloudShelfDatabase` advances from `version = 2` to `version = 3` strictly via `MIGRATION_2_3`, preserving `books`, `categories`, `book_category_cross_ref`, `reading_progress`, `bookmarks`, `annotations`, `offline_books`, and `reader_preferences`.
4. **Unified Document Abstraction**: `DocumentEngine` + `ArtefactNativeBridge` unify cloud books, encrypted offline vault PDFs, and local Office/PDF/Markdown/Image files behind a single lifecycle-safe interface.

## 2. Target Package Architecture (`android-app/app/src/main/java/com/cloudshelf/reader/`)

```text
com.cloudshelf.reader/
├── CloudShelfApp.kt                  # Hilt + WorkManager + OCR model prep + Vault cleanup
├── MainActivity.kt                   # Unified navigation + Intent/Widget deep-link routing
├── core/
│   ├── common/CloudShelfConfig.kt    # GitHub repo coordinates & host allowlist
│   ├── design/                       # Adapted Liquid Glass Design System (CloudShelf palette)
│   │   ├── GlassMotion.kt            # Spring specs & reduced-motion support
│   │   ├── GlassStyle.kt             # Presets (Default, Frosted, Crystal, Lite) & Settings
│   │   ├── AdaptiveGlass.kt          # Backdrop layers, Aurora/Liquid wallpapers, API 26+ fallback
│   │   ├── GlassComponents.kt        # GlassSurface, GlassPill, GlassCircle, GlassTabs, MorphButton, GlassLoader
│   │   └── GlassHaptics.kt           # Tactile feedback helpers
│   ├── document/                     # Format detection & unified document URI staging
│   ├── engine/                       # DocumentEngine, PdfDocumentEngine, AdditionalFormatEngines
│   ├── pdf/OnlinePdfCacheManager.kt  # Preserved bounded online cache
│   ├── rustbridge/                   # UniFFI Kotlin bindings loader + ArtefactNativeBridge
│   └── security/                     # Preserved CSPDF1 Vault, Keystore wrapper & DigitalIdStore
├── data/
│   ├── local/                        # CloudShelfDatabase (v3), DAOs, Entities, ProductivityEntities
│   ├── remote/                       # CatalogueParser, CatalogueRemoteDataSource
│   └── repository/                   # Library, UserActivity, Productivity, LocalDocument repos
├── di/AppModule.kt                   # Hilt bindings for Room v3, Engines, NativeBridge, Repos
├── domain/
│   ├── model/                        # Book, Category, Annotations, Productivity, Office models
│   └── repository/                   # Repository interfaces
└── feature/
    ├── home/                         # Unified Dashboard (Continue Reading, Featured, Productivity, Quick Actions)
    ├── categories/                   # Cloud Catalogue Categories
    ├── library/                      # Cloud + Local Recent Documents unified library
    ├── search/                       # Global search across Books, Local Docs, and Notes
    ├── bookdetail/                   # CloudShelf book detail + Download/Encrypt/Read
    ├── offline/                      # Encrypted Offline Vault manager & DownloadWorker
    ├── reader/                       # Advanced PDF Reader, TTS Service, Annotations, Search, Lens
    ├── pdfeditor/                    # Page Organizer, PDF Toolkit, Forms, Digital Signatures
    ├── word/                         # Word / ODT / RTF / Markdown / TXT Viewer & Editor
    ├── spreadsheet/                  # Excel / ODS / CSV / TSV Grid & Formula Engine
    ├── presentation/                 # PowerPoint / PPTX / PPT Slide Deck & Presentation Mode
    ├── notes/                        # Notes, Folders, Thought of the Day, Mind Map
    ├── todo/                         # To-Do Lists
    ├── shopping/                     # Shopping Lists
    ├── voice/                        # Voice Memo Recorder & Waveform Player
    ├── photoeditor/                  # Non-destructive Photo Develop & Markup Editor
    ├── quickpreview/                 # Translucent floating QuickPreviewActivity
    ├── widgets/                      # Notes, Thought, To-Do & Recent Home-Screen Widgets
    └── settings/                     # Catalogue, Vault/Cache, Liquid Glass, Third-Party Notices
```

## 3. Unified Navigation Architecture

Top-level destinations in `MainActivity.kt` use CloudShelf's Liquid Glass bottom bar (`GlassNavBar`):
1. **Home** — Continue Reading (Cloud + Local), Featured Books, Quick Actions, Active To-Do & Thought of the Day cards, Offline Vault status.
2. **Explore** — CloudShelf Catalogue & Categories (pull-to-refresh GitHub `catalogue.json`).
3. **Library** — Cloud Books + Local/Imported Documents + Recent History + Search.
4. **Tools** — Document Studio (Merge, Split, Compress, Protect, Images-to-PDF, Text-to-PDF, Create Word/Sheet, Photo Editor, Sign PDF).
5. **Notes** — Notes, Folders, Mind Map, To-Do Lists, Shopping Lists, Thought of the Day, Voice Memos.
6. **Offline** — Encrypted `CSPDF1` Offline Vault.
7. **Settings** — Sync & Catalogue URL, Storage Management, Liquid Glass & Motion preferences, Digital IDs & Trusted Certificates, Third-Party Licenses.

## 4. Native Engine & Security Boundary

- **Rust Workspace (`/engine`)**: Houses `pdfcraft-*` crates, `artefact-mobile` (UniFFI), `bindgen`, vendored `hayro`/`lopdf`/`vello`/`wordcraft`/`deckcraft` patches, fonts, Lucide icons, and `ocrs` `.rten` models.
- **Encrypted Vault Interop**: Offline CloudShelf books stay encrypted at rest as `.cspdf` in `noBackupFilesDir`. When opened in the reader, `OfflineVaultManager.openDecryptedDescriptor()` (or private session stream unlinked on open) supplies read-only bytes to `PdfDocumentEngine` / `ArtefactNativeBridge` and cleans up session files on close or `CloudShelfApp.onCreate()`.
- **Graceful Fallback**: When `libartefact.so` is not bundled (e.g., JVM unit tests or `-Pcloudshelf.skipRust=true` Kotlin-only builds), `ArtefactNativeBridge.isAvailable` returns `false`, and CloudShelf seamlessly uses Android `PdfRenderer` / `PdfDocument`, `MarkdownDocumentEngine`, `EpubDocumentEngine`, `ComicDocumentEngine`, pure-Kotlin CSV/TSV grid engine, and Android `ColorMatrix` photo pipeline.

# Third-Party Notices & Attributions — CloudShelf

CloudShelf (`com.cloudshelf.reader`) integrates open-source components, native libraries, icons, fonts, and ML models from **Artefact** and its upstream projects. All upstream copyright notices, license files, and attribution requirements are preserved below.

---

## 1. Artefact (formerly ClearPDF)
- **Source**: https://github.com/Chethan616/Artefact
- **Copyright**: Copyright (c) 2026 Chethan616
- **License**: MIT License OR Apache License, Version 2.0
- **Adapted Components in CloudShelf**:
  - Rust mobile document bridge (`engine/mobile/`) and workspace crates (`engine/crates/`)
  - Liquid Glass UI design system components adapted to CloudShelf (`core/design/`)
  - Quick Preview (`feature/quickpreview/`), Notes/Todo/Voice/Photo workflows (`feature/notes/`, `feature/todo/`, `feature/voice/`, `feature/photoeditor/`), Spreadsheet/Word/Slides viewers, and Home-Screen Widgets (`feature/widgets/`).
- **Modification Notice**: Adapted for CloudShelf's `com.cloudshelf.reader` package, Room database persistence, Hilt DI, Kotlin 2.0.21 compatibility, `minSdk = 26` fallbacks, and integration with CloudShelf's encrypted offline vault.

## 2. PdfCraft & PdfCraft for Android
- **Source**: https://github.com/storytold/pdfcraft & https://github.com/artcraft-android/pdfcraft-android
- **Copyright**: Copyright (c) 2026 ArtCraft Team and the PdfCraft contributors; storytold and the PdfCraft contributors
- **License**: MIT License OR Apache License, Version 2.0

## 3. Office & Imaging Engines (storytold)
- **WordCraft** (`https://github.com/storytold/wordcraft`) — MIT OR Apache-2.0 (`wordcraft-engine`, `wordcraft-fonts` with Android patches in `engine/vendor/`).
- **DeckCraft** (`https://github.com/storytold/deckcraft`) — MIT OR Apache-2.0 (`deckcraft-model`, `deckcraft-pptx`, `deckcraft-render`, `deckcraft-pdf`, `deckcraft-fonts`).
- **GridCraft** (`https://github.com/storytold/gridcraft`) — MIT OR Apache-2.0 (`gridcraft-engine`, `gridcraft-xlsx`, `gridcraft-chart`, `gridcraft-pdf`).
- **LightCraft** (`https://github.com/storytold/lightcraft`) — MIT OR Apache-2.0 (`lightcraft-codecs`, `lightcraft-develop`, `lightcraft-pipeline`, `lightcraft-raster`).
- **krilla** (`https://github.com/storytold/craft-libs`) — MIT OR Apache-2.0.

## 4. AndroidLiquidGlass & Shapes (`backdrop`)
- **Source**: https://github.com/Kyant0/AndroidLiquidGlass (`android-app/backdrop/`)
- **Copyright**: Copyright 2024 Kyant
- **License**: Apache License, Version 2.0
- **Modification Notice**: `LayerRecorder.kt` modified to replace Kotlin 2.2 `-Xcontext-parameters` with a standard parameter for Kotlin 2.0.21 compatibility; `InverseLayerScope.kt` modified to omit Compose UI 1.9+ `GraphicsLayerScope.blendMode` / `colorFilter` overrides for Compose BOM `2024.10.01` (`1.7.5`) compatibility; module `minSdk` adjusted to 26 with runtime API guards (`Build.VERSION_CODES.S` / `TIRAMISU`).
- **io.github.kyant0:shapes**: Apache License, Version 2.0.

## 5. PDF Rendering, Fonts, Icons, OCR & Bindings
- **hayro / hayro-interpret / hayro-syntax / hayro-cmap / hayro-jbig2 / hayro-postscript** — Apache-2.0 OR MIT, Copyright the hayro authors (vendored patches in `engine/vendor/`).
- **Foxit standard-14 substitute fonts** (`engine/vendor/hayro-interpret/assets/*.pfb`) — Copyright 2014 PDFium Authors; original code Copyright 2014 Foxit Software Inc. Redistributed under BSD-3-Clause (`LICENSE_FOXIT`).
- **Adobe CMap resources** (`hayro-cmap`) — Copyright 1990-2023 Adobe. BSD-3-Clause.
- **lopdf** — MIT (vendored patch in `engine/vendor/lopdf`).
- **vello_cpu / vello_common** — Apache-2.0 OR MIT.
- **pulldown-cmark** — Copyright Raph Levien, Marcus Klaas de Vries, and contributors — MIT.
- **UniFFI** (`https://github.com/mozilla/uniffi-rs`) — MPL-2.0.
- **JNA** (`https://github.com/java-native-access/jna`) — Dual-licensed LGPL-2.1 / Apache-2.0 (used under Apache-2.0).
- **Ocrs text-recognition models** (`engine/assets/models/*.rten`) — By Robert Knight — **CC-BY-SA-4.0** (shipped unmodified with `engine/assets/models/ATTRIBUTION.txt` and `*.LICENCE.txt`).
- **Lucide icons** (`engine/assets/icons/*.svg`) — Lucide Contributors — ISC License (`LICENSE-lucide.txt`).
- **Bundled Fonts** (`engine/assets/fonts/`):
  - Inter — SIL Open Font License 1.1 (`OFL-Inter.txt`)
  - JetBrains Mono — SIL Open Font License 1.1 (`OFL-JetBrainsMono.txt`)
  - Dancing Script — Copyright 2016 The Dancing Script Project Authors — SIL OFL 1.1 (`OFL-DancingScript.txt`)
  - Source Sans 3 & Source Serif 4 — Adobe — SIL OFL 1.1 (`OFL-SourceSans3.txt`, `OFL-SourceSerif4.txt`).
- **AndroidX, Jetpack Compose, Hilt, Room, WorkManager, ExifInterface, Kotlin Coroutines** — Apache License, Version 2.0.

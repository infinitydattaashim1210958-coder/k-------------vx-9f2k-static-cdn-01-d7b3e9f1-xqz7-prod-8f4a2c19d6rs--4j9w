# Artefact Attribution & License Compliance Guide

This document tracks source provenance and modification notices for files integrated from **Artefact** (`https://github.com/Chethan616/Artefact`) into **CloudShelf** (`com.cloudshelf.reader`).

## License Compatibility Summary

| Upstream Component | License | Compatible with CloudShelf? | Required Obligations |
|---|---|---|---|
| Artefact Kotlin/Rust code | MIT OR Apache-2.0 | Yes | Retain copyright & NOTICE; state modifications in adapted files |
| `backdrop` (`com.kyant.backdrop`) | Apache-2.0 | Yes | Retain `LICENSE`, copyright header, and modification notice in `LayerRecorder.kt` & `build.gradle.kts` |
| `storytold` Office/Imaging crates | MIT OR Apache-2.0 | Yes | Retain `NOTICE` & vendored crate `LICENSE-*` files |
| `hayro` + Foxit + Adobe CMap | MIT/Apache-2.0 + BSD-3-Clause | Yes | Bundle `LICENSE-foxit.txt` in app assets & preserve CMap notice |
| `ocrs` `.rten` models | CC-BY-SA-4.0 | Yes (unmodified model files) | Ship unmodified `.rten` binaries alongside `ATTRIBUTION.txt` and `*.LICENCE.txt` |
| `uniffi` | MPL-2.0 | Yes | File-level copyleft applies only to `uniffi` crate itself; generated Kotlin bindings are unencumbered |
| `jna` | Apache-2.0 / LGPL-2.1 | Yes | Used under Apache-2.0 |
| `OFL-1.1` Fonts & `ISC` Lucide Icons | OFL-1.1 / ISC | Yes | Bundle `OFL-*.txt` and `LICENSE-lucide.txt` in app assets (`licences/`) |

## Files Containing Upstream Attribution Headers
- `/android-app/backdrop/**` — Retains `Copyright 2024 Kyant` Apache-2.0 headers and modification notes.
- `/engine/**` — Retains upstream `NOTICE`, `LICENSE-*`, `vendor/*/LICENSE*`, and `assets/models/ATTRIBUTION.txt`.
- `/THIRD_PARTY_NOTICES.md` & `/docs/THIRD_PARTY_NOTICES.md` — Complete consolidated notices surfaced in CloudShelf Settings.

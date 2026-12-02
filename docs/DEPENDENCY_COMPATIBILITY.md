# Dependency & Toolchain Compatibility Analysis

## 1. Build Toolchain Comparison

| Component | CloudShelf (Baseline) | Artefact (Reference) | Resolution Strategy |
|---|---|---|---|
| **AGP** | `8.7.2` | `9.2.1` | Retain CloudShelf `8.7.2` (compatible with Gradle 8.10.2 & Hilt 2.52 + KSP 2.0.21) |
| **Gradle Wrapper** | `8.10.2` | `9.8.2` | Retain `8.10.2` for AGP `8.7.2` stability |
| **Kotlin** | `2.0.21` | `2.3.21` | Retain `2.0.21` to preserve KSP `2.0.21-1.0.26` & Hilt `2.52`; refactor `backdrop/LayerRecorder.kt` `context(...)` parameter so `-Xcontext-parameters` is unnecessary |
| **KSP** | `2.0.21-1.0.26` | None (no Room/Hilt) | Retain `2.0.21-1.0.26` for Room & Hilt |
| **Java / JVM Target** | Java `17` | Java `17` | Fully compatible (`17`) |
| **minSdk** | `26` | App `26`, `backdrop` `29` | Preserve `minSdk = 26` across both `:app` and `:backdrop`; gate `RenderEffect` (API 31+), `RuntimeShader`/AGSL (API 33+), and `ImageDecoder` (API 28+) with runtime `Build.VERSION.SDK_INT` checks |
| **compileSdk / targetSdk** | `35` / `35` | `37` / `37` | Retain `compileSdk = 35` / `targetSdk = 35` (all API 31/33/34 checks compile on SDK 35; no SDK 37-exclusive APIs required) |

## 2. Library Compatibility Matrix

| Library | CloudShelf | Artefact | Resolution |
|---|---|---|---|
| **Compose BOM** | `2024.10.01` | `2026.09.00` | Retain `2024.10.01` (Compose UI `1.7.5` includes `GraphicsLayer`, `rememberGraphicsLayer()`, `asComposeRenderEffect()`); `InverseLayerScope.kt` omits Compose `1.9+` `GraphicsLayerScope.blendMode`/`colorFilter` overrides |
| **Material 3** | BOM (`1.3.0`) | `1.5.0-beta02` (Expressive `LoadingIndicator`) | Retain stable BOM Material 3 (`1.3.0`); implement `GlassLoader` morphing shape indicator with standard Compose `Canvas` + `Animatable` instead of pulling unstable alpha/beta M3 |
| **io.github.kyant0:shapes** | None | `1.0.0` (Apache-2.0) | Add `io.github.kyant0:shapes:1.0.0` for `:backdrop` & `GlassShapes` |
| **net.java.dev.jna:jna** | None | `5.19.1` (`@aar`, Apache-2.0) | Add `net.java.dev.jna:jna:5.19.1@aar` for UniFFI Kotlin bindings |
| **androidx.exifinterface** | None | `1.4.1` | Add `androidx.exifinterface:exifinterface:1.3.7` (SDK 35 compatible) |
| **Room / Hilt / WorkManager / OkHttp / Coil / Serialization** | Present (`2.6.1`, `2.52`, `2.9.1`, `4.12.0`, `2.7.0`, `1.7.3`) | None | Retained as CloudShelf backbone |
| **Rust Engine (`artefact-mobile`)** | None | Rust `1.99.0` (`rust-toolchain.toml`, MSRV `1.95`), `uniffi = "=0.32.2"`, `cargo-ndk 4.1.2`, NDK `27.2.12479018` | Integrate `/engine` workspace with `Cargo.lock` and vendored crates (`vendor/*`) + optional Gradle `CargoNdkBuild` & `UniffiBindgen` tasks (`-Pcloudshelf.skipRust=true` allows Kotlin-only builds without NDK) |

## 3. Manifest & Permission Audit

- **Preserved CloudShelf permissions**: `INTERNET`, `ACCESS_NETWORK_STATE` (required for GitHub `catalogue.json` and release asset downloads).
- **Added scoped permissions**:
  - `RECORD_AUDIO` — requested at runtime only when recording voice memos.
  - `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MEDIA_PLAYBACK` — used strictly by `ReadAloudService` during active TTS playback.
- **Rejected permissions**: No `SYSTEM_ALERT_WINDOW`, `MANAGE_EXTERNAL_STORAGE`, or `READ_PHONE_STATE`. Quick Preview uses translucent Activity themes and scoped URI grants (`FLAG_GRANT_READ_URI_PERMISSION`).
- **FileProvider authority**: Retained `${applicationId}.exportprovider` (expanded `<paths>` in `res/xml/file_paths.xml` to permit user-initiated export/share of edited PDFs, Office exports, photos, and voice memos without exposing `noBackupFilesDir` offline vault files).

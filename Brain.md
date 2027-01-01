# Brain.md: VoxBridge

Last updated: 2027-01-01

## Overview
VoxBridge is a modular, extensible offline-first Android voice and AI utility platform built in Kotlin with Jetpack Compose, Material 3, Room, DataStore, Google ML Kit On-Device Translation (`17.0.3`), Android `InputMethodService` (IME), floating `WindowManager` overlay (`TYPE_APPLICATION_OVERLAY`, `foregroundServiceType="microphone"`), and an ARM64 C/JNI bridge for Telegram TinyASR (`dkaraush/tinyasr`).
- **Package / Namespace**: `com.example` (`applicationId = "com.aistudio.voxbridge.mrxkqp"`)
- **Verified Commands**:
  - `compile_applet` (APK debug build succeeded; copied to `app/Apk/VoxBridge-debug.apk`)
  - `./gradlew :app:testDebugUnitTest` (14 tests passed, 0 failures, 0 skipped)
- **Container Environment Note**: AI Studio container has `/opt/android/sdk` without Android NDK, CMake, or Rust (`rustc`/`cargo`). Native C/JNI sources (`app/src/main/cpp/`), `native/build_tinyasr_android.sh`, `.github/workflows/build-tinyasr-apk.yml`, and `NATIVE_SETUP.md` are included and wired conditionally in `app/build.gradle.kts` via `-PenableNativeTinyAsr=true` or presence of `app/src/main/jniLibs/arm64-v8a/libtinyasr.a`.

## Map
| Path | What it does | Depends on | Used by |
|---|---|---|---|
| `metadata.json` | AI Studio project name (`VoxBridge`), description, capabilities | - | Platform |
| `settings.gradle.kts` | Gradle repositories & `rootProject.name = "VoxBridge"` | - | Gradle |
| `gradle/libs.versions.toml` | Dependency & plugin catalog (ML Kit `17.0.3`, Serialization `1.10.0`) | - | `app/build.gradle.kts` |
| `app/build.gradle.kts` | App config, conditional ARM64 NDK/CMake, Room KSP, Compose | `libs.versions.toml` | Gradle |
| `app/src/main/AndroidManifest.xml` | Mic/Overlay/FGS permissions, `VoxBridgeImeService`, `FloatingMicOverlayService`, `FileProvider` | XML configs | Android OS |
| `app/src/main/cpp/` | `tinyasr.h`, `tinylid.h`, `tinyasr_jni.c`, `CMakeLists.txt` (aligned with `dkaraush/tinyasr` C API) | Rust `libtinyasr.a` | `TinyAsrNativeBridge` |
| `.github/workflows/build-tinyasr-apk.yml` | Reproducible CI building ARM64 `libtinyasr.a` + `libtinyasr_jni.so`, running tests, uploading debug APK | GitHub Actions, Rust, NDK | Cloud build |
| `native/build_tinyasr_android.sh` & `NATIVE_SETUP.md` | Automated ARM64 Rust + NDK build script & zero-PC CI instructions | `dkaraush/tinyasr` | CI / Developer |
| `app/src/main/java/com/example/core/` | Shared models (`SupportedLanguages`, `FloatingMicMode`), engine interfaces, audio capture/decode | Android SDK | Engines, UI, Services |
| `app/src/main/java/com/example/engine/` | `TinyAsrNativeBridge`, `TinyAsrManifestRepository`, `TinyAsrSpeechEngine`, `MlKitTranslationEngine` | `core/`, ML Kit, OkHttp | Repositories, Services |
| `app/src/main/java/com/example/models/ModelPackManager.kt` | SAF `.tzf.gz` import, streaming progress, retry backoff, GZIP unpack, SHA-256 verification, auto-setup | `data/`, `engine/tinyasr/` | `ModelManagerScreen` |
| `app/src/main/java/com/example/data/local/` | Room DB (`InstalledPackEntity`, `HistoryEntity`) & DataStore `SettingsRepository` | Room, DataStore | `AppContainer`, ViewModel |
| `app/src/main/java/com/example/ime/` | `VoxBridgeImeService` (`InputConnection`) & `ImeTextBridge` (cursor insert + Gboard preview mode) | `core/`, `VoxBridgeApplication` | OS IME, Overlay, UI |
| `app/src/main/java/com/example/overlay/FloatingMicOverlayService.kt` | Draggable compact floating pill with `COPY`/`IME` mode switch, Copy/Insert/Clear, waveform, honest error bar | `core/`, `ime/` | OS Overlay, Dashboard |
| `app/src/main/java/com/example/export/TranscriptExporter.kt` | TXT and SubRip `.srt` formatter | `core/model/` | `VoiceWorkspace`, `AudioFile` |
| `app/src/main/java/com/example/permissions/PermissionCenter.kt` | Permission & IME status checks and system settings intents | Android SDK | UI, Services |
| `app/src/main/java/com/example/VoxBridgeApplication.kt` | `AppContainer` DI & `VoicePipelineCoordinator` | All modules | `MainActivity`, Services |
| `app/src/main/java/com/example/ui/` | M3 theme/fonts, type-safe routes, `VoxBridgeViewModel`, searchable language dialogs, 7 screens | `VoxBridgeApplication` | `MainActivity` |
| `app/src/test/java/com/example/` | Unit, Robolectric & Compose UI tests (`@Config(sdk = [36])`) | JUnit, Robolectric | Gradle test runner |
| `app/Apk/VoxBridge-debug.apk` | Copied debug APK for direct download | `app-debug.apk` | User download |

## Ripple rules
- Keep `namespace = "com.example"` in `app/build.gradle.kts` unchanged; `applicationId` is `com.aistudio.voxbridge.mrxkqp`.
- Never remove `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` from `metadata.json`.
- `TinyAsrNativeBridge` catches `UnsatisfiedLinkError` and reports honest `EngineRuntimeState.NativeLibraryMissing` when `libtinyasr_jni.so` is absent; never emit fake transcripts.
- `VoxBridgeImeService` / `ImeTextBridge` must never call `performEditorAction(IME_ACTION_SEND)` automatically.
- Robolectric tests must keep `@Config(sdk = [36])` (Robolectric 4.16.1 does not support API 37).

## Change log (newest first, at most 15 entries)
- 2027-01-01: Upgraded language dialogs, TinyASR JNI + GitHub Actions CI, streaming downloads, and Gboard Preview/Copy floating pill.
  - Files: `Models.kt`, `EngineInterfaces.kt`, `MlKitTranslationEngine.kt`, `TinyAsrManifestRepository.kt`, `TinyAsrSpeechEngine.kt`, `SettingsRepository.kt`, `ModelPackManager.kt`, `ImeTextBridge.kt`, `VoxBridgeApplication.kt`, `VoxBridgeViewModel.kt`, `SharedComponents.kt`, `VoiceWorkspaceScreen.kt`, `SettingsScreen.kt`, `DashboardScreen.kt`, `AudioFileScreen.kt`, `ModelManagerScreen.kt`, `OverlayImeScreen.kt`, `FloatingMicOverlayService.kt`, `NativeGuideScreen.kt`, `MainActivity.kt`, `app/src/main/cpp/*`, `native/build_tinyasr_android.sh`, `NATIVE_SETUP.md`, `.github/workflows/build-tinyasr-apk.yml`, tests, `app/Apk/VoxBridge-debug.apk`, `Brain.md`
  - Changed: Replaced 10-language chips with searchable multi-select TinyASR input & full ML Kit target dialogs (with auto-download); fixed upstream `dkaraush/tinyasr` C/JNI signatures & added reproducible GitHub Actions ARM64 build workflow; added byte/retry download progress & one-tap helper/pack auto-setup; added `PREVIEW_COPY` (keep Gboard) vs `DIRECT_IME` floating pill mode & refreshed `app/Apk/VoxBridge-debug.apk`.
  - Impacts: `TranslationEngine` now requires `supportedLanguageCodes`; `FloatingMicOverlayService` honors `FloatingMicMode` and compact sizing.
  - Breaks / risks: Container still lacks NDK/Rust, so `app/Apk/VoxBridge-debug.apk` needs the GitHub Actions workflow run to bundle `libtinyasr_jni.so` for offline ASR.
  - Improves: Full language coverage, seamless setup/retries, honest native/helper readiness, and Gboard compatibility.
  - Checked by: `./gradlew :app:testDebugUnitTest` (14 passed), `compile_applet`, `ls -lh app/Apk/VoxBridge-debug.apk`.
- 2027-01-01: Copied built debug APK to `app/Apk/VoxBridge-debug.apk`.
  - Files: `app/Apk/VoxBridge-debug.apk`, `Brain.md`
  - Changed: Created `app/Apk/` and copied `app/build/outputs/apk/debug/app-debug.apk` there for download.
  - Checked by: `ls -lh app/Apk/VoxBridge-debug.apk`, `compile_applet`.
- 2027-01-01: Implemented full VoxBridge modular platform, native C/JNI setup, UI screens, and tests.
  - Files: `Brain.md`, `metadata.json`, `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `AndroidManifest.xml`, `app/src/main/cpp/*`, `native/build_tinyasr_android.sh`, `NATIVE_SETUP.md`, `app/src/main/java/com/example/**`, `app/src/main/res/**`, `app/src/test/java/com/example/**`
  - Changed: Built modular core interfaces, TinyASR JNI bridge & manifest parser, `.tzf.gz` SAF importer, ML Kit offline translation, IME service, floating pill overlay, MediaCodec audio decoder, TXT/SRT exporter, Room + DataStore persistence, custom M3 theme/typography/icons, and 7 Compose screens.
  - Checked by: `compile_applet` (succeeded) and `./gradlew :app:testDebugUnitTest` (succeeded).

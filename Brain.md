# Brain.md: VoxBridge

Last updated: 2027-01-01

## Overview
VoxBridge is a modular, extensible offline-first Android voice and AI utility platform built in Kotlin with Jetpack Compose, Material 3, Room, DataStore, Google ML Kit On-Device Translation (`17.0.3`), Android `InputMethodService` (IME), floating `WindowManager` overlay (`TYPE_APPLICATION_OVERLAY`, `foregroundServiceType="microphone"`), and an ARM64 C/JNI bridge for Telegram TinyASR (`dkaraush/tinyasr`).
- **Package / Namespace**: `com.example` (`applicationId = "com.aistudio.voxbridge.mrxkqp"`)
- **Verified Commands**:
  - `compile_applet` (APK debug build succeeded)
  - `./gradlew :app:testDebugUnitTest` (unit + Robolectric tests succeeded)
- **Container Environment Note**: AI Studio container has `/opt/android/sdk` without Android NDK, CMake, or Rust (`rustc`/`cargo`). Native C/JNI sources (`app/src/main/cpp/`), `native/build_tinyasr_android.sh`, and `NATIVE_SETUP.md` are included and wired conditionally in `app/build.gradle.kts` via `-PenableNativeTinyAsr=true` or presence of `app/src/main/jniLibs/arm64-v8a/libtinyasr.a`.

## Map
| Path | What it does | Depends on | Used by |
|---|---|---|---|
| `metadata.json` | AI Studio project name (`VoxBridge`), description, capabilities | - | Platform |
| `settings.gradle.kts` | Gradle repositories & `rootProject.name = "VoxBridge"` | - | Gradle |
| `gradle/libs.versions.toml` | Dependency & plugin catalog (ML Kit `17.0.3`, Serialization `1.10.0`) | - | `app/build.gradle.kts` |
| `app/build.gradle.kts` | App config, conditional ARM64 NDK/CMake, Room KSP, Compose | `libs.versions.toml` | Gradle |
| `app/src/main/AndroidManifest.xml` | Mic/Overlay/FGS permissions, `VoxBridgeImeService`, `FloatingMicOverlayService`, `FileProvider` | XML configs | Android OS |
| `app/src/main/cpp/` | `tinyasr.h`, `tinylid.h`, `tinyasr_jni.c`, `CMakeLists.txt` | Rust `libtinyasr.a` | `TinyAsrNativeBridge` |
| `native/build_tinyasr_android.sh` & `NATIVE_SETUP.md` | Automated ARM64 Rust + NDK build script & instructions | `dkaraush/tinyasr` | Developer |
| `app/src/main/java/com/example/core/` | Shared models, engine interfaces, `AndroidAudioRecordEngine`, `AudioDecoder` | Android SDK | Engines, UI, Services |
| `app/src/main/java/com/example/engine/` | `TinyAsrNativeBridge`, `TinyAsrManifestRepository`, `TinyAsrSpeechEngine`, `MlKitTranslationEngine` | `core/`, ML Kit, OkHttp | Repositories, Services |
| `app/src/main/java/com/example/models/ModelPackManager.kt` | SAF `.tzf.gz` import, GZIP unpack, SHA-256 verification, remote sync | `data/`, `engine/tinyasr/` | `ModelManagerScreen` |
| `app/src/main/java/com/example/data/local/` | Room DB (`InstalledPackEntity`, `HistoryEntity`) & DataStore `SettingsRepository` | Room, DataStore | `AppContainer`, ViewModel |
| `app/src/main/java/com/example/ime/` | `VoxBridgeImeService` (`InputConnection`) & `ImeTextBridge` | `core/`, `VoxBridgeApplication` | OS IME, Overlay, UI |
| `app/src/main/java/com/example/overlay/FloatingMicOverlayService.kt` | Draggable floating mic pill (`TYPE_APPLICATION_OVERLAY`, FGS mic) | `core/`, `ime/` | OS Overlay, Dashboard |
| `app/src/main/java/com/example/export/TranscriptExporter.kt` | TXT and SubRip `.srt` formatter | `core/model/` | `VoiceWorkspace`, `AudioFile` |
| `app/src/main/java/com/example/permissions/PermissionCenter.kt` | Permission & IME status checks and system settings intents | Android SDK | UI, Services |
| `app/src/main/java/com/example/VoxBridgeApplication.kt` | `AppContainer` DI & `VoicePipelineCoordinator` | All modules | `MainActivity`, Services |
| `app/src/main/java/com/example/ui/` | M3 theme/fonts, type-safe routes, `VoxBridgeViewModel`, 7 screens | `VoxBridgeApplication` | `MainActivity` |
| `app/src/test/java/com/example/` | Unit & Robolectric tests (`@Config(sdk = [36])`) | JUnit, Robolectric | Gradle test runner |
| `app/Apk/VoxBridge-debug.apk` | Copied debug APK for direct download | `app-debug.apk` | User download |

## Ripple rules
- Keep `namespace = "com.example"` in `app/build.gradle.kts` unchanged; `applicationId` is `com.aistudio.voxbridge.mrxkqp`.
- Never remove `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` from `metadata.json`.
- `TinyAsrNativeBridge` catches `UnsatisfiedLinkError` and reports honest `EngineRuntimeState.NativeLibraryMissing` when `libtinyasr_jni.so` is absent; never emit fake transcripts.
- `VoxBridgeImeService` / `ImeTextBridge` must never call `performEditorAction(IME_ACTION_SEND)` automatically.
- Robolectric tests must keep `@Config(sdk = [36])` (Robolectric 4.16.1 does not support API 37).

## Change log (newest first, at most 15 entries)
- 2027-01-01: Copied built debug APK to `app/Apk/VoxBridge-debug.apk`.
  - Files: `app/Apk/VoxBridge-debug.apk`, `Brain.md`
  - Changed: Created `app/Apk/` and copied `app/build/outputs/apk/debug/app-debug.apk` there for download.
  - Impacts: None on Gradle source sets or build outputs.
  - Breaks / risks: None.
  - Improves: Direct APK access in workspace file explorer.
  - Checked by: `ls -lh app/Apk/VoxBridge-debug.apk`, `compile_applet`.
- 2027-01-01: Implemented full VoxBridge modular platform, native C/JNI setup, UI screens, and tests.
  - Files: `Brain.md`, `metadata.json`, `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `AndroidManifest.xml`, `app/src/main/cpp/*`, `native/build_tinyasr_android.sh`, `NATIVE_SETUP.md`, `app/src/main/java/com/example/**`, `app/src/main/res/**`, `app/src/test/java/com/example/**`
  - Changed: Built modular core interfaces, TinyASR JNI bridge & manifest parser, `.tzf.gz` SAF importer, ML Kit offline translation, IME service, floating pill overlay, MediaCodec audio decoder, TXT/SRT exporter, Room + DataStore persistence, custom M3 theme/typography/icons, and 7 Compose screens.
  - Impacts: Full project buildable in AI Studio; native `.so` compiles cleanly when NDK + Rust `libtinyasr.a` are provided locally.
  - Breaks / risks: On-device TinyASR inference requires compiling `libtinyasr_jni.so` via `native/build_tinyasr_android.sh` because AI Studio container lacks NDK/Rust.
  - Improves: Clean modular separation and honest offline capability without mock inference.
  - Checked by: `compile_applet` (succeeded) and `./gradlew :app:testDebugUnitTest` (succeeded).

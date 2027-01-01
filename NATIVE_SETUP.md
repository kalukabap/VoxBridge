# VoxBridge Native TinyASR Setup (ARM64 / Snapdragon 8s Gen 3)

The AI Studio cloud build container includes the Android SDK only (no Android NDK, CMake, or Rust `cargo` toolchain). `app/build.gradle.kts` enables CMake/NDK compilation automatically whenever `app/src/main/jniLibs/arm64-v8a/libtinyasr.a` exists or `-PenableNativeTinyAsr=true` is passed.

## Option A: Zero-PC / Zero-Terminal GitHub Actions Build
VoxBridge includes a ready-to-run workflow at `.github/workflows/build-tinyasr-apk.yml`:
1. Push or export this project to GitHub.
2. Open the **Actions** tab → **Build TinyASR ARM64 APK** → **Run workflow**.
3. The workflow compiles `dkaraush/tinyasr` (`aarch64-linux-android`, `--features c-api`), builds `libtinyasr_jni.so`, runs `:app:testDebugUnitTest`, and uploads `VoxBridge-TinyASR-ARM64-debug.apk` as a downloadable artifact.

## Option B: Local Workstation Build
### 1. Prerequisites
- Android NDK r26+ and CMake 3.22.1 (via Android Studio SDK Manager)
- Rust toolchain (`rustup`) and `cargo-ndk` (`cargo install cargo-ndk`)

### 2. Build Official TinyASR Static Library (`arm64-v8a`)
Run from the project root:
```bash
chmod +x native/build_tinyasr_android.sh
./native/build_tinyasr_android.sh
```
This clones `https://github.com/dkaraush/tinyasr`, compiles `libtinyasr.a` with `--features c-api` for `aarch64-linux-android` (ARM NEON INT4 SIMD), and copies `libtinyasr.a` + `tinyasr.h` / `tinylid.h` into `app/src/main/jniLibs/arm64-v8a/` and `app/src/main/cpp/include/`.

### 3. Build APK with Native JNI Bridge (`libtinyasr_jni.so`)
```bash
./gradlew :app:assembleDebug -PenableNativeTinyAsr=true
```

## Model Packs (Offline Runtime)
- Download or import `.tzf.gz` packs from `TelegramMessenger/TinyASR` (`en`, `hi-mr-ur`, `bn`, `ja`, `zh`, or any compatible pack listed in `models.json`).
- Helper models (`silero_vad.onnx`, `tinylid.bin`, `tinypar.tpar`) can be auto-setup or imported in **Model Manager**.
- VoxBridge gunzips `.tzf.gz` -> `.tzf` in app-private storage, enforces `entry.version <= tinyasr_version()`, and runs 16 kHz mono float PCM inference on background threads.

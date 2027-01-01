# VoxBridge Native TinyASR Setup (ARM64 / Snapdragon 8s Gen 3)

The AI Studio cloud build container includes the Android SDK only (no Android NDK, CMake, or Rust `cargo` toolchain). Therefore, `app/build.gradle.kts` enables CMake/NDK compilation automatically whenever `app/src/main/jniLibs/arm64-v8a/libtinyasr.a` exists or `-PenableNativeTinyAsr=true` is passed.

## 1. Prerequisites
- Android NDK r26+ and CMake 3.22.1 (via Android Studio SDK Manager)
- Rust toolchain (`rustup`) and `cargo-ndk` (`cargo install cargo-ndk`)

## 2. Build Official TinyASR Static Library (`arm64-v8a`)
Run from the project root:
```bash
chmod +x native/build_tinyasr_android.sh
./native/build_tinyasr_android.sh
```
This clones `https://github.com/dkaraush/tinyasr`, compiles `libtinyasr.a` with `--features c-api` for `aarch64-linux-android` (ARM NEON INT4 SIMD), and copies `libtinyasr.a` + `tinyasr.h` / `tinylid.h` into `app/src/main/jniLibs/arm64-v8a/` and `app/src/main/cpp/include/`.

## 3. Build APK with Native JNI Bridge (`libtinyasr_jni.so`)
```bash
./gradlew :app:assembleDebug -PenableNativeTinyAsr=true
```

## 4. Model Packs (Offline Runtime)
- Download or import `.tzf.gz` packs from `TelegramMessenger/TinyASR` (`en`, `hi-mr-ur`, `bn`, `ja`, `zh`, or any compatible pack listed in `models.json`).
- Helper models (`silero_vad.onnx`, `tinylid.bin`, `tinypar.tpar`) can also be imported or fetched in **Model Manager**.
- VoxBridge gunzips `.tzf.gz` -> `.tzf` in app-private storage, enforces `entry.version <= tinyasr_version()`, and runs 16 kHz mono float PCM inference on background threads.

#!/usr/bin/env bash
set -euo pipefail

# Builds Telegram/dkaraush TinyASR C API static library for Android ARM64 (Snapdragon 8s Gen 3 / aarch64-linux-android)
# Prerequisites:
#   - Rust toolchain + rustup target add aarch64-linux-android
#   - cargo-ndk (`cargo install cargo-ndk`) OR Android NDK r26+ toolchain on PATH
#   - git

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
WORK_DIR="${WORK_DIR:-$ROOT_DIR/.native-build/tinyasr}"
MIN_SDK="${MIN_SDK:-24}"

if [ -z "${ANDROID_NDK_HOME:-}" ] && [ -n "${ANDROID_SDK_ROOT:-}" ] && [ -d "$ANDROID_SDK_ROOT/ndk" ]; then
  ANDROID_NDK_HOME="$(find "$ANDROID_SDK_ROOT/ndk" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -n 1 || true)"
  export ANDROID_NDK_HOME
fi

mkdir -p "$(dirname "$WORK_DIR")"
if [ ! -d "$WORK_DIR/.git" ]; then
  git clone --depth 1 https://github.com/dkaraush/tinyasr.git "$WORK_DIR"
else
  git -C "$WORK_DIR" pull --ff-only
fi

rustup target add aarch64-linux-android

pushd "$WORK_DIR" >/dev/null
if command -v cargo-ndk >/dev/null 2>&1; then
  cargo ndk -t arm64-v8a -p "$MIN_SDK" build --release --features c-api
else
  if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    echo "ERROR: Install cargo-ndk or set ANDROID_NDK_HOME to compile aarch64-linux-android." >&2
    exit 1
  fi
  HOST_TAG="linux-x86_64"
  [ "$(uname -s)" = "Darwin" ] && HOST_TAG="darwin-x86_64"
  TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG/bin"
  export CC_aarch64_linux_android="$TOOLCHAIN/aarch64-linux-android${MIN_SDK}-clang"
  export AR_aarch64_linux_android="$TOOLCHAIN/llvm-ar"
  export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"
  cargo build --release --features c-api --target aarch64-linux-android
fi
popd >/dev/null

DEST_LIB_DIR="$ROOT_DIR/app/src/main/jniLibs/arm64-v8a"
DEST_INC_DIR="$ROOT_DIR/app/src/main/cpp/include"
mkdir -p "$DEST_LIB_DIR" "$DEST_INC_DIR"

LIB_SRC="$WORK_DIR/target/aarch64-linux-android/release/libtinyasr.a"
[ -f "$LIB_SRC" ] || { echo "ERROR: Missing $LIB_SRC" >&2; exit 1; }
cp "$LIB_SRC" "$DEST_LIB_DIR/libtinyasr.a"
cp "$WORK_DIR/include/tinyasr.h" "$DEST_INC_DIR/tinyasr.h"
[ -f "$WORK_DIR/include/tinylid.h" ] && cp "$WORK_DIR/include/tinylid.h" "$DEST_INC_DIR/tinylid.h"

echo "Done! Built ARM64 libtinyasr.a ($(du -h "$DEST_LIB_DIR/libtinyasr.a" | cut -f1)) into $DEST_LIB_DIR."
echo "Now run: ./gradlew :app:assembleDebug -PenableNativeTinyAsr=true"

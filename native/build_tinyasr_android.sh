#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_DIR="${WORK_DIR:-/tmp/tinyasr}"
NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-/opt/android/sdk/ndk/27.2.12479018}}"
OUT_LIB_DIR="${OUT_LIB_DIR:-$ROOT_DIR/app/src/main/cpp/libs/arm64-v8a}"

if [ ! -d "$NDK_HOME" ]; then
  echo "ERROR: Android NDK not found at $NDK_HOME" >&2
  exit 1
fi

TOOLCHAIN="$NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_AR="$TOOLCHAIN/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLCHAIN/aarch64-linux-android24-clang"

if [ ! -d "$WORK_DIR/.git" ]; then
  git clone --depth 1 https://github.com/dkaraush/tinyasr.git "$WORK_DIR"
fi

cargo build --manifest-path "$WORK_DIR/Cargo.toml" --release --features c-api --target aarch64-linux-android

mkdir -p "$OUT_LIB_DIR" "$ROOT_DIR/app/src/main/cpp/include"
cp "$WORK_DIR/target/aarch64-linux-android/release/libtinyasr.a" "$OUT_LIB_DIR/libtinyasr.a"
cp "$WORK_DIR/include/tinyasr.h" "$WORK_DIR/include/tinylid.h" "$ROOT_DIR/app/src/main/cpp/include/"

echo "Built and copied libtinyasr.a into $OUT_LIB_DIR and headers into app/src/main/cpp/include/"

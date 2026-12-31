#!/usr/bin/env bash
# Builds the speech engines (engine/) for Android into app/src/main/jniLibs.
#
# Needs Rust, CMake, Ninja and the Android NDK (ANDROID_NDK_HOME, or the newest one in $ANDROID_HOME/ndk).
#   scripts/build-native.sh            every library
#   scripts/build-native.sh i8mm       only the named ones (base, dotprod, i8mm, x86_64)
#
# Phones differ in which matrix instructions their CPU has, and the difference is several times in speed. So arm64
# gets three builds of the same library, and the app loads the best one the phone supports (engine/Native.kt).
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
  ANDROID_NDK_HOME="$(ls -d "$sdk"/ndk/* 2>/dev/null | sort -V | tail -1)"
fi
[[ -d "$ANDROID_NDK_HOME" ]] || { echo "Android NDK not found: set ANDROID_NDK_HOME" >&2; exit 1; }
export ANDROID_NDK_HOME ANDROID_NDK="$ANDROID_NDK_HOME" ANDROID_NDK_ROOT="$ANDROID_NDK_HOME"

MIN_SDK=28
host="$(ls "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt" | head -1)"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$host/bin"

# transcribe.cpp asks for desktop library names. On Android, pthread is part of libc, and the C++ runtime is linked in
# statically so that the app ships a single file.
shims="$PWD/engine/target/android-shims"
mkdir -p "$shims"
echo 'INPUT(-lc)' >"$shims/libpthread.a"
echo 'INPUT(-l:libc++_static.a -l:libc++abi.a)' >"$shims/libstdc++.a"

build() { # name, rust target, ABI, extra CMake arguments
  local name="$1" target="$2" abi="$3" args="$4"
  local out="app/src/main/jniLibs/$abi" env_target="${2//-/_}"
  local upper; upper="$(tr a-z A-Z <<<"$env_target")"
  rustup target add "$target" >/dev/null 2>&1 || true
  echo "== $name ($abi)"
  env "CC_$env_target=$bin/$target$MIN_SDK-clang" "CXX_$env_target=$bin/$target$MIN_SDK-clang++" "AR_$env_target=$bin/llvm-ar" \
    "CARGO_TARGET_${upper}_LINKER=$bin/$target$MIN_SDK-clang++" \
    "CARGO_TARGET_${upper}_RUSTFLAGS=-Lnative=$shims -Clink-arg=-Wl,-z,max-page-size=16384 -Clink-arg=-Wl,--exclude-libs,ALL" \
    CMAKE_GENERATOR=Ninja \
    "CMAKE_TOOLCHAIN_FILE_$env_target=$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
    TRANSCRIBE_CMAKE_ARGS="-DANDROID_ABI=$abi -DANDROID_PLATFORM=android-$MIN_SDK -DANDROID_STL=c++_static -DGGML_NATIVE=OFF -DGGML_LLAMAFILE=ON $args" \
    cargo build --manifest-path engine/Cargo.toml --release --lib --target "$target" --target-dir "engine/target/android-$name"
  mkdir -p "$out"
  local lib="liblocalboli_$name.so"
  [[ "$name" == x86_64 || "$name" == base ]] && lib="liblocalboli.so"
  cp "engine/target/android-$name/$target/release/liblocalboli.so" "$out/$lib"
  "$bin/llvm-strip" "$out/$lib"
  ls -la "$out/$lib"
}

[[ $# -gt 0 ]] || set -- base dotprod i8mm x86_64
for n in "$@"; do
    case "$n" in
      base) build base aarch64-linux-android arm64-v8a "-DGGML_CPU_ARM_ARCH=armv8-a" ;;
      dotprod) build dotprod aarch64-linux-android arm64-v8a "-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16" ;;
      i8mm) build i8mm aarch64-linux-android arm64-v8a "-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16+i8mm" ;;
      x86_64) build x86_64 x86_64-linux-android x86_64 "-DGGML_SSE42=ON -DGGML_AVX=OFF -DGGML_AVX2=OFF -DGGML_BMI2=OFF -DGGML_FMA=OFF -DGGML_F16C=OFF" ;;
      *) echo "unknown library: $n" >&2; exit 1 ;;
    esac
done

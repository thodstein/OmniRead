#!/usr/bin/env bash
# Deterministic native build entrypoint for OmniRead (CMake+Ninja via Android NDK, cargo-ndk for Rust).
# Engines are materialised on demand from pinned upstream sources into third_party/ (see donors.json);
# a single shared libonnxruntime.so is placed in app/src/main/jniLibs/<abi>/ and reused by
# Sherpa-ONNX and embedders. Full build: --flavor full --abi arm64-v8a; lite: --flavor einkLite --abi arm64-v8a,armeabi-v7a.
#   usage: tools/build-native-libs.sh --flavor full|einkLite --abi arm64-v8a[,armeabi-v7a] [--engine name]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
FLAVOR="full"; ABIS="arm64-v8a"; ONLY=""
while [ $# -gt 0 ]; do case "$1" in --flavor) FLAVOR="$2"; shift 2;; --abi) ABIS="$2"; shift 2;; --engine) ONLY="$2"; shift 2;; *) echo "unknown arg $1"; exit 2;; esac; done

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$LOCALAPPDATA/Android/Sdk}}"
NDK_DIR="$(ls -d "$SDK"/ndk/* 2>/dev/null | sort -V | tail -n1 || true)"
[ -n "$NDK_DIR" ] || { echo "Android NDK not found under $SDK/ndk"; exit 1; }
CMAKE="$SDK/cmake/3.22.1/bin/cmake"; [ -x "$CMAKE" ] || CMAKE="$(command -v cmake || true)"
NINJA="$SDK/cmake/3.22.1/bin/ninja.exe"; [ -x "$NINJA" ] || NINJA="$(command -v ninja || true)"
echo "NDK: $NDK_DIR"; echo "CMake: ${CMAKE:-MISSING}"; echo "Ninja: ${NINJA:-MISSING}"

# Engines compiled for the FULL flavor only (lite stays light: RHVoice + Bergamot only).
FULL_ENGINES="sherpa-onnx whisper.cpp llama.cpp slimt sqlite-vec rhvoice"
LITE_ENGINES="rhvoice slimt"
ENGINES="$FULL_ENGINES"; [ "$FLAVOR" = "einkLite" ] && ENGINES="$LITE_ENGINES"
[ -n "$ONLY" ] && ENGINES="$ONLY"

IFS=',' read -r -a ABI_ARR <<< "$ABIS"
BUILT=0
for eng in $ENGINES; do
  src="third_party/$eng"
  if [ ! -d "$src" ]; then echo "SKIP $eng: third_party/$eng not vendored yet (run tools/sync-donors.sh)"; continue; fi
  for abi in "${ABI_ARR[@]}"; do
    out="build/native/$FLAVOR/$eng/$abi"; mkdir -p "$out"
    echo "== $eng ($FLAVOR/$abi) =="
    if [ -f "$src/CMakeLists.txt" ]; then
      [ -n "$CMAKE" ] && [ -n "$NINJA" ] || { echo "cmake/ninja missing"; exit 1; }
      "$CMAKE" -S "$src" -B "$out" -G Ninja -DCMAKE_MAKE_PROGRAM="$NINJA" -DCMAKE_TOOLCHAIN_FILE="$NDK_DIR/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26 -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS_RELEASE='-O2 -DNDEBUG' -DCMAKE_CXX_FLAGS_RELEASE='-O2 -DNDEBUG -fvisibility=hidden' -DBUILD_SHARED_LIBS=ON
      "$CMAKE" --build "$out" --parallel
    elif [ -f "$src/Cargo.toml" ]; then
      command -v cargo-ndk >/dev/null || { echo "cargo-ndk missing"; exit 1; }
      (cd "$src" && cargo ndk -t "$abi" -p 26 -o "$ROOT/$out" build --release)
    else
      echo "SKIP $eng: no CMakeLists.txt/Cargo.toml in vendored subset"; continue
    fi
    BUILT=$((BUILT+1))
  done
done
echo "Native build finished: $BUILT engine/ABI pair(s) processed for flavor $FLAVOR"
echo "Note: do not place a second libonnxruntime.so — policy-guard rejects duplicates."

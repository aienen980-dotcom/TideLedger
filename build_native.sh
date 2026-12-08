#!/bin/bash
# Cross-compiles libtidecore.so for both Android ABIs using the NDK target sysroot
# with the host Ubuntu clang (the NDK's own host binaries are x86_64 and cannot run here).
set -euo pipefail
SOURCE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
ROOT=${TIDELEDGER_ROOT:-/root/workspace}
WORK=${TIDELEDGER_WORK:-$SOURCE}
PROJ=${TIDELEDGER_PROJ:-$WORK/TideLedgerAndroid}
OUT=${1:-$WORK/build}
NDK=${NDK_ROOT:-${TIDELEDGER_TOOLS:-$ROOT/tools}/android-ndk-r27c}
TOOL=$NDK/toolchains/llvm/prebuilt/linux-x86_64
SYSROOT=$TOOL/sysroot
RESDIR=$TOOL/lib/clang/18
RULES=$WORK/TideLedger/Source/TideLedger/Public
CXX=${TIDELEDGER_ANDROID_CXX:-clang++}
ANDROID_LINKER=$(command -v "${TIDELEDGER_ANDROID_LD:-ld.lld}")

if [ ! -d "$SYSROOT" ]; then echo "NDK sysroot not found: $SYSROOT" >&2; exit 2; fi
if [ ! -d "$RESDIR" ]; then RESDIR=$(ls -d "$TOOL"/lib/clang/* | head -1); fi

for pair in 'arm64-v8a:aarch64' 'x86_64:x86_64'; do
    abi="${pair%%:*}"
    arch="${pair##*:}"
    mkdir -p "$OUT/lib/$abi"
    echo "== $abi =="
    "$CXX" --target="$arch-linux-android26" --sysroot="$SYSROOT" -resource-dir="$RESDIR" \
        -rtlib=compiler-rt -unwindlib=libunwind -std=c++20 -O2 -Wall -Wextra -Werror -fPIC -shared -static-libstdc++ \
        -Wl,-z,max-page-size=16384 -Wl,--gc-sections --ld-path="$ANDROID_LINKER" \
        -I "$RULES" -ffile-prefix-map="$WORK"=. \
        "$PROJ/native/raid.cpp" "$PROJ/native/terrain.cpp" "$PROJ/native/district.cpp" "$PROJ/native/rail_street.cpp" "$PROJ/native/northwood.cpp" "$PROJ/native/jni.cpp" \
        -o "$OUT/lib/$abi/libtidecore.so"
    file "$OUT/lib/$abi/libtidecore.so" 2>/dev/null || true
done
echo 'native libs built:'
ls -la "$OUT"/lib/*/libtidecore.so

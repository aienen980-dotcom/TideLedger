#!/usr/bin/env bash
# Ubuntu/proot and Linux entry point. Android resource binaries are part of the source ZIP.
set -euo pipefail

SOURCE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
ROOT=${TIDELEDGER_ROOT:-/root/workspace}
WORK=${TIDELEDGER_WORK:-$SOURCE}
PROJ=${TIDELEDGER_PROJ:-$WORK/TideLedgerAndroid}
OUT=${TIDELEDGER_OUT:-$WORK/build}
TOOLS=${TIDELEDGER_TOOLS:-$ROOT/tools}
AJ=${TIDELEDGER_ANDROID_JAR:-$TOOLS/sdk/platform/android.jar}
D8=${TIDE_D8_JAR:-$TOOLS/sdk/bt/r8-8.3.37.jar}
APKSIGNER=${TIDELEDGER_APKSIGNER:-$TOOLS/sdk/bt/apksigner.jar}
KEY=${TIDELEDGER_KEYS:-$WORK/keys}/tideledger-dev.p12
NDK=${NDK_ROOT:-$TOOLS/android-ndk-r27c}
CARRIER=${TIDELEDGER_ANDROID_RESOURCES:-$WORK/android-resources}
NDK_HOST=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
VERSION=0.42.0-dev.6
CODE=74
CERT_SHA256=4d60428d9bcba32d92e6ff7c135cb98b69d800b8344c74bc3ce8f43863e307b1
HOST_ONLY=false
VERIFY=false
for option in "$@"; do
    case "$option" in
        --host-tests) HOST_ONLY=true ;;
        --verify-rebuild) VERIFY=true ;;
        *) echo "Unknown build option $option" >&2; exit 2 ;;
    esac
done

JAVA=java
if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]]; then JAVA=$JAVA_HOME/bin/java; fi
JAVAC=("$JAVA" --module jdk.compiler/com.sun.tools.javac.Main)
JAR=("$JAVA" --module jdk.jartool/sun.tools.jar.Main)
RULES=$WORK/TideLedger/Source/TideLedger/Public
native_sources=("$PROJ/native/raid.cpp" "$PROJ/native/terrain.cpp" "$PROJ/native/district.cpp" "$PROJ/native/rail_street.cpp" "$PROJ/native/northwood.cpp")
java_dir=$PROJ/app/java/com/tideledger/mobile
mkdir -p "$OUT"
build_stage=$(mktemp -d "$OUT/.tideledger-build.XXXXXX")
trap 'rm -rf -- "$build_stage"' EXIT

check_layout() {
    python3 "$PROJ/tools/check_contract.py" "$WORK" "$VERSION" "$CODE"
    echo '== runtime assets =='
    python3 "$PROJ/tools/validate_assets.py"
}

check_shaders() {
    echo '== GLES shader compile and link =='
    if command -v glslangValidator >/dev/null; then
        local pairs=("world world" "sky sky" "shadow shadow" "rain rain"
                     "post bright" "post blur" "post composite" "post final")
        for pair in "${pairs[@]}"; do
            set -- $pair
            glslangValidator -l "$PROJ/assets/shaders/$1.vert" "$PROJ/assets/shaders/$2.frag"
        done
        return
    fi
    local status=0
    python3 "$PROJ/tools/validate_shaders.py" "$PROJ/assets/shaders" || status=$?
    if [[ $status == 2 ]] && $HOST_ONLY; then
        echo 'SKIP shader checks: host has neither glslangValidator nor headless EGL'
    else
        return "$status"
    fi
}

host_tests() {
    local host_cxx=${TIDELEDGER_HOST_CXX:-c++}
    if [[ -z "${TIDELEDGER_HOST_CXX:-}" ]] && ! command -v "$host_cxx" >/dev/null; then
        host_cxx=${ANDROID_CXX:-clang++}
    fi
    local tests_dir=$build_stage/tests
    mkdir -p "$tests_dir/java"
    echo '== Java unit tests (assertions enabled) =='
    "${JAVAC[@]}" -source 11 -target 11 -Xlint:-options -encoding UTF-8 -d "$tests_dir/java" \
        "$PROJ/tests/MobileInputTest.java" "$java_dir/Snapshot.java" "$java_dir/ControlLayout.java" \
        "$java_dir/InventoryPlacement.java" "$java_dir/RenderOptions.java"
    "$JAVA" -ea -cp "$tests_dir/java" com.tideledger.mobile.MobileInputTest
    echo '== C++ host regression =='
    local objects=()
    for source in "${native_sources[@]}"; do
        local object=$tests_dir/${source##*/}.o
        "$host_cxx" -std=c++20 -O2 -Wall -Wextra -Werror -I "$RULES" -c "$source" -o "$object"
        objects+=("$object")
    done
    for test in raid-options raid-extras raid-regress; do
        echo "-- $test --"
        "$host_cxx" -std=c++20 -O2 -Wall -Wextra -Werror -I "$RULES" -I "$PROJ/native" \
            "$PROJ/tests/$test.cpp" "${objects[@]}" -o "$tests_dir/$test"
        (cd "$tests_dir" && TIDELEDGER_TEST_SEED=${TIDELEDGER_TEST_SEED:-20261205} "./$test")
    done
}

android_inputs() {
    local missing=0
    for input in "$AJ" "$D8" "$APKSIGNER" "$KEY" "$CARRIER/AndroidManifest.xml" "$CARRIER/resources.arsc"; do
        if [[ ! -r "$input" ]]; then echo "Missing Android build input $input" >&2; missing=1; fi
    done
    if [[ ! -d "$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot" ]]; then
        echo "Missing NDK r27c sysroot under $NDK" >&2
        missing=1
    fi
    ANDROID_CXX=${TIDELEDGER_ANDROID_CXX:-clang++}
    ANDROID_LD=${TIDELEDGER_ANDROID_LD:-ld.lld}
    if [[ $(uname -m) == x86_64 && -x "$NDK_HOST/clang++" && -x "$NDK_HOST/ld.lld" ]]; then
        ANDROID_CXX=${TIDELEDGER_ANDROID_CXX:-$NDK_HOST/clang++}
        ANDROID_LD=${TIDELEDGER_ANDROID_LD:-$NDK_HOST/ld.lld}
    fi
    for command in "$ANDROID_CXX" "$ANDROID_LD"; do
        if ! command -v "$command" >/dev/null; then echo "Missing build tool $command" >&2; missing=1; fi
    done
    if ((missing)); then
        echo 'Android build stopped before compilation. See BUILD.md for the toolchain layout.' >&2
        exit 2
    fi
}

build_android() {
    local run=$1
    local apk=$run/TideLedger-$VERSION-Android.apk
    mkdir -p "$run/classes" "$run/dex"
    echo '== fresh Android native libraries =='
    TIDELEDGER_WORK="$WORK" TIDELEDGER_PROJ="$PROJ" NDK_ROOT="$NDK" \
        TIDELEDGER_ANDROID_CXX="$ANDROID_CXX" TIDELEDGER_ANDROID_LD="$ANDROID_LD" \
        bash "$WORK/build_native.sh" "$run"
    echo '== Android Java and dex =='
    mapfile -t sources < <(find "$PROJ/app/java" -name '*.java' -type f | LC_ALL=C sort)
    "${JAVAC[@]}" -source 11 -target 11 -Xlint:-options -encoding UTF-8 -classpath "$AJ" -d "$run/classes" "${sources[@]}"
    "${JAR[@]}" --create --date=2020-01-01T00:00:00Z --file "$run/classes.jar" -C "$run/classes" .
    "$JAVA" -cp "$D8" com.android.tools.r8.D8 --release --lib "$AJ" --min-api 26 --output "$run/dex" "$run/classes.jar"
    echo '== package and sign =='
    python3 "$WORK/pack_apk.py" "$CARRIER" "$run/unsigned.apk" --dex "$run/dex" --lib "$run/lib" \
        --assets "$PROJ/assets" --version "$VERSION" --version-code "$CODE"
    "$JAVA" -jar "$APKSIGNER" sign --min-sdk-version 26 --v4-signing-enabled false \
        --ks "$KEY" --ks-pass pass:android --ks-key-alias tideledger --key-pass pass:android \
        --out "$apk" "$run/unsigned.apk"
    local result
    result=$("$JAVA" -jar "$APKSIGNER" verify --verbose --print-certs "$apk")
    printf '%s\n' "$result"
    if [[ $(awk '/Signer #1 certificate SHA-256 digest:/{print $NF}' <<<"$result") != "$CERT_SHA256" ]]; then
        echo 'The signing certificate differs from V25' >&2
        exit 1
    fi
    sha256sum "$apk"
}

printf 'TideLedger %s (V%s)\n' "$VERSION" "$CODE"
if ! $HOST_ONLY; then android_inputs; fi
check_layout
check_shaders
host_tests
if $HOST_ONLY; then exit 0; fi

apk_name=TideLedger-$VERSION-Android.apk
build_android "$build_stage/first"
if $VERIFY; then
    build_android "$build_stage/second"
    cmp "$build_stage/first/$apk_name" "$build_stage/second/$apk_name"
    echo 'PASS two independent signed APK builds match byte-for-byte'
fi
mv -- "$build_stage/first/$apk_name" "$OUT/$apk_name"
sha256sum "$OUT/$apk_name"

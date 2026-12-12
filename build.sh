#!/usr/bin/env bash
# Matedoku manual Android build: aapt2 + javac + d8 + zipalign + apksigner.
# No Gradle, no AndroidX, no dependencies.
#
# Usage:
#   ./build.sh [debug|release]     (default: debug)
#
# Requirements (see README.md):
#   JDK 21 (JAVA_HOME, or java/javac/keytool on PATH)
#   Android SDK with platform android-34 and build-tools 35.0.1,
#   located via ANDROID_HOME or ANDROID_SDK_ROOT.
#   Override versions with ANDROID_PLATFORM / ANDROID_BUILD_TOOLS_VERSION.
#
# Debug signing: uses $MATEDOKU_DEBUG_KEYSTORE, else the pinned workspace
# keystore ../matedoku-signing/debug.keystore (stable across VM replacement,
# so in-place updates keep progress), else ~/.android/debug.keystore
# (generated on first use, standard "android" passwords). Never committed.
#
# Release signing: all four must be set, nothing is read from the repo:
#   RELEASE_KEYSTORE_PATH, RELEASE_KEYSTORE_PASSWORD,
#   RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD
# See docs/RELEASING.md.
set -euo pipefail
cd "$(dirname "$0")"

MODE="${1:-debug}"
case "$MODE" in
    debug|release) ;;
    *) echo "error: usage: ./build.sh [debug|release]" >&2; exit 2 ;;
esac

fail() { echo "error: $*" >&2; exit 1; }

# --- JDK ---
if [ -n "${JAVA_HOME:-}" ]; then
    [ -x "$JAVA_HOME/bin/javac" ] || fail "JAVA_HOME=$JAVA_HOME has no bin/javac. Point JAVA_HOME at a JDK 21 install."
    export PATH="$JAVA_HOME/bin:$PATH"
fi
for tool in java javac keytool jar; do
    command -v "$tool" >/dev/null 2>&1 || fail "$tool not found. Install JDK 21 and set JAVA_HOME or put it on PATH."
done

# --- Android SDK ---
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[ -n "$SDK_ROOT" ] || fail "ANDROID_HOME / ANDROID_SDK_ROOT not set. Install the Android SDK (platform android-34, build-tools 35.0.1) and export ANDROID_HOME=/path/to/sdk"
[ -d "$SDK_ROOT" ] || fail "Android SDK directory does not exist: $SDK_ROOT"

PLATFORM="${ANDROID_PLATFORM:-android-34}"
BUILD_TOOLS_VERSION="${ANDROID_BUILD_TOOLS_VERSION:-35.0.1}"
ANDROID_JAR="$SDK_ROOT/platforms/$PLATFORM/android.jar"
BT="$SDK_ROOT/build-tools/$BUILD_TOOLS_VERSION"
[ -f "$ANDROID_JAR" ] || fail "missing $ANDROID_JAR — install it with: sdkmanager \"platforms;$PLATFORM\""
for tool in aapt2 d8 zipalign apksigner; do
    [ -x "$BT/$tool" ] || fail "missing $BT/$tool — install it with: sdkmanager \"build-tools;$BUILD_TOOLS_VERSION\""
done

# Fail fast on missing release signing material, before building anything.
if [ "$MODE" = release ]; then
    for var in RELEASE_KEYSTORE_PATH RELEASE_KEYSTORE_PASSWORD RELEASE_KEY_ALIAS RELEASE_KEY_PASSWORD; do
        [ -n "${!var:-}" ] || fail "$var is not set. Release signing needs RELEASE_KEYSTORE_PATH, RELEASE_KEYSTORE_PASSWORD, RELEASE_KEY_ALIAS and RELEASE_KEY_PASSWORD (see docs/RELEASING.md). Refusing to fall back to debug signing."
    done
    [ -f "$RELEASE_KEYSTORE_PATH" ] || fail "RELEASE_KEYSTORE_PATH does not exist: $RELEASE_KEYSTORE_PATH"
fi

OUT_APK="build/matedoku-$MODE.apk"

rm -rf build/apk && mkdir -p build/apk/classes build/apk/dex

echo "== resources =="
"$BT/aapt2" compile --dir res -o build/apk/res.zip
"$BT/aapt2" link -o build/apk/unsigned.apk \
    -I "$ANDROID_JAR" \
    --manifest AndroidManifest.xml \
    build/apk/res.zip

echo "== javac =="
# Every .java under src/ ships; no hand-maintained file list to drift.
# shellcheck disable=SC2046
javac -source 8 -target 8 -cp "$ANDROID_JAR" \
    -d build/apk/classes \
    $(find src -name '*.java' | sort)

echo "== d8 =="
# shellcheck disable=SC2046
"$BT/d8" --min-api 24 --lib "$ANDROID_JAR" \
    --output build/apk/dex \
    $(find build/apk/classes -name '*.class' | sort)

echo "== package =="
cp build/apk/unsigned.apk build/apk/with-dex.apk
jar uf build/apk/with-dex.apk -C build/apk/dex classes.dex
"$BT/zipalign" -f 4 build/apk/with-dex.apk build/apk/aligned.apk

echo "== sign ($MODE) =="
if [ "$MODE" = debug ]; then
    DEBUG_KS="${MATEDOKU_DEBUG_KEYSTORE:-}"
    if [ -z "$DEBUG_KS" ] && [ -f ../matedoku-signing/debug.keystore ]; then
        DEBUG_KS=../matedoku-signing/debug.keystore
    fi
    DEBUG_KS="${DEBUG_KS:-$HOME/.android/debug.keystore}"
    if [ ! -f "$DEBUG_KS" ]; then
        mkdir -p "$(dirname "$DEBUG_KS")"
        echo "generating debug keystore at $DEBUG_KS"
        keytool -genkeypair -keystore "$DEBUG_KS" -storepass android -keypass android \
            -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
            -dname "CN=Android Debug,O=Android,C=US" >/dev/null
    fi
    "$BT/apksigner" sign --ks "$DEBUG_KS" --ks-pass pass:android \
        --key-pass pass:android --out "$OUT_APK" build/apk/aligned.apk
else
    "$BT/apksigner" sign --ks "$RELEASE_KEYSTORE_PATH" \
        --ks-pass "pass:$RELEASE_KEYSTORE_PASSWORD" \
        --ks-key-alias "$RELEASE_KEY_ALIAS" \
        --key-pass "pass:$RELEASE_KEY_PASSWORD" \
        --out "$OUT_APK" build/apk/aligned.apk
fi

echo "== verify =="
"$BT/apksigner" verify --verbose "$OUT_APK"
"$BT/aapt2" dump badging "$OUT_APK" | sed -n '1,8p'
echo "-- permissions (expect none) --"
"$BT/aapt2" dump permissions "$OUT_APK" || true
ls -lh "$OUT_APK"
echo "built: $OUT_APK"

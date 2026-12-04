#!/usr/bin/env bash
# FlymeForAll — Build all open-source components from source (macOS / Linux)
# Builds:
#   1. compat_module  -> dist/FlymeLinkCompat.apk  (LSPosed signature & device-spoof module)
#   2. keeper_app     -> dist/FlymeLinkKeeper.apk  (Car Control Hub + 5 Co Pad AppWidgets)
#   3. copad_deck     -> dist/copad_deck_classes.dex (CoPadDeckActivity + DeckBridge dex)
#   4. flyme_shim     -> dist/flyme_shim.dex       (Flyme framework compatibility stubs)
#
# Environment overrides:
#   ANDROID_SDK_ROOT   Path to Android SDK (auto-detected on macOS/Linux)
#   BUILD_TOOLS_VER    Android build-tools version (default: latest >= 34.0.0)
#   SIGN_KEY / SIGN_CERT  Paths to PKCS8 .pk8 key & X.509 .pem cert (auto-generated if absent)
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIST_DIR="$ROOT_DIR/dist"
mkdir -p "$DIST_DIR"

# Auto-detect Android SDK
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
[[ -d "$SDK" ]] || SDK="$HOME/Android/Sdk"
[[ -d "$SDK" ]] || { echo "Error: Set ANDROID_SDK_ROOT to your Android SDK directory."; exit 1; }

BT_VER="${BUILD_TOOLS_VER:-$(ls -1 "$SDK/build-tools" | sort -V | tail -n 1)}"
BT="$SDK/build-tools/$BT_VER"
ANDROID_JAR="$SDK/platforms/android-33/android.jar"
[[ -f "$ANDROID_JAR" ]] || ANDROID_JAR="$(find "$SDK/platforms" -name android.jar | sort -V | tail -n 1)"
[[ -f "$ANDROID_JAR" ]] || { echo "Error: No android.jar found in $SDK/platforms"; exit 1; }

echo "[INFO] SDK=$SDK | build-tools=$BT_VER | platform=$ANDROID_JAR"

# Signing key (auto-generate local keypair under keys/ if not provided)
SIGN_KEY="${SIGN_KEY:-$ROOT_DIR/keys/flymelink.pk8}"
SIGN_CERT="${SIGN_CERT:-$ROOT_DIR/keys/flymelink.pem}"
if [[ ! -f "$SIGN_KEY" || ! -f "$SIGN_CERT" ]]; then
  echo "[INFO] Generating fresh local signing keypair under keys/..."
  mkdir -p "$ROOT_DIR/keys"
  openssl genrsa -out "$ROOT_DIR/keys/flymelink.rsa.pem" 2048 >/dev/null 2>&1
  openssl pkcs8 -topk8 -inform PEM -outform DER -in "$ROOT_DIR/keys/flymelink.rsa.pem" -out "$SIGN_KEY" -nocrypt
  openssl req -new -x509 -key "$ROOT_DIR/keys/flymelink.rsa.pem" -out "$SIGN_CERT" -days 10000 \
    -subj "/CN=FlymeForAll/OU=Local/O=FlymeForAll/C=CN" >/dev/null 2>&1
  rm -f "$ROOT_DIR/keys/flymelink.rsa.pem"
fi

CERT_SHA256=$(openssl x509 -in "$SIGN_CERT" -outform DER | shasum -a 256 | awk '{print $1}')
echo "[INFO] Signing certificate SHA-256: $CERT_SHA256"

# 1. Build FlymeLinkKeeper
echo "[1/3] Building FlymeLinkKeeper..."
BASE="$ROOT_DIR/keeper_app"
BUILD="$BASE/build"
rm -rf "$BUILD/res.zip" "$BUILD/gen" "$BASE/cls" "$BUILD/dex" "$BUILD/unsigned.apk" "$BUILD/aligned.apk"
mkdir -p "$BUILD/gen" "$BASE/cls" "$BUILD/dex"
"$BT/aapt2" compile --dir "$BASE/res" -o "$BUILD/res.zip"
"$BT/aapt2" link -o "$BUILD/unsigned.apk" -I "$ANDROID_JAR" --manifest "$BASE/AndroidManifest.xml" --java "$BUILD/gen" "$BUILD/res.zip"
find "$BASE/src" "$BUILD/gen" -name "*.java" > "$BUILD/sources.txt"
javac --release 8 -cp "$ANDROID_JAR" -d "$BASE/cls" @"$BUILD/sources.txt"
find "$BASE/cls" -name "*.class" > "$BUILD/classes.txt"
"$BT/d8" --min-api 29 --lib "$ANDROID_JAR" --output "$BUILD/dex" @"$BUILD/classes.txt"
cp "$BUILD/dex/classes.dex" "$BUILD/classes.dex"
(cd "$BUILD" && zip -q -j "$BUILD/unsigned.apk" "$BUILD/classes.dex")
"$BT/zipalign" -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"
"$BT/apksigner" sign --key "$SIGN_KEY" --cert "$SIGN_CERT" --out "$DIST_DIR/FlymeLinkKeeper.apk" "$BUILD/aligned.apk"
rm -f "$BUILD/unsigned.apk" "$BUILD/aligned.apk" "$BUILD/sources.txt" "$BUILD/classes.txt"
echo "  -> $DIST_DIR/FlymeLinkKeeper.apk"

# 2. Build flyme_shim
echo "[2/3] Building flyme_shim..."
SHIM="$ROOT_DIR/flyme_shim"
rm -rf "$SHIM/classes" "$SHIM/out"
mkdir -p "$SHIM/classes" "$SHIM/out"
find "$SHIM/src" -name "*.java" > "$SHIM/out/sources.txt"
javac --release 8 -cp "$ANDROID_JAR" -d "$SHIM/classes" @"$SHIM/out/sources.txt"
find "$SHIM/classes" -name "*.class" > "$SHIM/out/classes.txt"
"$BT/d8" --min-api 29 --lib "$ANDROID_JAR" --output "$SHIM/out" @"$SHIM/out/classes.txt"
cp "$SHIM/out/classes.dex" "$DIST_DIR/flyme_shim.dex"
echo "  -> $DIST_DIR/flyme_shim.dex"

# 3. Build FlymeLinkCompat (requires Xposed API jar if rebuilding from source)
XPOSED_JAR="${XPOSED_API_JAR:-$(find "$ROOT_DIR" -name "api-82*.jar" -o -name "xposed*.jar" 2>/dev/null | head -n 1 || true)}"
if [[ -n "$XPOSED_JAR" && -f "$XPOSED_JAR" ]]; then
  echo "[3/3] Building FlymeLinkCompat (using $XPOSED_JAR)..."
  CBASE="$ROOT_DIR/compat_module"
  CBUILD="$CBASE/build"
  rm -rf "$CBUILD/res.zip" "$CBUILD/gen" "$CBASE/cls" "$CBUILD/dex" "$CBUILD/unsigned.apk" "$CBUILD/aligned.apk"
  mkdir -p "$CBUILD/gen" "$CBASE/cls" "$CBUILD/dex"
  "$BT/aapt2" compile --dir "$CBASE/res" -o "$CBUILD/res.zip"
  "$BT/aapt2" link -o "$CBUILD/unsigned.apk" -I "$ANDROID_JAR" --manifest "$CBASE/AndroidManifest.xml" -A "$CBASE/assets" --java "$CBUILD/gen" "$CBUILD/res.zip"
  find "$CBASE/src" "$CBUILD/gen" -name "*.java" > "$CBUILD/sources.txt"
  javac --release 8 -cp "$ANDROID_JAR:$XPOSED_JAR" -d "$CBASE/cls" @"$CBUILD/sources.txt"
  find "$CBASE/cls" -name "*.class" > "$CBUILD/classes.txt"
  "$BT/d8" --min-api 29 --lib "$ANDROID_JAR" --output "$CBUILD/dex" @"$CBUILD/classes.txt"
  cp "$CBUILD/dex/classes.dex" "$CBUILD/classes.dex"
  (cd "$CBUILD" && zip -q -j "$CBUILD/unsigned.apk" "$CBUILD/classes.dex")
  "$BT/zipalign" -f 4 "$CBUILD/unsigned.apk" "$CBUILD/aligned.apk"
  "$BT/apksigner" sign --key "$SIGN_KEY" --cert "$SIGN_CERT" --out "$DIST_DIR/FlymeLinkCompat.apk" "$CBUILD/aligned.apk"
  rm -f "$CBUILD/unsigned.apk" "$CBUILD/aligned.apk" "$CBUILD/sources.txt" "$CBUILD/classes.txt"
  echo "  -> $DIST_DIR/FlymeLinkCompat.apk"
  echo "  NOTE: If you generated a new signing key, ensure PermHook.COMPAT_CERT_SHA256 matches: $CERT_SHA256"
else
  echo "[3/3] Skipping FlymeLinkCompat (set XPOSED_API_JAR=/path/to/api-82.jar to rebuild from source)."
fi

echo "[DONE] Build outputs are in $DIST_DIR"

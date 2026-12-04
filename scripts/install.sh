#!/usr/bin/env bash
# FlymeForAll — One-Click ADB Installer for Rooted Android Tablets (macOS / Linux)
# Supports Magisk, KernelSU, and APatch + Zygisk + LSPosed.
#
# Usage:
#   ./scripts/install.sh                          # Auto-detect single ADB device & install
#   ./scripts/install.sh -s <serial>              # Target specific ADB serial
#   ./scripts/install.sh --local ./dist           # Use local release zip/apk directory
#   ./scripts/install.sh --refresh-widgets        # Refresh MIUI/HyperOS widget size cache only
set -euo pipefail

REPO="Elliotwu-7/FlymeForAll"
VERSION="v1.0.0"
ZIP_NAME="FlymeForAll-Magisk-${VERSION}.zip"
COMPAT_APK_NAME="FlymeLinkCompat-v7.apk"
SERIAL=""
LOCAL_DIR=""
REFRESH_ONLY=0
SKIP_REBOOT=0

RED='\033[0;31m'; GREEN='\033[0;32m'; YELLOW='\033[1;33m'; CYAN='\033[0;36m'; NC='\033[0m'
info() { printf "${CYAN}[INFO]${NC} %s\n" "$*"; }
ok()   { printf "${GREEN}[ OK ]${NC} %s\n" "$*"; }
warn() { printf "${YELLOW}[WARN]${NC} %s\n" "$*"; }
err()  { printf "${RED}[ERR ]${NC} %s\n" "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    -s|--serial) SERIAL="$2"; shift 2 ;;
    --local) LOCAL_DIR="$2"; shift 2 ;;
    --version) VERSION="$2"; ZIP_NAME="FlymeForAll-Magisk-${VERSION}.zip"; shift 2 ;;
    --refresh-widgets) REFRESH_ONLY=1; shift ;;
    --no-reboot) SKIP_REBOOT=1; shift ;;
    -h|--help)
      sed -n '2,10p' "$0"
      exit 0 ;;
    *) err "Unknown option: $1" ;;
  esac
done

command -v adb >/dev/null 2>&1 || err "adb not found. Please install Android Platform Tools first."

if [[ -z "$SERIAL" ]]; then
  DEVICES=$(adb devices | awk 'NR>1 && $2=="device" {print $1}')
  COUNT=$(printf "%s\n" "$DEVICES" | sed '/^$/d' | wc -l | tr -d ' ')
  [[ "$COUNT" -eq 0 ]] && err "No ADB devices detected. Enable USB/Wireless debugging and connect your tablet."
  [[ "$COUNT" -gt 1 ]] && err "Multiple ADB devices detected. Re-run with: $0 -s <serial>\n$DEVICES"
  SERIAL="$DEVICES"
fi

ADB=(adb -s "$SERIAL")
info "Target device: $SERIAL"

MODEL=$("${ADB[@]}" shell getprop ro.product.model | tr -d '\r')
API=$("${ADB[@]}" shell getprop ro.build.version.sdk | tr -d '\r')
ABI=$("${ADB[@]}" shell getprop ro.product.cpu.abi | tr -d '\r')
info "Device info: $MODEL | Android API $API | ABI $ABI"
[[ "$API" -lt 30 ]] && err "Android 11 (API 30)+ is required (found API $API)."
[[ "$ABI" != arm64* ]] && warn "Non-arm64 ABI detected ($ABI); native FlymeLink libraries require arm64-v8a."

# Check root availability
"${ADB[@]}" shell "su -c 'id'" 2>/dev/null | grep -q "uid=0" || err "Root (su) access denied. Grant Shell root in Magisk / KernelSU / APatch first."
ok "Root access verified."

refresh_widgets() {
  info "Refreshing Co Pad AppWidget metadata cache on $SERIAL..."
  "${ADB[@]}" shell "su -c 'for p in CoPadDeckBarWidgetProvider CoPadNaviWidgetProvider CoPadMusicWidgetProvider CoPadHvacWidgetProvider CoPadSeatWidgetProvider; do pm disable com.flyme.linkcompat.keeper/.\$p >/dev/null 2>&1; pm enable com.flyme.linkcompat.keeper/.\$p >/dev/null 2>&1; done'"
  ok "Widget metadata refreshed! You can now pin 2x2 standalone cards or the 4x2 quad-card widget."
}

if [[ "$REFRESH_ONLY" -eq 1 ]]; then
  refresh_widgets
  exit 0
fi

# Locate or download release assets
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
STAGE_DIR="${LOCAL_DIR:-$ROOT_DIR/dist}"
mkdir -p "$STAGE_DIR"

ZIP_PATH="$STAGE_DIR/$ZIP_NAME"
COMPAT_PATH="$STAGE_DIR/$COMPAT_APK_NAME"

if [[ ! -f "$ZIP_PATH" || ! -f "$COMPAT_PATH" ]]; then
  info "Release binaries not found locally in $STAGE_DIR; downloading $VERSION from GitHub ($REPO)..."
  if command -v gh >/dev/null 2>&1 && gh auth status >/dev/null 2>&1; then
    gh release download "$VERSION" -R "$REPO" -D "$STAGE_DIR" -p "$ZIP_NAME" -p "$COMPAT_APK_NAME" --clobber
  elif command -v curl >/dev/null 2>&1; then
    curl -fL "https://github.com/${REPO}/releases/download/${VERSION}/${ZIP_NAME}" -o "$ZIP_PATH" \
      || err "Download failed. If the repo is private, login with 'gh auth login' or pass --local <dir>."
    curl -fL "https://github.com/${REPO}/releases/download/${VERSION}/${COMPAT_APK_NAME}" -o "$COMPAT_PATH" \
      || err "Failed to download $COMPAT_APK_NAME."
  else
    err "Neither 'gh' nor 'curl' is installed. Download $ZIP_NAME and $COMPAT_APK_NAME manually and pass --local <dir>."
  fi
fi

[[ -f "$ZIP_PATH" ]] || err "Missing module ZIP: $ZIP_PATH"
[[ -f "$COMPAT_PATH" ]] || err "Missing LSPosed APK: $COMPAT_PATH"
ok "Using module ZIP: $ZIP_PATH"
ok "Using LSPosed APK: $COMPAT_PATH"

# 1. Push & install Magisk / KernelSU / APatch module
info "Pushing Magisk module ZIP to tablet..."
"${ADB[@]}" push "$ZIP_PATH" /data/local/tmp/flymeforall_module.zip

ROOT_MGR=$("${ADB[@]}" shell "su -c '
if command -v magisk >/dev/null 2>&1; then echo magisk
elif command -v ksud >/dev/null 2>&1; then echo ksu
elif command -v apd >/dev/null 2>&1; then echo apatch
else echo unknown; fi'" | tr -d '\r')
info "Detected root manager: $ROOT_MGR"

case "$ROOT_MGR" in
  magisk)
    "${ADB[@]}" shell "su -c 'magisk --install-module /data/local/tmp/flymeforall_module.zip'"
    ;;
  ksu)
    "${ADB[@]}" shell "su -c 'ksud module install /data/local/tmp/flymeforall_module.zip'"
    ;;
  apatch)
    "${ADB[@]}" shell "su -c 'apd module install /data/local/tmp/flymeforall_module.zip'"
    ;;
  *)
    warn "Could not auto-detect CLI installer; left ZIP at /sdcard/Download/${ZIP_NAME}."
    "${ADB[@]}" shell "su -c 'cp /data/local/tmp/flymeforall_module.zip /sdcard/Download/${ZIP_NAME}'"
    warn "Please flash /sdcard/Download/${ZIP_NAME} manually inside your root manager."
    ;;
esac
"${ADB[@]}" shell "rm -f /data/local/tmp/flymeforall_module.zip"
ok "Systemless module installed."

# 2. Install FlymeLinkCompat LSPosed module NON-INCREMENTALLY (avoids IncFS early-boot ENOENT in system_server!)
info "Installing $COMPAT_APK_NAME (non-incremental so LSPosed loads cleanly into system_server at early boot)..."
"${ADB[@]}" push "$COMPAT_PATH" /data/local/tmp/FlymeLinkCompat.apk
"${ADB[@]}" shell "su -c 'pm install -r -g /data/local/tmp/FlymeLinkCompat.apk'"
"${ADB[@]}" shell "rm -f /data/local/tmp/FlymeLinkCompat.apk"
ok "FlymeLinkCompat installed cleanly."

# 3. Verify LSPosed installation & configure module path if already present
HAS_LSPD=$("${ADB[@]}" shell "su -c '[ -d /data/adb/lspd ] && echo yes || echo no'" | tr -d '\r')
if [[ "$HAS_LSPD" == "yes" ]]; then
  ok "LSPosed detected at /data/adb/lspd."
else
  warn "LSPosed (/data/adb/lspd) not detected! Make sure Zygisk + LSPosed (v1.9.2+ / JingMatrix v1.10+) is installed and enabled."
fi

cat << 'GUIDE'

======================================================================
  NEXT STEPS ON YOUR TABLET (Takes 20 seconds):
======================================================================
  1. Open LSPosed Manager -> Modules -> "FlymeLinkCompat"
  2. Toggle "Enable module" ON (all 13 recommended scopes auto-select,
     including System Framework / android + all FlymeLink apps)
  3. Reboot your tablet!
  4. After reboot:
     - Open "领克车控" (FlymeLinkKeeper) -> tap "FlymeLink 互联" to pair
       with your Lynk & Co / FlymeAuto head unit.
     - Tap "桌面小组件" inside "领克车控" to pin 2x2 Co Pad cards or
       the 4x2 quad-card widget onto your home screen!
     - On Xiaomi / MIUI / HyperOS Pad: if widgets ever show wrong size
       after an upgrade, run:  ./scripts/install.sh --refresh-widgets
======================================================================
GUIDE

if [[ "$SKIP_REBOOT" -eq 0 ]]; then
  read -r -p "Reboot tablet now? (Make sure you enabled FlymeLinkCompat in LSPosed first, or reboot twice) [y/N]: " ans
  if [[ "$ans" =~ ^[Yy]$ ]]; then
    info "Triggering clean reboot..."
    "${ADB[@]}" shell "su -c 'setprop sys.powerctl reboot'" || true
    ok "Reboot triggered."
  fi
fi

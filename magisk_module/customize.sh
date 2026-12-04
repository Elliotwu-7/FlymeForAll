#!/system/bin/sh
SKIPUNZIP=0

ui_print "=============================================="
ui_print "  FlymeForAll · Co Pad FlymeLink Full Port"
ui_print "  Systemless Magisk / KernelSU / APatch Module"
ui_print "=============================================="

if [ "$API" -lt 30 ]; then
  abort "! Android 11 (API 30) or newer is required (detected API $API)."
fi

ui_print "- Detected device: $(getprop ro.product.model) (API $API)"
ui_print "- Setting file permissions..."
set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755

ui_print "- Clearing stale package_cache & dalvik-cache for FlymeLink apps..."
for app in FlymeLinkKeeper FlymeLauncher OctoNanny IotStarryNet FlymeLinkUnion AutoCast AutoCoreLauncher VirtualDeviceControl AlphaMe DataService NetAdmin MzCloudService MzSyncService; do
  rm -rf /data/system/package_cache/*/"${app}"* 2>/dev/null
  rm -rf /data/dalvik-cache/arm64/*"${app}"* 2>/dev/null
done

ui_print ""
ui_print "✓ Module installed!"
ui_print "  Next steps:"
ui_print "  1. Install FlymeLinkCompat-v7.apk (via pm install --no-incremental or normal APK install)"
ui_print "  2. Enable FlymeLinkCompat in LSPosed Manager (all 13 recommended scopes auto-select)"
ui_print "  3. Reboot your tablet!"

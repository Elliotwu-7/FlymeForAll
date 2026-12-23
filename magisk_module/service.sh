#!/system/bin/sh
while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done
sleep 6

PKGS="com.upuphone.starrynet com.flyme.linkUnion com.flyme.auto.launcherflow com.flyme.auto.cast com.flyme.virtualdevice com.flyme.linkcompat.keeper com.meizu.alphame com.flyme.octonanny com.flyme.netadmin com.meizu.flyme.launcher"
pm disable com.meizu.mzsyncservice >/dev/null 2>&1
for p in $PKGS; do
  pm enable "$p" >/dev/null 2>&1
  dumpsys deviceidle whitelist +"$p" >/dev/null 2>&1
  appops set "$p" RUN_IN_BACKGROUND allow >/dev/null 2>&1
  appops set "$p" RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1
  appops set "$p" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1
  appops set "$p" WRITE_SETTINGS allow >/dev/null 2>&1
  appops set "$p" PROJECT_MEDIA allow >/dev/null 2>&1
  appops set "$p" POST_NOTIFICATION allow >/dev/null 2>&1
  # MIUI / HyperOS background start & lock-screen display appops (harmless no-op on AOSP)
  appops set "$p" 10008 allow >/dev/null 2>&1
  appops set "$p" 10021 allow >/dev/null 2>&1
done

# Explicit Doze / AppOps / Xiaomi Millet & PowerKeeper anti-freeze hardening for com.upuphone.starrynet
# Prevents HyperOS/MIUI screen-off freezer from killing StarryNet WS heartbeats (10-45s drops)
dumpsys deviceidle whitelist +com.upuphone.starrynet >/dev/null 2>&1 || true
cmd deviceidle whitelist +com.upuphone.starrynet >/dev/null 2>&1 || true
cmd appops set com.upuphone.starrynet RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true
cmd appops set com.upuphone.starrynet RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true
cmd appops set com.upuphone.starrynet WAKE_LOCK allow >/dev/null 2>&1 || true
cmd appops set com.upuphone.starrynet 10008 allow >/dev/null 2>&1 || true
cmd appops set com.upuphone.starrynet 10020 allow >/dev/null 2>&1 || true
cmd appops set com.upuphone.starrynet 10021 allow >/dev/null 2>&1 || true
am set-standby-bucket com.upuphone.starrynet active >/dev/null 2>&1 || true
am set-inactive com.upuphone.starrynet false >/dev/null 2>&1 || true
# MIUI / HyperOS PowerKeeper & Millet per-package "No restrictions" exemption (idempotent, fault-tolerant)
content update --uri content://com.miui.powerkeeper.configure/userTable \
  --bind bgControl:s:noRestrict \
  --where "pkgName='com.upuphone.starrynet'" >/dev/null 2>&1 || true
content call --uri content://com.miui.powerkeeper.configure \
  --method updateAppConfigure \
  --extra pkgName:s:com.upuphone.starrynet \
  --extra bgControl:s:noRestrict >/dev/null 2>&1 || true
cmd millet set_pkg_white com.upuphone.starrynet >/dev/null 2>&1 || true

# Ensure background/screen-off BLE scanning is never throttled by foreground-only location appops
for p in com.upuphone.starrynet com.flyme.linkUnion; do
  cmd appops set --uid "$p" COARSE_LOCATION allow >/dev/null 2>&1
  cmd appops set --uid "$p" FINE_LOCATION allow >/dev/null 2>&1
done

# Ask FlymeLinkKeeper (priv-app) to whitelist ACCESS_BACKGROUND_LOCATION before pm grant
am broadcast -n com.flyme.linkcompat.keeper/.DiagReceiver -a com.flyme.linkcompat.keeper.DIAG --es cmd whitelist_bg_loc >/dev/null 2>&1
sleep 2

CORE="com.upuphone.starrynet com.flyme.linkUnion com.flyme.auto.launcherflow com.flyme.auto.cast com.flyme.virtualdevice com.flyme.linkcompat.keeper com.flyme.octonanny com.meizu.flyme.launcher"
for p in $CORE; do
  for perm in \
    android.permission.BLUETOOTH_CONNECT \
    android.permission.BLUETOOTH_SCAN \
    android.permission.BLUETOOTH_ADVERTISE \
    android.permission.ACCESS_FINE_LOCATION \
    android.permission.ACCESS_COARSE_LOCATION \
    android.permission.ACCESS_BACKGROUND_LOCATION \
    android.permission.NEARBY_WIFI_DEVICES \
    android.permission.POST_NOTIFICATIONS \
    android.permission.READ_PHONE_STATE \
    android.permission.GET_ACCOUNTS \
    android.permission.CAMERA \
    android.permission.RECORD_AUDIO \
    android.permission.READ_EXTERNAL_STORAGE \
    android.permission.WRITE_EXTERNAL_STORAGE \
    android.permission.READ_MEDIA_IMAGES \
    android.permission.READ_MEDIA_AUDIO \
    android.permission.READ_MEDIA_VIDEO
  do
    pm grant "$p" "$perm" >/dev/null 2>&1
  done
  appops set "$p" MANAGE_EXTERNAL_STORAGE allow >/dev/null 2>&1
done

settings put global connectivity_privacy_policy 2 >/dev/null 2>&1
svc bluetooth enable >/dev/null 2>&1
sleep 4

# Safety nudge so FlymeLinkKeeper ensures all core services (including CoPadDeck) are bound
am broadcast -n com.flyme.linkcompat.keeper/.DiagReceiver -a com.flyme.linkcompat.keeper.DIAG --es cmd rebind >/dev/null 2>&1
am start-foreground-service -a com.flyme.octonanny.link.TransferService.ACTION_START -n com.flyme.octonanny/.link.TransferService >/dev/null 2>&1

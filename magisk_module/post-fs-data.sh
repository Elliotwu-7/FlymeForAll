#!/system/bin/sh
# Keep only Meizu/Flyme-exclusive props globally.
# Standard ro.product.* identity is spoofed per-app via FlymeLinkCompat (LSPosed)
# so stock camera / OEM HALs on non-Meizu tablets stay 100% unaffected.
for p in \
  "ro.build.flyme.version=10" \
  "ro.flyme.version.id=Flyme 10.0.0.3APad" \
  "ro.product.flyme.model=T0743" \
  "ro.meizu.product.model=T0743" \
  "ro.vendor.meizu.product.model=T0743"
do
  k=${p%%=*}
  v=${p#*=}
  resetprop -n "$k" "$v" 2>/dev/null || resetprop "$k" "$v" 2>/dev/null
done

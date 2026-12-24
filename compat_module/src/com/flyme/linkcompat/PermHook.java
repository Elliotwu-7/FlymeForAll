package com.flyme.linkcompat;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.Signature;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.net.MacAddress;
import android.net.wifi.WifiManager;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pGroup;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

public class PermHook implements IXposedHookLoadPackage {
    private static final String TAG = "FlymeLinkCompat";
    private static final String ALLOWED_CERT_SHA256 =
            "6894ca96f5a6c0e3cce5903cd409b6c4e2a5f0530e2a1104a8dee4b6cd1d529b";

    private static final Set<String> ALLOWED_PKGS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "com.upuphone.starrynet",
            "com.flyme.linkUnion",
            "com.flyme.auto.launcherflow",
            "com.flyme.auto.cast",
            "com.flyme.virtualdevice",
            "com.meizu.alphame",
            "com.flyme.octonanny",
            "com.flyme.systemuitools",
            "com.flyme.linkcompat.keeper",
            "com.meizu.dataservice",
            "com.meizu.mzsyncservice",
            "com.flyme.netadmin",
            "com.meizu.flyme.launcher"
    )));

    private static final Map<String, String> SPOOF_PROPS;
    static {
        Map<String, String> m = new HashMap<>();
        m.put("ro.product.brand", "meizu");
        m.put("ro.product.manufacturer", "meizu");
        m.put("ro.product.brand.sub", "meizu");
        m.put("ro.product.model", "Co Pad");
        m.put("ro.product.device", "LynkCoPad");
        m.put("ro.product.name", "LynkCo_Pad");
        m.put("ro.build.product", "LynkCo_Pad");
        m.put("ro.build.display.id", "Flyme 10.0.0.3APad");
        m.put("ro.product.flyme.model", "T0743");
        m.put("ro.meizu.product.model", "T0743");
        m.put("ro.vendor.meizu.product.model", "T0743");
        m.put("ro.build.flyme.version", "10");
        m.put("ro.flyme.version.id", "Flyme 10.0.0.3APad");
        m.put("ro.flyme.published", "true");
        m.put("persist.sys.meizu.region", "cn");
        SPOOF_PROPS = Collections.unmodifiableMap(m);
    }

    private static final Set<String> LOGGED_PKGS = ConcurrentHashMap.newKeySet();

    // OctoNanny Rear-Seat Care (padcare) real Touch Freeze & Brightness anti-storm state (per-process in com.flyme.octonanny)
    private static volatile boolean sTouchFrozen = false;
    private static View sFreezeOverlay = null;
    private static WindowManager sFreezeWm = null;
    private static final AtomicBoolean sOctoTestRxRegistered = new AtomicBoolean(false);
    private static volatile ClassLoader sOctoClassLoader = null;
    private static volatile int sLastAppliedBrightnessPct = -1;
    private static volatile long sLastAppliedBrightnessAtMs = 0L;
    private static volatile int sLastReportedBrightnessPct = -1;
    private static volatile long sLastReportedBrightnessAtMs = 0L;

    // StarryNet (IotStarryNet 2.7.60) P2P/WS stability guard state (per-process in com.upuphone.starrynet)
    private static final Object sStarryWifiLockGuard = new Object();
    private static WifiManager.WifiLock sStarryWifiLock = null;
    private static volatile long sP2pConnectingSinceMs = 0L;

    // Scoped system-app privilege elevation for pd.j.c() (only mb.f UIBC & gd.f AudioRecord)
    private static final ThreadLocal<Boolean> sAllowSysAppPrivilege = new ThreadLocal<>();
    private static final ThreadLocal<Object> sCurrentAudioSource = new ThreadLocal<>();

    // AutoCast TaskStackListener registration state (per-process in com.flyme.auto.cast)
    private static volatile boolean sCastTaskStackRegistered = false;

    private static boolean hasAllowedSignature(Signature[] sigs) {
        if (sigs == null || sigs.length == 0) return false;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Signature sig : sigs) {
                if (sig == null) continue;
                byte[] digest = md.digest(sig.toByteArray());
                StringBuilder sb = new StringBuilder(64);
                for (byte b : digest) {
                    sb.append(String.format("%02x", b & 0xff));
                }
                if (ALLOWED_CERT_SHA256.equals(sb.toString())) {
                    return true;
                }
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": digest err " + t);
        }
        return false;
    }

    private static boolean isAllowedPackage(Object androidPkg) {
        if (androidPkg == null) return false;
        try {
            String pkgName = (String) XposedHelpers.callMethod(androidPkg, "getPackageName");
            if (pkgName == null || !ALLOWED_PKGS.contains(pkgName)) return false;
            Object signingDetails = XposedHelpers.callMethod(androidPkg, "getSigningDetails");
            if (signingDetails == null) return false;
            Signature[] sigs = null;
            try {
                sigs = (Signature[]) XposedHelpers.callMethod(signingDetails, "getSignatures");
            } catch (Throwable ignored) {}
            if (sigs == null) {
                try {
                    sigs = (Signature[]) XposedHelpers.getObjectField(signingDetails, "signatures");
                } catch (Throwable ignored) {}
            }
            if (hasAllowedSignature(sigs)) {
                if (LOGGED_PKGS.add(pkgName)) {
                    Log.i(TAG, "Authorizing signature permissions for verified FlymeLink package: " + pkgName);
                    XposedBridge.log(TAG + ": authorized " + pkgName);
                }
                return true;
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": check err " + t);
        }
        return false;
    }

    private static void setBuildField(String name, String value) {
        try {
            Field f = Build.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(null, value);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": setBuildField " + name + " err " + t);
        }
    }

    private static void spoofCoPadIdentity(XC_LoadPackage.LoadPackageParam lpparam) {
        setBuildField("BRAND", "meizu");
        setBuildField("MANUFACTURER", "meizu");
        setBuildField("MODEL", "Co Pad");
        setBuildField("DEVICE", "LynkCoPad");
        setBuildField("PRODUCT", "LynkCo_Pad");
        setBuildField("DISPLAY", "Flyme 10.0.0.3APad");
        try {
            Class<?> sysProps = XposedHelpers.findClassIfExists("android.os.SystemProperties", lpparam.classLoader);
            if (sysProps != null) {
                XposedBridge.hookAllMethods(sysProps, "get", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args != null && param.args.length >= 1 && param.args[0] instanceof String) {
                            String val = SPOOF_PROPS.get((String) param.args[0]);
                            if (val != null) {
                                param.setResult(val);
                            }
                        }
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": spoof SystemProperties err " + t);
        }
        Log.i(TAG, "Spoofed Co Pad identity for " + lpparam.packageName);

        if ("com.flyme.octonanny".equals(lpparam.packageName)) {
            hookOctoNanny(lpparam);
        } else if ("com.upuphone.starrynet".equals(lpparam.packageName)) {
            hookStarryP2pStability(lpparam);
            hookStarryUibcAndAudio(lpparam);
            hookStarryTouchDiag(lpparam);
        } else if ("com.flyme.auto.cast".equals(lpparam.packageName)) {
            hookAutoCastPlatformUtils(lpparam);
        } else if ("com.flyme.auto.launcherflow".equals(lpparam.packageName)
                || "com.flyme.virtualdevice".equals(lpparam.packageName)) {
            hookWindowManagerExt(lpparam);
        } else if ("com.meizu.flyme.launcher".equals(lpparam.packageName)) {
            hookFlymeLauncherBaseLink(lpparam);
        }
    }

    // ==================== OctoNanny: Whitelist + Real PadCare (TouchFreeze & Brightness) ====================

    private static void hookOctoNanny(final XC_LoadPackage.LoadPackageParam lpparam) {
        sOctoClassLoader = lpparam.classLoader;

        // 1. Whitelist com.flyme.linkcompat.keeper in OctoNanny NannyService
        try {
            Class<?> hCls = XposedHelpers.findClassIfExists("com.flyme.octonanny.service.h", lpparam.classLoader);
            if (hCls != null) {
                Field f = hCls.getDeclaredField("a");
                f.setAccessible(true);
                Object set = f.get(null);
                if (set instanceof Set) {
                    ((Set<String>) set).add("com.flyme.linkcompat.keeper");
                    Log.i(TAG, "Whitelisted com.flyme.linkcompat.keeper in OctoNanny NannyService");
                }
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": octonanny whitelist err " + t);
        }

        // 2. Fix Rear-Seat Care Brightness (Y1.c.E write + Y1.c.m readback) — standard 0..100% <-> 0.0..1.0 / 0..255 scale
        try {
            Class<?> y1c = XposedHelpers.findClassIfExists("Y1.c", lpparam.classLoader);
            if (y1c != null) {
                XposedHelpers.findAndHookMethod(y1c, "E",
                        DisplayManager.class, int.class, Context.class,
                        new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                try {
                                    DisplayManager dm = (DisplayManager) param.args[0];
                                    int pct = (Integer) param.args[1];
                                    Context ctx = (Context) param.args[2];
                                    if (ctx == null) return;
                                    applyStandardBrightness(dm, pct, ctx);
                                    param.setResult(null);
                                } catch (Throwable t) {
                                    Log.e(TAG, "OctoPadCare brightness hook err", t);
                                }
                            }
                        });
                XposedHelpers.findAndHookMethod(y1c, "m", Context.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Context ctx = (Context) param.args[0];
                            if (ctx == null) return;
                            param.setResult(getStandardBrightnessPct(ctx));
                        } catch (Throwable t) {
                            Log.w(TAG, "OctoPadCare brightness readback err", t);
                        }
                    }
                });
                Log.i(TAG, "OctoPadCare: hooked Y1.c.E & Y1.c.m for real 0-100% brightness control");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": octonanny brightness hook err " + t);
        }

        // 3. Implement real Rear-Seat Care Touch Freeze (child lock) on L0.b & L0.a
        try {
            Class<?> l0a = XposedHelpers.findClassIfExists("L0.a", lpparam.classLoader);
            if (l0a != null) {
                XposedBridge.hookAllConstructors(l0a, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (param.args != null && param.args.length > 0 && param.args[0] instanceof Context) {
                                ensureOctoTestReceiver(((Context) param.args[0]).getApplicationContext());
                            }
                        } catch (Throwable ignored) {}
                    }
                });

                // Intercept outbound JSON to report accurate padScreenFreeze ("1"/"0"), padBrightness (0-100%), and padSound (0-100%)
                XposedHelpers.findAndHookMethod(l0a, "e", String.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            String json = (String) param.args[0];
                            if (json != null && (json.contains("padScreenFreeze")
                                    || json.contains("padBrightness")
                                    || json.contains("padSound"))) {
                                Context ctx = null;
                                try {
                                    Object eCtx = XposedHelpers.getObjectField(param.thisObject, "e");
                                    if (eCtx instanceof Context) ctx = (Context) eCtx;
                                } catch (Throwable ignored) {}
                                JSONObject root = new JSONObject(json);
                                JSONArray events = root.optJSONArray("events");
                                if (events != null) {
                                    boolean modified = false;
                                    int reportedBrightnessPct = -1;
                                    boolean onlyBrightnessEvent = (events.length() == 1);
                                    for (int i = 0; i < events.length(); i++) {
                                        JSONObject ev = events.optJSONObject(i);
                                        if (ev == null) continue;
                                        String name = ev.optString("name");
                                        if ("padScreenFreeze".equals(name)) {
                                            ev.put("value", sTouchFrozen ? "1" : "0");
                                            modified = true;
                                            onlyBrightnessEvent = false;
                                        } else if ("padBrightness".equals(name) && ctx != null) {
                                            reportedBrightnessPct = getStandardBrightnessPct(ctx);
                                            ev.put("value", String.valueOf(reportedBrightnessPct));
                                            modified = true;
                                        } else if ("padSound".equals(name) && ctx != null) {
                                            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                                            if (am != null) {
                                                int maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                                                if (maxVol > 0) {
                                                    int curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                                                    int soundPct = Math.max(0, Math.min(100, Math.round(curVol * 100.0f / maxVol)));
                                                    ev.put("value", String.valueOf(soundPct));
                                                    modified = true;
                                                }
                                            }
                                            onlyBrightnessEvent = false;
                                        } else {
                                            onlyBrightnessEvent = false;
                                        }
                                    }
                                    if (reportedBrightnessPct >= 0) {
                                        long now = SystemClock.uptimeMillis();
                                        if (onlyBrightnessEvent
                                                && reportedBrightnessPct == sLastReportedBrightnessPct
                                                && (now - sLastReportedBrightnessAtMs) < 500L) {
                                            param.setResult(null);
                                            return;
                                        }
                                        sLastReportedBrightnessPct = reportedBrightnessPct;
                                        sLastReportedBrightnessAtMs = now;
                                    }
                                    if (modified) {
                                        String out = root.toString();
                                        param.args[0] = out;
                                        Log.i(TAG, "OctoPadCare: outbound patched=" + out);
                                    }
                                }
                            }
                        } catch (Throwable t) {
                            Log.w(TAG, "OctoPadCare: patch outbound JSON err", t);
                        }
                    }
                });
            }

            Class<?> l0b = XposedHelpers.findClassIfExists("L0.b", lpparam.classLoader);
            if (l0b != null) {
                // Intercept inbound padcare commands for padScreenFreeze
                XposedBridge.hookAllMethods(l0b, "a", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            if (param.args == null || param.args.length < 1 || param.args[0] == null) return;
                            Object pdu = param.args[0];
                            Boolean hasData = (Boolean) XposedHelpers.callMethod(pdu, "hasData");
                            if (hasData == null || !hasData) return;
                            Object any = XposedHelpers.callMethod(pdu, "getData");
                            Class<?> anyUtils = XposedHelpers.findClassIfExists("com.flyme.link.protocol.AnyUtils", lpparam.classLoader);
                            if (anyUtils == null) return;
                            Object proto = XposedHelpers.callStaticMethod(anyUtils, "unpack", any);
                            if (proto == null) return;
                            Object bean = XposedHelpers.getObjectField(proto, "padCardBean");
                            if (bean == null) return;
                            byte[] valueBytes = (byte[]) XposedHelpers.getObjectField(bean, "value");
                            if (valueBytes == null) return;
                            String raw = new String(valueBytes, "UTF-8");
                            if (!raw.contains("padScreenFreeze")) return;

                            Object transferSvc = XposedHelpers.getObjectField(param.thisObject, "a");
                            Context ctx = (transferSvc instanceof Context) ? ((Context) transferSvc).getApplicationContext() : null;
                            if (ctx == null) return;

                            JSONObject obj = new JSONObject(raw);
                            JSONArray events = obj.optJSONArray("events");
                            if (events != null) {
                                for (int i = 0; i < events.length(); i++) {
                                    JSONObject ev = events.optJSONObject(i);
                                    if (ev != null && "padScreenFreeze".equals(ev.optString("name"))) {
                                        boolean freeze = "1".equals(ev.optString("value"));
                                        Log.i(TAG, "OctoPadCare: inbound padScreenFreeze -> " + freeze);
                                        applyTouchFreeze(ctx, freeze, false);
                                    }
                                }
                            }
                        } catch (Throwable t) {
                            Log.w(TAG, "OctoPadCare: inbound padScreenFreeze err", t);
                        }
                    }
                });

                // Auto-unlock on car disconnect
                XposedHelpers.findAndHookMethod(l0b, "onStateChanged", boolean.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            boolean connected = (Boolean) param.args[0];
                            if (!connected && sTouchFrozen) {
                                Object transferSvc = XposedHelpers.getObjectField(param.thisObject, "a");
                                Context ctx = (transferSvc instanceof Context) ? ((Context) transferSvc).getApplicationContext() : null;
                                Log.i(TAG, "OctoPadCare: car disconnected, releasing touch freeze");
                                applyTouchFreeze(ctx, false, false);
                            }
                        } catch (Throwable t) {
                            Log.w(TAG, "OctoPadCare: onStateChanged unlock err", t);
                        }
                    }
                });
                Log.i(TAG, "OctoPadCare: hooked L0.b & L0.a for real touch freeze (child lock)");
            }

            // Also ensure receiver registered when TransferService starts
            Class<?> tsCls = XposedHelpers.findClassIfExists("com.flyme.octonanny.link.TransferService", lpparam.classLoader);
            if (tsCls != null) {
                XposedHelpers.findAndHookMethod(tsCls, "onCreate", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (param.thisObject instanceof Context) {
                                ensureOctoTestReceiver(((Context) param.thisObject).getApplicationContext());
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": octonanny touchFreeze hook err " + t);
        }
    }

    private static int getStandardBrightnessPct(Context ctx) {
        try {
            DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
            if (dm != null) {
                Method getBr = DisplayManager.class.getMethod("getBrightness", int.class);
                Object val = getBr.invoke(dm, 0);
                if (val instanceof Float) {
                    float f = (Float) val;
                    if (!Float.isNaN(f) && f >= 0.0f && f <= 1.0f) {
                        return Math.max(0, Math.min(100, Math.round(f * 100.0f)));
                    }
                }
            }
        } catch (Throwable ignored) {}
        try {
            int br = Settings.System.getInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
            return Math.max(0, Math.min(100, Math.round(br * 100.0f / 255.0f)));
        } catch (Throwable ignored) {}
        return 50;
    }

    private static void applyStandardBrightness(DisplayManager dm, int pctRaw, Context ctx) {
        int pct = Math.max(0, Math.min(100, pctRaw));
        long now = SystemClock.uptimeMillis();
        int curPct = getStandardBrightnessPct(ctx);
        if (pct == curPct
                || (pct == sLastAppliedBrightnessPct && (now - sLastAppliedBrightnessAtMs) < 300L)) {
            return;
        }
        sLastAppliedBrightnessPct = pct;
        sLastAppliedBrightnessAtMs = now;
        // Android 13 BrightnessSynchronizer maps Settings.System.SCREEN_BRIGHTNESS on 0..255 <-> 0.0..1.0
        int brInt = (pct <= 0) ? 1 : Math.max(1, Math.min(255, Math.round(pct * 255.0f / 100.0f)));
        float brFloat = Math.max(0.006f, Math.min(1.0f, (float) pct / 100.0f));

        try {
            ContentResolver cr = ctx.getContentResolver();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        } catch (Throwable t) {
            Log.w(TAG, "OctoPadCare: set manual brightness mode err", t);
        }

        boolean dmSetOk = false;
        if (dm != null) {
            int displayId = 0;
            try {
                Object d = XposedHelpers.callMethod(ctx, "getDisplayId");
                if (d instanceof Integer) displayId = (Integer) d;
            } catch (Throwable ignored) {}
            try {
                Method setBr = DisplayManager.class.getMethod("setBrightness", int.class, float.class);
                setBr.invoke(dm, displayId, brFloat);
                dmSetOk = true;
            } catch (Throwable t) {
                try {
                    Method setTmp = DisplayManager.class.getMethod("setTemporaryBrightness", int.class, float.class);
                    setTmp.invoke(dm, displayId, brFloat);
                } catch (Throwable ignored) {}
            }
        }
        if (!dmSetOk) {
            try {
                Settings.System.putInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, brInt);
            } catch (Throwable t) {
                Log.w(TAG, "OctoPadCare: write screen_brightness err", t);
            }
        }
        Log.i(TAG, "OctoPadCare: applyStandardBrightness pct=" + pct + " -> float=" + brFloat + " (int255=" + brInt + ", dmSetOk=" + dmSetOk + ")");
    }

    private static void applyTouchFreeze(final Context ctx, final boolean freeze, final boolean notifyCar) {
        sTouchFrozen = freeze;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (freeze) {
                        if (ctx == null) return;
                        if (sFreezeOverlay != null) {
                            Log.i(TAG, "OctoPadCare: touch freeze overlay already active");
                            return;
                        }
                        WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
                        if (wm == null) return;
                        sFreezeWm = wm;
                        sFreezeOverlay = buildFreezeOverlayView(ctx);

                        int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                                | WindowManager.LayoutParams.FLAG_FULLSCREEN;
                        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                                WindowManager.LayoutParams.MATCH_PARENT,
                                WindowManager.LayoutParams.MATCH_PARENT,
                                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                                flags,
                                PixelFormat.TRANSLUCENT);
                        lp.gravity = Gravity.TOP | Gravity.START;
                        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                        lp.setTitle("OctoPadCareTouchFreeze");

                        wm.addView(sFreezeOverlay, lp);
                        Log.i(TAG, "OctoPadCare: touch freeze overlay SHOWN");
                    } else {
                        if (sFreezeOverlay != null && sFreezeWm != null) {
                            try {
                                sFreezeWm.removeViewImmediate(sFreezeOverlay);
                            } catch (Throwable t) {
                                try { sFreezeWm.removeView(sFreezeOverlay); } catch (Throwable ignored) {}
                            }
                            sFreezeOverlay = null;
                            Log.i(TAG, "OctoPadCare: touch freeze overlay REMOVED");
                        }
                        if (notifyCar && ctx != null && sOctoClassLoader != null) {
                            try {
                                Class<?> l0a = XposedHelpers.findClassIfExists("L0.a", sOctoClassLoader);
                                if (l0a != null) {
                                    Object inst = XposedHelpers.callStaticMethod(l0a, "a", ctx);
                                    if (inst != null) {
                                        XposedHelpers.callMethod(inst, "b", "padScreenFreeze");
                                    }
                                }
                            } catch (Throwable ignored) {}
                        }
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "OctoPadCare: applyTouchFreeze(" + freeze + ") err", t);
                    if (freeze) {
                        sTouchFrozen = false;
                        sFreezeOverlay = null;
                    }
                }
            }
        });
    }

    private static View buildFreezeOverlayView(final Context ctx) {
        final float density = ctx.getResources().getDisplayMetrics().density;
        final int dp16 = Math.round(16 * density);
        final int dp24 = Math.round(24 * density);
        final int dp48 = Math.round(48 * density);

        FrameLayout root = new FrameLayout(ctx) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                // Consume BACK so kids cannot dismiss the lock overlay accidentally
                if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        root.setBackgroundColor(0x4D060A14);
        root.setClickable(true);
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        root.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return true; // swallow all touches across entire screen
            }
        });

        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER_HORIZONTAL);
        pill.setPadding(dp24, dp16, dp24, dp16);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE0111827);
        bg.setCornerRadius(24 * density);
        bg.setStroke(Math.max(1, Math.round(1.5f * density)), 0x9938BDF8);
        pill.setBackground(bg);

        TextView title = new TextView(ctx);
        title.setText("后排关怀 · 屏幕触控已锁定");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setGravity(Gravity.CENTER);
        pill.addView(title);

        final TextView sub = new TextView(ctx);
        sub.setText("可由车机端一键解锁  ·  长按此卡片 3 秒应急解锁");
        sub.setTextColor(0xFF94A3B8);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, Math.round(6 * density), 0, 0);
        pill.addView(sub);

        // 3-second long-press emergency unlock hatch on the pill itself
        final Handler unlockHandler = new Handler(Looper.getMainLooper());
        final Runnable unlockTask = new Runnable() {
            @Override
            public void run() {
                Log.i(TAG, "OctoPadCare: emergency 3s long-press unlock triggered");
                applyTouchFreeze(ctx.getApplicationContext(), false, true);
            }
        };
        pill.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    sub.setText("继续按住 3 秒即可应急解锁...");
                    sub.setTextColor(0xFF38BDF8);
                    unlockHandler.removeCallbacks(unlockTask);
                    unlockHandler.postDelayed(unlockTask, 3000L);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    unlockHandler.removeCallbacks(unlockTask);
                    sub.setText("可由车机端一键解锁  ·  长按此卡片 3 秒应急解锁");
                    sub.setTextColor(0xFF94A3B8);
                }
                return true;
            }
        });

        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pillLp.topMargin = dp48;
        root.addView(pill, pillLp);

        return root;
    }

    private static void ensureOctoTestReceiver(final Context appCtx) {
        if (appCtx == null || !sOctoTestRxRegistered.compareAndSet(false, true)) return;
        try {
            BroadcastReceiver rx = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null) return;
                    if (intent.hasExtra("freeze")) {
                        boolean f = intent.getIntExtra("freeze", 0) != 0;
                        Log.i(TAG, "OctoPadCare TEST_PADCARE freeze=" + f);
                        applyTouchFreeze(appCtx, f, false);
                    }
                    if (intent.hasExtra("brightness")) {
                        int pct = intent.getIntExtra("brightness", -1);
                        if (pct >= 0 && sOctoClassLoader != null) {
                            Log.i(TAG, "OctoPadCare TEST_PADCARE brightness=" + pct);
                            DisplayManager dm = (DisplayManager) appCtx.getSystemService(Context.DISPLAY_SERVICE);
                            Class<?> y1c = XposedHelpers.findClassIfExists("Y1.c", sOctoClassLoader);
                            if (y1c != null) {
                                XposedHelpers.callStaticMethod(y1c, "E", dm, pct, appCtx);
                            }
                        }
                    }
                    if (intent.getBooleanExtra("report", false) && sOctoClassLoader != null) {
                        try {
                            Class<?> l0a = XposedHelpers.findClassIfExists("L0.a", sOctoClassLoader);
                            if (l0a != null) {
                                Object inst = XposedHelpers.callStaticMethod(l0a, "a", appCtx);
                                if (inst != null) {
                                    XposedHelpers.callMethod(inst, "b", "all");
                                }
                            }
                        } catch (Throwable t) {
                            Log.w(TAG, "OctoPadCare TEST_PADCARE report err", t);
                        }
                    }
                }
            };
            IntentFilter filter = new IntentFilter("com.flyme.linkcompat.TEST_PADCARE");
            appCtx.registerReceiver(rx, filter, "com.flyme.octonanny.permission.BIND_NANNY_SERVICE",
                    null, Context.RECEIVER_EXPORTED);
            Log.i(TAG, "OctoPadCare: registered TEST_PADCARE receiver");
        } catch (Throwable t) {
            sOctoTestRxRegistered.set(false);
            Log.w(TAG, "OctoPadCare: register TEST_PADCARE err", t);
        }
    }

    // ==================== AutoCast: Real PlatformUtils Task Monitoring & Moving ====================

    private static void hookAutoCastPlatformUtils(final XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> puCls = XposedHelpers.findClassIfExists("com.flyme.auto.cast.platform.PlatformUtils", lpparam.classLoader);
            if (puCls == null) return;

            XposedBridge.hookAllMethods(puCls, "registerTaskStackListener", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object listener = (param.args != null && param.args.length > 0) ? param.args[0] : null;
                        if (listener == null) return;
                        List<Object> list = (List<Object>) XposedHelpers.getObjectField(param.thisObject, "mPlatformTaskListener");
                        if (list != null && !list.contains(listener)) {
                            list.add(listener);
                        }
                        if (!sCastTaskStackRegistered) {
                            Object tsl = XposedHelpers.getObjectField(param.thisObject, "mTaskStackListener");
                            if (tsl != null) {
                                Object atmSvc = getActivityTaskManagerService(lpparam.classLoader);
                                if (atmSvc != null) {
                                    XposedHelpers.callMethod(atmSvc, "registerTaskStackListener", tsl);
                                    sCastTaskStackRegistered = true;
                                    Log.i(TAG, "AutoCast: registered real TaskStackListener with ActivityTaskManager");
                                }
                            }
                        }
                        param.setResult(null);
                    } catch (Throwable t) {
                        Log.w(TAG, "AutoCast: registerTaskStackListener err", t);
                    }
                }
            });

            XposedBridge.hookAllMethods(puCls, "unregisterTaskStackListener", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object listener = (param.args != null && param.args.length > 0) ? param.args[0] : null;
                        List<Object> list = (List<Object>) XposedHelpers.getObjectField(param.thisObject, "mPlatformTaskListener");
                        if (list != null && listener != null) {
                            list.remove(listener);
                        }
                        if (sCastTaskStackRegistered && (list == null || list.isEmpty())) {
                            Object tsl = XposedHelpers.getObjectField(param.thisObject, "mTaskStackListener");
                            Object atmSvc = getActivityTaskManagerService(lpparam.classLoader);
                            if (tsl != null && atmSvc != null) {
                                XposedHelpers.callMethod(atmSvc, "unregisterTaskStackListener", tsl);
                                sCastTaskStackRegistered = false;
                                Log.i(TAG, "AutoCast: unregistered TaskStackListener");
                            }
                        }
                        param.setResult(null);
                    } catch (Throwable t) {
                        Log.w(TAG, "AutoCast: unregisterTaskStackListener err", t);
                    }
                }
            });

            XposedBridge.hookAllMethods(puCls, "moveTaskToDisplay", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args != null && param.args.length >= 3) {
                            int taskId = (Integer) param.args[1];
                            int displayId = (Integer) param.args[2];
                            moveRootTaskToDisplay(lpparam.classLoader, taskId, displayId);
                            param.setResult(null);
                        }
                    } catch (Throwable t) {
                        Log.w(TAG, "AutoCast: moveTaskToDisplay err", t);
                    }
                }
            });

            XposedBridge.hookAllMethods(puCls, "geTaskInfos", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        int[] ids = null;
                        if (param.args != null && param.args.length >= 2 && param.args[1] instanceof int[]) {
                            ids = (int[]) param.args[1];
                        }
                        if (ids != null && ids.length > 0 && param.getResult() instanceof List) {
                            param.setResult(filterTasksByIds((List<?>) param.getResult(), ids));
                        }
                    } catch (Throwable ignored) {}
                }
            });

            Log.i(TAG, "AutoCast: hooked PlatformUtils (TaskStackListener + moveTaskToDisplay + geTaskInfos)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookAutoCastPlatformUtils err " + t);
        }
    }

    // ==================== LauncherFlow / VirtualDevice: Real WindowManagerExt ====================

    private static void hookWindowManagerExt(final XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> wmExt = XposedHelpers.findClassIfExists("flyme.view.WindowManagerExt", lpparam.classLoader);
            if (wmExt == null) return;

            XposedBridge.hookAllMethods(wmExt, "moveTaskToDisplay", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args != null && param.args.length >= 2) {
                            int taskId = (Integer) param.args[0];
                            int displayId = (Integer) param.args[1];
                            moveRootTaskToDisplay(lpparam.classLoader, taskId, displayId);
                            param.setResult(null);
                        }
                    } catch (Throwable t) {
                        Log.w(TAG, "WindowManagerExt: moveTaskToDisplay err", t);
                    }
                }
            });

            XposedBridge.hookAllMethods(wmExt, "geTaskInfos", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args != null && param.args.length >= 1 && param.args[0] instanceof int[]
                                && param.getResult() instanceof List) {
                            int[] ids = (int[]) param.args[0];
                            if (ids.length > 0) {
                                param.setResult(filterTasksByIds((List<?>) param.getResult(), ids));
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });

            Log.i(TAG, "WindowManagerExt: hooked moveTaskToDisplay & geTaskInfos for " + lpparam.packageName);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookWindowManagerExt err " + t);
        }
    }

    // ==================== FlymeLauncher (CoPadDeck): BaseLinkApi Auto-Heal + AudioCast Policy Fix ====================

    private static boolean readPadAudioPolicyLink(Context ctx) {
        if (ctx == null) return true;
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), "pad_audio_policy_link", 1) == 1;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static void syncCoPadDeckAudioCast(final Object activityObj) {
        if (!(activityObj instanceof Context)) return;
        try {
            boolean on = readPadAudioPolicyLink((Context) activityObj);
            XposedHelpers.setBooleanField(activityObj, "mAudioCast", on);
            XposedHelpers.callMethod(activityObj, "updateQuickPills");
        } catch (Throwable t) {
            Log.w(TAG, "CoPadDeck: syncCoPadDeckAudioCast err", t);
        }
    }

    private static void hookFlymeLauncherBaseLink(final XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> baseLink = XposedHelpers.findClassIfExists(
                    "com.flyme.pad.baselink.link.api.BaseLinkApi", lpparam.classLoader);
            if (baseLink != null) {
                // Reset isInstalled when installListener fires again after StarryNet restart
                for (Method m : baseLink.getDeclaredMethods()) {
                    if (m.getName().contains("installListener") && m.getParameterTypes().length == 1
                            && m.getParameterTypes()[0] == baseLink) {
                        XposedBridge.hookMethod(m, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                try {
                                    Object self = param.args[0];
                                    if (self != null && XposedHelpers.getBooleanField(self, "isInstalled")) {
                                        XposedHelpers.setBooleanField(self, "isInstalled", false);
                                        XposedHelpers.setBooleanField(self, "isRegisterMessageSuccess", false);
                                        Log.i(TAG, "CoPadDeck: reset BaseLinkApi state for StarryNet reconnect re-registration");
                                    }
                                } catch (Throwable t) {
                                    Log.w(TAG, "CoPadDeck: BaseLinkApi reset err", t);
                                }
                            }
                        });
                        Log.i(TAG, "CoPadDeck: hooked BaseLinkApi." + m.getName());
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookFlymeLauncherBaseLink BaseLinkApi err " + t);
        }

        // Hot-patch installed /system/priv-app/FlymeLauncher CoPadDeckActivity audio-cast state
        try {
            Class<?> deckCls = XposedHelpers.findClassIfExists(
                    "com.meizu.flyme.launcher.CoPadDeckActivity", lpparam.classLoader);
            if (deckCls != null) {
                XposedHelpers.findAndHookMethod(deckCls, "queryIsDeviceCasting", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.thisObject instanceof Context) {
                            param.setResult(readPadAudioPolicyLink((Context) param.thisObject));
                        }
                    }
                });
                XposedHelpers.findAndHookMethod(deckCls, "onResume", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        syncCoPadDeckAudioCast(param.thisObject);
                    }
                });
                XposedHelpers.findAndHookMethod(deckCls, "toggleAudioCast", boolean.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        final Object act = param.thisObject;
                        syncCoPadDeckAudioCast(act);
                        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                syncCoPadDeckAudioCast(act);
                            }
                        }, 250L);
                    }
                });
                Log.i(TAG, "CoPadDeck: hooked CoPadDeckActivity (queryIsDeviceCasting, onResume, toggleAudioCast)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookFlymeLauncherBaseLink CoPadDeckActivity err " + t);
        }
    }

    private static Object getActivityTaskManagerService(ClassLoader cl) {
        try {
            Class<?> atm = XposedHelpers.findClassIfExists("android.app.ActivityTaskManager", cl);
            if (atm != null) {
                return XposedHelpers.callStaticMethod(atm, "getService");
            }
        } catch (Throwable t) {
            Log.w(TAG, "getActivityTaskManagerService err", t);
        }
        return null;
    }

    private static void moveRootTaskToDisplay(ClassLoader cl, int taskId, int displayId) {
        try {
            Object svc = getActivityTaskManagerService(cl);
            if (svc != null) {
                XposedHelpers.callMethod(svc, "moveRootTaskToDisplay", taskId, displayId);
                Log.i(TAG, "moveRootTaskToDisplay taskId=" + taskId + " -> displayId=" + displayId);
            }
        } catch (Throwable t) {
            Log.w(TAG, "moveRootTaskToDisplay(" + taskId + "," + displayId + ") err", t);
        }
    }

    private static List<ActivityManager.RunningTaskInfo> filterTasksByIds(List<?> all, int[] ids) {
        List<ActivityManager.RunningTaskInfo> out = new ArrayList<>();
        if (all == null || ids == null) return out;
        for (Object o : all) {
            if (!(o instanceof ActivityManager.RunningTaskInfo)) continue;
            ActivityManager.RunningTaskInfo ti = (ActivityManager.RunningTaskInfo) o;
            for (int id : ids) {
                if (ti.taskId == id) {
                    out.add(ti);
                    break;
                }
            }
        }
        return out;
    }

    // ==================== StarryNet (IotStarryNet 2.7.60): P2P/WS Stability Guard ====================

    private static boolean hasDeclaredField(Class<?> cls, String name) {
        if (cls == null || name == null) return false;
        try {
            cls.getDeclaredField(name);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isStarryHighChannelEmpty(ClassLoader cl) {
        try {
            Class<?> u6f = XposedHelpers.findClassIfExists("u6.f", cl);
            if (u6f == null) return true;
            Object inst = XposedHelpers.callStaticMethod(u6f, "i");
            if (inst == null) return true;
            Object highMap = XposedHelpers.getObjectField(inst, "mHighLinkedChannelMap");
            if (highMap instanceof Map) {
                return ((Map<?, ?>) highMap).isEmpty();
            }
        } catch (Throwable ignored) {}
        return true;
    }

    private static boolean isP2pShellWorkerAlive() {
        try {
            File dir = new File("/data/local/tmp/flymelink");
            if (!dir.isDirectory()) {
                return false;
            }
            String[] readyMarkers = new String[] {"p2p_worker.ready", "worker.ready"};
            for (String m : readyMarkers) {
                if (new File(dir, m).isFile()) {
                    return true;
                }
            }
            String[] pidMarkers = new String[] {"p2p_worker.pid", "worker.pid"};
            for (String p : pidMarkers) {
                File f = new File(dir, p);
                if (!f.isFile()) continue;
                try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                    String line = br.readLine();
                    if (line != null) {
                        String pid = line.trim();
                        if (!pid.isEmpty() && pid.matches("\\d+") && new File("/proc/" + pid).isDirectory()) {
                            return true;
                        }
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static String safeGetLocalP2pIp(Object gcMgr) {
        if (gcMgr == null) return null;
        try {
            Object v = XposedHelpers.callMethod(gcMgr, "D");
            return (v instanceof String) ? (String) v : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void bestEffortCancelAndRemoveP2p(Object gcMgr, boolean alsoRemoveGroup) {
        if (gcMgr == null) return;
        try {
            Object p2pMgr = XposedHelpers.getObjectField(gcMgr, "mP2pManager");
            Object p2pCh = XposedHelpers.getObjectField(gcMgr, "mP2pChannel");
            if (p2pMgr instanceof WifiP2pManager && p2pCh instanceof WifiP2pManager.Channel) {
                WifiP2pManager mgr = (WifiP2pManager) p2pMgr;
                WifiP2pManager.Channel ch = (WifiP2pManager.Channel) p2pCh;
                try { mgr.cancelConnect(ch, null); } catch (Throwable ignored) {}
                if (alsoRemoveGroup) {
                    try { mgr.removeGroup(ch, null); } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
    }

    private static Object resolveOuterAfh(Object innerListener, Class<?> afhCls) {
        if (innerListener == null || afhCls == null) return null;
        try {
            Object outer = XposedHelpers.getObjectField(innerListener, "this$0");
            if (outer != null && afhCls.isInstance(outer)) return outer;
        } catch (Throwable ignored) {}
        try {
            for (Field f : innerListener.getClass().getDeclaredFields()) {
                if (afhCls.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Object v = f.get(innerListener);
                    if (v != null) return v;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void clearStaleP2pLockBeforeConnect(Object gcMgr, String ssid, ClassLoader cl) {
        if (gcMgr == null || ssid == null) return;
        if (!isStarryHighChannelEmpty(cl)) {
            sP2pConnectingSinceMs = 0L;
            return;
        }
        try {
            String peerGoMac = (String) XposedHelpers.getObjectField(gcMgr, "mPeerGoMac");
            String curNet = (String) XposedHelpers.getObjectField(gcMgr, "mNetWork");
            boolean connecting = XposedHelpers.getBooleanField(gcMgr, "isConnecting");

            if (peerGoMac != null) {
                String localIp = safeGetLocalP2pIp(gcMgr);
                boolean noLocalIp = (localIp == null || localIp.isEmpty());
                boolean sameSsid = ssid.equals(curNet);
                // High-speed WS channel is empty: clear stale lock for both diff-SSID / no-IP zombie
                // and same-SSID-with-IP (so A()/B() enter G()/H() to reuse & rebuild WS via K()).
                XposedHelpers.setObjectField(gcMgr, "mPeerGoMac", null);
                XposedHelpers.setObjectField(gcMgr, "mNetWork", null);
                XposedHelpers.setBooleanField(gcMgr, "isConnecting", false);
                sP2pConnectingSinceMs = 0L;
                if (noLocalIp) {
                    bestEffortCancelAndRemoveP2p(gcMgr, true);
                }
                Log.i(TAG, "StarryP2pGuard: cleared stale P2P lock before connect ssid="
                        + ssid + " prevNet=" + curNet + " sameSsid=" + sameSsid + " hadLocalIp=" + !noLocalIp);
                return;
            }

            if (connecting) {
                long now = SystemClock.uptimeMillis();
                if (sP2pConnectingSinceMs == 0L) {
                    sP2pConnectingSinceMs = now;
                } else if (now - sP2pConnectingSinceMs > 35_000L) {
                    XposedHelpers.setBooleanField(gcMgr, "isConnecting", false);
                    XposedHelpers.setObjectField(gcMgr, "mPeerGoMac", null);
                    XposedHelpers.setObjectField(gcMgr, "mNetWork", null);
                    sP2pConnectingSinceMs = 0L;
                    bestEffortCancelAndRemoveP2p(gcMgr, false);
                    Log.i(TAG, "StarryP2pGuard: reset stuck af.h.isConnecting after >35s");
                }
            } else {
                sP2pConnectingSinceMs = 0L;
            }
        } catch (Throwable t) {
            Log.w(TAG, "StarryP2pGuard: clearStaleP2pLockBeforeConnect err", t);
        }
    }

    private static boolean handleP2pGroupInfoInConnect(
            final Object gcMgr,
            final ClassLoader cl,
            final String goIpArg,
            final String targetSsid,
            final byte[] identifier,
            final int port,
            final int freq,
            final String passphrase,
            final String peerMac,
            final WifiP2pGroup group,
            final boolean isHPath) {
        if (gcMgr == null || group == null || targetSsid == null) return false;
        final String pathTag = isHPath ? "af.h.H" : "af.h.G";
        String networkName = group.getNetworkName();
        boolean sameSsid = (networkName != null && networkName.equals(targetSsid));
        String localIp = safeGetLocalP2pIp(gcMgr);
        boolean hasLocalIp = (localIp != null && !localIp.isEmpty());

        // Case 1: Same SSID and p2p0 IP is alive -> reuse existing group & rebuild WS via K()
        if (sameSsid && hasLocalIp) {
            WifiP2pDevice owner = group.getOwner();
            if (owner == null) return false;
            String resolvedGoIp = (goIpArg == null || goIpArg.trim().isEmpty())
                    ? "192.168.49.1" : goIpArg.trim();
            XposedHelpers.setObjectField(gcMgr, "mPeerGoMac", owner.deviceAddress);
            XposedHelpers.setObjectField(gcMgr, "mNetWork", targetSsid);
            XposedHelpers.setObjectField(gcMgr, "mIdentifier", identifier);
            XposedHelpers.setIntField(gcMgr, "mPeerPort", port);
            XposedHelpers.setBooleanField(gcMgr, "isConnecting", false);
            sP2pConnectingSinceMs = 0L;
            XposedHelpers.callMethod(gcMgr, "K", port, resolvedGoIp, owner.deviceAddress, localIp);
            Log.i(TAG, "StarryP2pGuard: " + pathTag + " fixed reuse goIp=" + resolvedGoIp
                    + " localIp=" + localIp + " owner=" + owner.deviceAddress);
            return true;
        }

        // Case 2: Same-SSID zombie group (no p2p0 IP) OR different SSID while high-speed WS channel is empty
        boolean isZombieSameSsid = sameSsid && !hasLocalIp;
        boolean isStaleDiffSsid = !sameSsid && isStarryHighChannelEmpty(cl);
        if (!isZombieSameSsid && !isStaleDiffSsid) {
            return false;
        }

        final Object p2pMgrObj = XposedHelpers.getObjectField(gcMgr, "mP2pManager");
        final Object p2pChObj = XposedHelpers.getObjectField(gcMgr, "mP2pChannel");
        XposedHelpers.setObjectField(gcMgr, "mPeerGoMac", null);
        XposedHelpers.setObjectField(gcMgr, "mNetWork", null);
        XposedHelpers.setBooleanField(gcMgr, "isConnecting", false);
        sP2pConnectingSinceMs = 0L;

        Log.i(TAG, "StarryP2pGuard: " + pathTag + " tearing down "
                + (isZombieSameSsid ? "same-SSID zombie group" : "stale diff-SSID group")
                + " curGroup=" + networkName + " targetSsid=" + targetSsid + " -> reconnect in 450ms");

        if (!(p2pMgrObj instanceof WifiP2pManager) || !(p2pChObj instanceof WifiP2pManager.Channel)) {
            return true;
        }
        final WifiP2pManager p2pMgr = (WifiP2pManager) p2pMgrObj;
        final WifiP2pManager.Channel p2pCh = (WifiP2pManager.Channel) p2pChObj;
        try { p2pMgr.cancelConnect(p2pCh, null); } catch (Throwable ignored) {}

        final AtomicBoolean fired = new AtomicBoolean(false);
        final Runnable scheduleReconnect = new Runnable() {
            @Override
            public void run() {
                if (!fired.compareAndSet(false, true)) return;
                new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (!isStarryHighChannelEmpty(cl)) {
                                Log.i(TAG, "StarryP2pGuard: " + pathTag + " deferred reconnect skipped (WS already up)");
                                return;
                            }
                            synchronized (gcMgr) {
                                if (XposedHelpers.getBooleanField(gcMgr, "isConnecting")) {
                                    Log.i(TAG, "StarryP2pGuard: " + pathTag + " deferred reconnect skipped (already connecting)");
                                    return;
                                }
                                XposedHelpers.setBooleanField(gcMgr, "isConnecting", true);
                            }
                            sP2pConnectingSinceMs = SystemClock.uptimeMillis();
                            try {
                                Object xjMgr = XposedHelpers.getObjectField(gcMgr, "mXjWifiManager");
                                if (xjMgr != null) {
                                    XposedHelpers.callMethod(xjMgr, "a", goIpArg);
                                }
                            } catch (Throwable ignored) {}
                            try {
                                XposedHelpers.callMethod(gcMgr, "e");
                            } catch (Throwable ignored) {}

                            XposedHelpers.setObjectField(gcMgr, "mNetWork", targetSsid);
                            XposedHelpers.setObjectField(gcMgr, "mIdentifier", identifier);
                            XposedHelpers.setIntField(gcMgr, "mPeerPort", port);
                            XposedHelpers.setObjectField(gcMgr, "mPassphrase", passphrase);
                            XposedHelpers.setIntField(gcMgr, "mFreq", freq);
                            if (isHPath && peerMac != null && !peerMac.isEmpty()) {
                                XposedHelpers.setObjectField(gcMgr, "mPeerGoMac", peerMac);
                            }

                            WifiP2pConfig.Builder builder = new WifiP2pConfig.Builder()
                                    .setPassphrase(passphrase);
                            if (freq > 0) {
                                builder.setGroupOperatingFrequency(freq);
                            }
                            if (isHPath) {
                                if (peerMac != null && !peerMac.isEmpty()) {
                                    builder.setDeviceAddress(MacAddress.fromString(peerMac));
                                }
                                XposedHelpers.callMethod(gcMgr, "E", builder, targetSsid);
                            } else {
                                try {
                                    builder.setNetworkName(targetSsid);
                                } catch (IllegalArgumentException iae) {
                                    XposedHelpers.callMethod(gcMgr, "E", builder, targetSsid);
                                }
                            }
                            WifiP2pConfig cfg = builder.build();
                            p2pMgr.connect(p2pCh, cfg, (WifiP2pManager.ActionListener) gcMgr);
                            Log.i(TAG, "StarryP2pGuard: " + pathTag + " deferred connect() issued ssid="
                                    + targetSsid + " freq=" + freq + " isH=" + isHPath);
                        } catch (Throwable t) {
                            try { XposedHelpers.setBooleanField(gcMgr, "isConnecting", false); } catch (Throwable ignored) {}
                            sP2pConnectingSinceMs = 0L;
                            Log.w(TAG, "StarryP2pGuard: " + pathTag + " deferred connect() err", t);
                        }
                    }
                }, 450L);
            }
        };

        try {
            p2pMgr.removeGroup(p2pCh, new WifiP2pManager.ActionListener() {
                @Override
                public void onSuccess() {
                    Log.i(TAG, "StarryP2pGuard: " + pathTag + " removeGroup onSuccess -> scheduling reconnect");
                    scheduleReconnect.run();
                }

                @Override
                public void onFailure(int reason) {
                    Log.i(TAG, "StarryP2pGuard: " + pathTag + " removeGroup onFailure(" + reason + ") -> scheduling reconnect");
                    scheduleReconnect.run();
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "StarryP2pGuard: " + pathTag + " removeGroup call err, scheduling reconnect anyway", t);
            scheduleReconnect.run();
        }
        return true;
    }

    private static void hookStarryP2pStability(final XC_LoadPackage.LoadPackageParam lpparam) {
        // 1. af.h (WiFiP2pGCManager): short-circuit tryShellConnect 38.4s block, break stale SSID/BUSY deadlock, fix G() & H()
        try {
            final Class<?> afh = XposedHelpers.findClassIfExists("af.h", lpparam.classLoader);
            if (afh != null
                    && hasDeclaredField(afh, "mPeerGoMac")
                    && hasDeclaredField(afh, "mNetWork")
                    && hasDeclaredField(afh, "isConnecting")
                    && hasDeclaredField(afh, "mIdentifier")
                    && hasDeclaredField(afh, "mPeerPort")) {

                try {
                    XposedHelpers.findAndHookMethod(afh, "tryShellConnect", new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                if (!isP2pShellWorkerAlive()) {
                                    Log.i(TAG, "StarryP2pGuard: short-circuit af.h.tryShellConnect (no worker active)");
                                    param.setResult(Boolean.FALSE);
                                }
                            } catch (Throwable ignored) {}
                        }
                    });
                } catch (Throwable t) {
                    Log.w(TAG, "StarryP2pGuard: hook af.h.tryShellConnect err", t);
                }

                try {
                    XposedHelpers.findAndHookMethod(afh, "B",
                            String.class, String.class, String.class, int.class, int.class, byte[].class, String.class,
                            new XC_MethodHook() {
                                @Override
                                protected void beforeHookedMethod(MethodHookParam param) {
                                    String ssid = (param.args != null && param.args.length > 0 && param.args[0] instanceof String)
                                            ? (String) param.args[0] : null;
                                    clearStaleP2pLockBeforeConnect(param.thisObject, ssid, lpparam.classLoader);
                                }
                            });
                } catch (Throwable t) {
                    Log.w(TAG, "StarryP2pGuard: hook af.h.B err", t);
                }

                try {
                    XposedHelpers.findAndHookMethod(afh, "A",
                            String.class, String.class, int.class, int.class, byte[].class, String.class,
                            new XC_MethodHook() {
                                @Override
                                protected void beforeHookedMethod(MethodHookParam param) {
                                    String ssid = (param.args != null && param.args.length > 0 && param.args[0] instanceof String)
                                            ? (String) param.args[0] : null;
                                    clearStaleP2pLockBeforeConnect(param.thisObject, ssid, lpparam.classLoader);
                                }
                            });
                } catch (Throwable t) {
                    Log.w(TAG, "StarryP2pGuard: hook af.h.A err", t);
                }

                try {
                    XposedHelpers.findAndHookMethod(afh, "G",
                            String.class, String.class, byte[].class, int.class,
                            int.class, String.class, WifiP2pGroup.class,
                            new XC_MethodHook() {
                                @Override
                                protected void beforeHookedMethod(MethodHookParam param) {
                                    try {
                                        WifiP2pGroup group = (WifiP2pGroup) param.args[6];
                                        if (group == null) return;
                                        boolean handled = handleP2pGroupInfoInConnect(
                                                param.thisObject,
                                                lpparam.classLoader,
                                                (String) param.args[0],
                                                (String) param.args[1],
                                                (byte[]) param.args[2],
                                                (Integer) param.args[3],
                                                (Integer) param.args[4],
                                                (String) param.args[5],
                                                null,
                                                group,
                                                false);
                                        if (handled) {
                                            param.setResult(null);
                                        }
                                    } catch (Throwable t) {
                                        Log.w(TAG, "StarryP2pGuard: af.h.G hook err", t);
                                    }
                                }
                            });
                } catch (Throwable t) {
                    Log.w(TAG, "StarryP2pGuard: hook af.h.G err", t);
                }

                try {
                    XposedHelpers.findAndHookMethod(afh, "H",
                            String.class, String.class, byte[].class, int.class,
                            String.class, String.class, int.class, WifiP2pGroup.class,
                            new XC_MethodHook() {
                                @Override
                                protected void beforeHookedMethod(MethodHookParam param) {
                                    try {
                                        WifiP2pGroup group = (WifiP2pGroup) param.args[7];
                                        if (group == null) return;
                                        boolean handled = handleP2pGroupInfoInConnect(
                                                param.thisObject,
                                                lpparam.classLoader,
                                                (String) param.args[0],
                                                (String) param.args[1],
                                                (byte[]) param.args[2],
                                                (Integer) param.args[3],
                                                (Integer) param.args[6],
                                                (String) param.args[4],
                                                (String) param.args[5],
                                                group,
                                                true);
                                        if (handled) {
                                            param.setResult(null);
                                        }
                                    } catch (Throwable t) {
                                        Log.w(TAG, "StarryP2pGuard: af.h.H hook err", t);
                                    }
                                }
                            });
                } catch (Throwable t) {
                    Log.w(TAG, "StarryP2pGuard: hook af.h.H err", t);
                }

                try {
                    Class<?> afhb = XposedHelpers.findClassIfExists("af.h$b", lpparam.classLoader);
                    if (afhb != null) {
                        XposedHelpers.findAndHookMethod(afhb, "onFailure", int.class, new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                try {
                                    int code = (Integer) param.args[0];
                                    if (code == WifiP2pManager.BUSY && isStarryHighChannelEmpty(lpparam.classLoader)) {
                                        Object outer = resolveOuterAfh(param.thisObject, afh);
                                        if (outer != null) {
                                            bestEffortCancelAndRemoveP2p(outer, false);
                                            XposedHelpers.setObjectField(outer, "mPeerGoMac", null);
                                            XposedHelpers.setObjectField(outer, "mNetWork", null);
                                            XposedHelpers.setBooleanField(outer, "isConnecting", false);
                                            sP2pConnectingSinceMs = 0L;
                                            Log.i(TAG, "StarryP2pGuard: af.h$b.onFailure(BUSY) cancelled pending connect & cleared P2P lock");
                                        }
                                    }
                                } catch (Throwable t) {
                                    Log.w(TAG, "StarryP2pGuard: af.h$b.onFailure hook err", t);
                                }
                            }
                        });
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "StarryP2pGuard: hook af.h$b.onFailure err", t);
                }

                Log.i(TAG, "StarryP2pGuard: hooked af.h (tryShellConnect, A, B, G, H, $b.onFailure)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookStarryP2pStability af.h err " + t);
        }

        // 2. sf.a (GcChannel): do not swallow onP2pGcConnected when isP2pConnected() is stale true while WS is empty
        try {
            Class<?> sfa = XposedHelpers.findClassIfExists("sf.a", lpparam.classLoader);
            if (sfa != null && hasDeclaredField(sfa, "mManager")) {
                XposedHelpers.findAndHookMethod(sfa, "i",
                        int.class, String.class, byte[].class, String.class,
                        new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                try {
                                    String addr = (String) param.args[1];
                                    if (addr == null || addr.trim().isEmpty()) {
                                        param.args[1] = "192.168.49.1";
                                    }
                                    byte[] identifier = (byte[]) param.args[2];
                                    if (identifier == null) return;
                                    Class<?> zfi = XposedHelpers.findClassIfExists("zf.i", lpparam.classLoader);
                                    if (zfi == null) return;
                                    Object mgr = XposedHelpers.callStaticMethod(zfi, "B0");
                                    if (mgr == null) return;
                                    Object connDev = XposedHelpers.callMethod(mgr, "m0", (Object) identifier);
                                    if (connDev == null) return;
                                    Boolean p2pConnected = (Boolean) XposedHelpers.callMethod(connDev, "isP2pConnected");
                                    if (Boolean.TRUE.equals(p2pConnected) && isStarryHighChannelEmpty(lpparam.classLoader)) {
                                        // Clear stale PROFILE_GO (4) | PROFILE_GC (8) bits so onP2pGcConnected rebuilds P2P/WS
                                        XposedHelpers.callMethod(connDev, "setProtocolStatus", false, 12);
                                        Log.i(TAG, "StarryP2pGuard: sf.a.i cleared stale isP2pConnected (WS map empty)");
                                    }
                                } catch (Throwable t) {
                                    Log.w(TAG, "StarryP2pGuard: sf.a.i hook err", t);
                                }
                            }
                        });
                Log.i(TAG, "StarryP2pGuard: hooked sf.a.i (GcChannel.onP2pGcConnected)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookStarryP2pStability sf.a err " + t);
        }

        // 3. u6.f.f() (ChannelLock): hold WifiLock alongside WakeLock while high-speed WS channel is active
        try {
            Class<?> u6f = XposedHelpers.findClassIfExists("u6.f", lpparam.classLoader);
            if (u6f != null
                    && hasDeclaredField(u6f, "mHighLinkedChannelMap")
                    && hasDeclaredField(u6f, "wakeLock")) {
                XposedHelpers.findAndHookMethod(u6f, "f", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Object highMap = XposedHelpers.getObjectField(param.thisObject, "mHighLinkedChannelMap");
                            boolean hasHigh = (highMap instanceof Map) && !((Map<?, ?>) highMap).isEmpty();
                            synchronized (sStarryWifiLockGuard) {
                                if (hasHigh) {
                                    if (sStarryWifiLock == null) {
                                        Context ctx = null;
                                        try {
                                            Class<?> y9f = XposedHelpers.findClassIfExists("y9.f", lpparam.classLoader);
                                            if (y9f != null) {
                                                Object c = XposedHelpers.callStaticMethod(y9f, "h");
                                                if (c instanceof Context) {
                                                    ctx = ((Context) c).getApplicationContext();
                                                }
                                            }
                                        } catch (Throwable ignored) {}
                                        if (ctx != null) {
                                            WifiManager wm = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
                                            if (wm != null) {
                                                WifiManager.WifiLock wl = null;
                                                int modeUsed = WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                                                if (Build.VERSION.SDK_INT >= 29) {
                                                    try {
                                                        wl = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY,
                                                                "com.upuphone.starrynet:channel_wifilock");
                                                        modeUsed = WifiManager.WIFI_MODE_FULL_LOW_LATENCY;
                                                    } catch (Throwable ignored) {}
                                                }
                                                if (wl == null) {
                                                    wl = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                                                            "com.upuphone.starrynet:channel_wifilock");
                                                    modeUsed = WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                                                }
                                                wl.setReferenceCounted(false);
                                                wl.acquire();
                                                sStarryWifiLock = wl;
                                                Log.i(TAG, "StarryP2pGuard: acquired WifiLock mode=" + modeUsed);
                                            }
                                        }
                                    } else if (!sStarryWifiLock.isHeld()) {
                                        sStarryWifiLock.acquire();
                                    }
                                } else {
                                    if (sStarryWifiLock != null) {
                                        try {
                                            if (sStarryWifiLock.isHeld()) {
                                                sStarryWifiLock.release();
                                            }
                                        } catch (Throwable ignored) {}
                                        sStarryWifiLock = null;
                                        Log.i(TAG, "StarryP2pGuard: released WifiLock (high channel map empty)");
                                    }
                                }
                            }
                        } catch (Throwable t) {
                            Log.w(TAG, "StarryP2pGuard: u6.f.f WifiLock hook err", t);
                        }
                    }
                });
                Log.i(TAG, "StarryP2pGuard: hooked u6.f.f (ChannelLock WifiLock guard)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookStarryP2pStability u6.f err " + t);
        }
    }

    // ==================== StarryNet UIBC + AudioRecord fixedVolume + No-AEC/NS + AudioFocus Synthesis ====================

    private static boolean isMapProcessName(String pkg) {
        if (pkg == null) return false;
        return "com.autonavi.minimap".equals(pkg)
                || "com.baidu.BaiduMap".equals(pkg)
                || "com.tencent.map".equals(pkg);
    }

    private static String pickActiveAudioProcessName(Map<?, ?> activeMap) {
        if (activeMap == null || activeMap.isEmpty()) return null;
        String fallbackMap = null;
        for (Map.Entry<?, ?> entry : activeMap.entrySet()) {
            Object k = entry.getKey();
            String proc = (k instanceof String) ? ((String) k).trim() : null;
            if (proc == null || proc.isEmpty() || "com.upuphone.starrynet".equals(proc)) {
                continue;
            }
            if (isMapProcessName(proc)) {
                if (fallbackMap == null) fallbackMap = proc;
            } else {
                return proc;
            }
        }
        return fallbackMap;
    }

    private static void hookStarryUibcAndAudio(final XC_LoadPackage.LoadPackageParam lpparam) {
        // 1. Scoped pd.j.c() privilege elevation (ONLY active inside mb.f.<init> and gd.f.H0)
        try {
            Class<?> pdj = XposedHelpers.findClassIfExists("pd.j", lpparam.classLoader);
            if (pdj != null && hasDeclaredField(pdj, "mIsSysApp")) {
                XposedHelpers.findAndHookMethod(pdj, "c", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(sAllowSysAppPrivilege.get())) {
                            param.setResult(Boolean.TRUE);
                        }
                    }
                });
                Log.i(TAG, "StarryUibcFix: hooked pd.j.c() (scoped ThreadLocal elevation)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook pd.j.c err " + t);
        }

        // 2. mb.f.<init>() — unlock InputManager.injectInputEvent for Rear-Seat Care (AutoPadCare) remote touch & back key
        try {
            Class<?> mbf = XposedHelpers.findClassIfExists("mb.f", lpparam.classLoader);
            if (mbf != null && hasDeclaredField(mbf, "injectInputEventMethod")) {
                XposedHelpers.findAndHookConstructor(mbf, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        sAllowSysAppPrivilege.set(Boolean.TRUE);
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        sAllowSysAppPrivilege.remove();
                        try {
                            Object self = param.thisObject;
                            Object im = XposedHelpers.getObjectField(self, "inputManager");
                            Object inj = XposedHelpers.getObjectField(self, "injectInputEventMethod");
                            if (im == null || inj == null) {
                                XposedHelpers.setObjectField(self, "inputManager", XposedHelpers.callMethod(self, "b"));
                                XposedHelpers.setObjectField(self, "injectInputEventMethod", XposedHelpers.callMethod(self, "a"));
                                XposedHelpers.setObjectField(self, "keyEventSetDisplayIdMethod", XposedHelpers.callMethod(self, "c"));
                                XposedHelpers.setObjectField(self, "motionEventSetDisplayIdMethod", XposedHelpers.callMethod(self, "d"));
                                im = XposedHelpers.getObjectField(self, "inputManager");
                                inj = XposedHelpers.getObjectField(self, "injectInputEventMethod");
                            }
                            boolean ready = (im != null && inj != null);
                            Log.i(TAG, "StarryUibcFix: mb.f ready=" + ready
                                    + " inputManager=" + (im != null) + " injectMethod=" + (inj != null));
                        } catch (Throwable t) {
                            Log.w(TAG, "StarryUibcFix: mb.f afterHook err", t);
                        }
                    }
                });
                Log.i(TAG, "StarryUibcFix: hooked mb.f.<init>()");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook mb.f.<init> err " + t);
        }

        // 3. gd.f.H0(ib.c) + gd.b.c(...) + gd.c.a(int) — fixedVolume AudioRecord & skip AEC/NS on REMOTE_SUBMIX (8)
        try {
            Class<?> gdf = XposedHelpers.findClassIfExists("gd.f", lpparam.classLoader);
            Class<?> ibc = XposedHelpers.findClassIfExists("ib.c", lpparam.classLoader);
            if (gdf != null && ibc != null && hasDeclaredField(gdf, "mAudioSourceType")) {
                XposedHelpers.findAndHookMethod(gdf, "H0", ibc, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        sAllowSysAppPrivilege.set(Boolean.TRUE);
                        sCurrentAudioSource.set(param.thisObject);
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        sAllowSysAppPrivilege.remove();
                        sCurrentAudioSource.remove();
                    }
                });
                Log.i(TAG, "StarryAudioFix: hooked gd.f.H0(ib.c)");
            }

            Class<?> gdb = XposedHelpers.findClassIfExists("gd.b", lpparam.classLoader);
            if (gdb != null) {
                XposedHelpers.findAndHookMethod(gdb, "c",
                        int.class, int.class, int.class, int.class, int.class,
                        new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                if (param.getResult() == null) {
                                    try {
                                        int source = (Integer) param.args[0];
                                        int rate = (Integer) param.args[1];
                                        int ch = (Integer) param.args[2];
                                        int fmt = (Integer) param.args[3];
                                        int bufSize = (Integer) param.args[4];
                                        AudioRecord fallback = new AudioRecord(source, rate, ch, fmt, bufSize);
                                        param.setResult(fallback);
                                        Log.w(TAG, "StarryAudioFix: gd.b.c returned null, fallback AudioRecord source="
                                                + source + " state=" + fallback.getState());
                                    } catch (Throwable t) {
                                        Log.w(TAG, "StarryAudioFix: gd.b.c fallback err", t);
                                    }
                                }
                            }
                        });
                Log.i(TAG, "StarryAudioFix: hooked gd.b.c fallback");
            }

            Class<?> gdc = XposedHelpers.findClassIfExists("gd.c", lpparam.classLoader);
            if (gdc != null && hasDeclaredField(gdc, "mShouldEnableAec")) {
                XposedHelpers.findAndHookMethod(gdc, "a", int.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object audioSrc = sCurrentAudioSource.get();
                            if (audioSrc == null) return;
                            int srcType = XposedHelpers.getIntField(audioSrc, "mAudioSourceType");
                            if (srcType == 8) { // MediaRecorder.AudioSource.REMOTE_SUBMIX
                                int sessionId = (Integer) param.args[0];
                                Log.i(TAG, "StarryAudioFix: skipped AEC/NS on REMOTE_SUBMIX session=" + sessionId);
                                param.setResult(null);
                            }
                        } catch (Throwable t) {
                            Log.w(TAG, "StarryAudioFix: gd.c.a hook err", t);
                        }
                    }
                });
                Log.i(TAG, "StarryAudioFix: hooked gd.c.a(int) (skip AEC/NS on REMOTE_SUBMIX)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookStarryAudio gd.* err " + t);
        }

        // 4. fb.b.G(cb.b, wa.a$b, int, boolean, boolean) — synthesize AF stack on HyperOS so car receives playAudio(GAIN)
        try {
            Class<?> fbb = XposedHelpers.findClassIfExists("fb.b", lpparam.classLoader);
            final Class<?> cbb = XposedHelpers.findClassIfExists("cb.b", lpparam.classLoader);
            Class<?> waab = XposedHelpers.findClassIfExists("wa.a$b", lpparam.classLoader);
            if (fbb != null && cbb != null && waab != null) {
                XposedHelpers.findAndHookMethod(fbb, "G",
                        cbb, waab, int.class, boolean.class, boolean.class,
                        new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                try {
                                    Object afStack = param.args[0];
                                    Object activeAudio = param.args[1];
                                    boolean isSinkAFLost = Boolean.TRUE.equals(param.args[3]);
                                    if (isSinkAFLost || activeAudio == null) return;
                                    if (!Boolean.TRUE.equals(XposedHelpers.callMethod(activeAudio, "f"))) return;
                                    boolean afEmpty = (afStack == null)
                                            || Boolean.TRUE.equals(XposedHelpers.callMethod(afStack, "e"));
                                    if (!afEmpty) return;

                                    Object mapObj = XposedHelpers.callMethod(activeAudio, "e");
                                    if (!(mapObj instanceof Map)) return;
                                    String procName = pickActiveAudioProcessName((Map<?, ?>) mapObj);
                                    if (procName == null || procName.isEmpty()) return;

                                    Object synth = XposedHelpers.callStaticMethod(cbb, "j", procName + "_1");
                                    if (synth != null) {
                                        param.args[0] = synth;
                                        Log.i(TAG, "StarryAudioFix: synthesized AF stack pkg=" + procName
                                                + " -> playAudio(GAIN)");
                                    }
                                } catch (Throwable t) {
                                    Log.w(TAG, "StarryAudioFix: fb.b.G hook err", t);
                                }
                            }
                        });
                Log.i(TAG, "StarryAudioFix: hooked fb.b.G (HyperOS AF stack synthesis)");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook fb.b.G err " + t);
        }
    }

    // ==================== StarryNet UIBC Touch Diagnostics ====================

    private static void hookStarryTouchDiag(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> gCls = XposedHelpers.findClassIfExists("mb.g", lpparam.classLoader);
            if (gCls != null) {
                XposedBridge.hookAllMethods(gCls, "L0", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            int did = (Integer) param.args[0];
                            int cnt = (Integer) param.args[1];
                            MotionEvent.PointerProperties[] pp = (MotionEvent.PointerProperties[]) param.args[2];
                            MotionEvent.PointerCoords[] pc = (MotionEvent.PointerCoords[]) param.args[3];
                            int act = (Integer) param.args[4];
                            if (act == 0 || act == 1 || act == 3 || (act & 0xff) == 5 || (act & 0xff) == 6) {
                                StringBuilder sb = new StringBuilder();
                                sb.append("L0 did=").append(did).append(" act=").append(act).append(" cnt=").append(cnt);
                                for (int i = 0; i < cnt && i < 3; i++) {
                                    sb.append(" p").append(i).append("(id=").append(pp[i].id)
                                      .append(",x=").append(pc[i].x).append(",y=").append(pc[i].y).append(")");
                                }
                                Log.i("StarryTouchDiag", sb.toString());
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.hookAllMethods(gCls, "H0", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object msg = param.args[0];
                            int act = (Integer) XposedHelpers.callMethod(msg, "getAction");
                            if (act == 0 || act == 1) {
                                String tag = (String) XposedHelpers.callMethod(msg, "getTag");
                                int w = (Integer) XposedHelpers.callMethod(msg, "getWidth");
                                int h = (Integer) XposedHelpers.callMethod(msg, "getHeight");
                                List<?> list = (List<?>) XposedHelpers.callMethod(msg, "getTrackInfosList");
                                String p0 = "";
                                if (list != null && !list.isEmpty()) {
                                    Object t0 = list.get(0);
                                    p0 = " raw=(" + XposedHelpers.callMethod(t0, "getX") + "," + XposedHelpers.callMethod(t0, "getY") + ",tid=" + XposedHelpers.callMethod(t0, "getTrackId") + ")";
                                }
                                Log.i("StarryTouchDiag", "H0 tag=" + tag + " act=" + act + " wh=" + w + "x" + h + " n=" + (list == null ? 0 : list.size()) + p0);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
            Class<?> fCls = XposedHelpers.findClassIfExists("mb.f", lpparam.classLoader);
            if (fCls != null) {
                XposedBridge.hookAllMethods(fCls, "e", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Object ev = param.args[0];
                            if (ev instanceof MotionEvent) {
                                MotionEvent me = (MotionEvent) ev;
                                int act = me.getActionMasked();
                                if (act == 0 || act == 1 || act == 3) {
                                    Object did = XposedHelpers.callMethod(me, "getDisplayId");
                                    Log.i("StarryTouchDiag", "inject MotionEvent did=" + did
                                            + " act=" + act + " x=" + me.getX() + " y=" + me.getY()
                                            + " cnt=" + me.getPointerCount() + " src=0x" + Integer.toHexString(me.getSource())
                                            + " dt=" + me.getDownTime() + " et=" + me.getEventTime()
                                            + " res=" + param.getResult());
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookStarryTouchDiag err " + t);
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || lpparam.packageName == null) return;
        if (ALLOWED_PKGS.contains(lpparam.packageName)) {
            spoofCoPadIdentity(lpparam);
            return;
        }
        if (!"android".equals(lpparam.packageName)) return;
        XposedBridge.log(TAG + ": loaded in system_server");
        Log.i(TAG, "Loaded in system_server");

        Class<?> permImpl = XposedHelpers.findClassIfExists(
                "com.android.server.pm.permission.PermissionManagerServiceImpl", lpparam.classLoader);
        if (permImpl != null) {
            XposedBridge.hookAllMethods(permImpl, "shouldGrantPermissionBySignature", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length >= 1 && isAllowedPackage(param.args[0])) {
                        param.setResult(Boolean.TRUE);
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked PermissionManagerServiceImpl#shouldGrantPermissionBySignature");
        } else {
            XposedBridge.log(TAG + ": PermissionManagerServiceImpl not found!");
        }

        Class<?> permStub = XposedHelpers.findClassIfExists(
                "com.android.server.pm.permission.PermissionManagerServiceStub", lpparam.classLoader);
        if (permStub != null) {
            XposedBridge.hookAllMethods(permStub, "isTrustedSystemSignature", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length >= 2
                            && param.args[0] instanceof Signature[]
                            && param.args[1] instanceof String
                            && ALLOWED_PKGS.contains(param.args[1])
                            && hasAllowedSignature((Signature[]) param.args[0])) {
                        param.setResult(Boolean.TRUE);
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked PermissionManagerServiceStub#isTrustedSystemSignature");
        }
    }
}

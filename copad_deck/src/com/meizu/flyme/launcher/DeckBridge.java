package com.meizu.flyme.launcher;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;

/**
 * Lightweight bridge inside com.meizu.flyme.launcher (CoPadDeckApp).
 * - Tees PadLinkApi's official Map & Music LinkCallbacks so both CoPadDeckActivity
 *   and FlymeLinkKeeper's MIUI Home Screen AppWidgets stay 100% live in sync.
 * - Accepts widget commands (map_cast, music_prev/next/play_pause/enter_app, sync)
 *   over explicit local broadcasts with zero changes to FlymeLauncher's AndroidManifest.
 */
public final class DeckBridge {
    private static final String TAG = "CoPadDeckBridge";

    public static final String KEEPER_PKG = "com.flyme.linkcompat.keeper";
    public static final String ACTION_ECO_STATE = "com.flyme.linkcompat.keeper.ACTION_ECO_STATE";
    public static final String ACTION_DECK_CMD = "com.meizu.flyme.launcher.ACTION_DECK_CMD";

    private static final String UNITE_MEDIA = "com.flyme.auto.mediacontrol";
    private static final String UNITE_NAVI = "com.flyme.auto.naviwidget";

    private static volatile boolean sInstalled = false;
    private static Application sApp;
    private static final Handler sMain = new Handler(Looper.getMainLooper());

    // Cached navi raw JSON for road-condition bar rendering in widgets
    private static volatile String sLastTravelJson = "";
    private static volatile boolean sNaviConnected = false;
    private static volatile boolean sMusicConnected = false;

    // Bitmap compression cache (keyed by identity hash so progress ticks are nearly free)
    private static volatile int sLastArtHash = 0;
    private static volatile byte[] sLastArtBytes = null;
    private static volatile int sLastLogoHash = 0;
    private static volatile byte[] sLastLogoBytes = null;

    private static final Runnable sPushTask = new Runnable() {
        @Override
        public void run() {
            pushStateNow();
        }
    };

    private static final BroadcastReceiver sCmdReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !ACTION_DECK_CMD.equals(intent.getAction())) return;
            String cmd = intent.getStringExtra("cmd");
            if (cmd == null) return;
            Log.i(TAG, "Received deck cmd: " + cmd);
            handleCommand(cmd);
        }
    };

    private DeckBridge() {}

    public static synchronized void install(Application app) {
        if (sInstalled || app == null) return;
        sApp = app;
        sInstalled = true;
        try {
            IntentFilter f = new IntentFilter(ACTION_DECK_CMD);
            app.registerReceiver(sCmdReceiver, f);
            Log.i(TAG, "Registered command receiver for " + ACTION_DECK_CMD);
        } catch (Throwable t) {
            Log.e(TAG, "registerReceiver failed", t);
        }
        wrapPadLinkCallbacks();
        schedulePush(800L);
    }

    @SuppressWarnings("unchecked")
    private static void wrapPadLinkCallbacks() {
        try {
            Class<?> apiCls = Class.forName("com.flyme.pad.baselink.link.api.PadLinkApi");
            Field mapField = apiCls.getDeclaredField("callbackMap");
            mapField.setAccessible(true);
            Map<String, Object> cbMap = (Map<String, Object>) mapField.get(null);
            if (cbMap == null) {
                Log.w(TAG, "PadLinkApi.callbackMap is null");
                return;
            }
            Class<?> cbIface = Class.forName("com.flyme.pad.baselink.link.callback.LinkCallback");
            wrapEntry(cbMap, cbIface, UNITE_NAVI, true);
            wrapEntry(cbMap, cbIface, UNITE_MEDIA, false);
        } catch (Throwable t) {
            Log.e(TAG, "wrapPadLinkCallbacks failed", t);
        }
    }

    private static void wrapEntry(Map<String, Object> cbMap, Class<?> cbIface, final String key, final boolean isNavi) {
        final Object original = cbMap.get(key);
        if (original == null) {
            Log.w(TAG, "No original callback registered for " + key);
            return;
        }
        if (Proxy.isProxyClass(original.getClass())) {
            return;
        }
        Object proxy = Proxy.newProxyInstance(
                cbIface.getClassLoader(),
                new Class<?>[]{cbIface},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object p, Method method, Object[] args) throws Throwable {
                        String mName = method.getName();
                        if ("equals".equals(mName) && args != null && args.length == 1) {
                            return p == args[0] || original.equals(args[0]);
                        }
                        if ("hashCode".equals(mName)) {
                            return original.hashCode();
                        }
                        if ("toString".equals(mName)) {
                            return "DeckBridgeProxy(" + key + ")";
                        }
                        Object ret = null;
                        try {
                            ret = method.invoke(original, args);
                        } catch (java.lang.reflect.InvocationTargetException ite) {
                            throw ite.getTargetException();
                        }
                        try {
                            if ("onConnected".equals(mName)) {
                                if (isNavi) sNaviConnected = true; else sMusicConnected = true;
                                schedulePush(150L);
                            } else if ("onDisconnected".equals(mName)) {
                                if (isNavi) {
                                    sNaviConnected = false;
                                    sLastTravelJson = "";
                                } else {
                                    sMusicConnected = false;
                                }
                                schedulePush(150L);
                            } else if ("onDataReceived".equals(mName) && args != null && args.length >= 1 && args[0] != null) {
                                if (isNavi) {
                                    sNaviConnected = true;
                                    captureNaviModel(args[0]);
                                    schedulePush(120L);
                                } else {
                                    sMusicConnected = true;
                                    schedulePush(180L);
                                }
                            } else if ("onInitReady".equals(mName)) {
                                schedulePush(300L);
                            }
                        } catch (Throwable t) {
                            Log.w(TAG, "Proxy post-hook error for " + key + "." + mName, t);
                        }
                        return ret;
                    }
                });
        cbMap.put(key, proxy);
        Log.i(TAG, "Wrapped PadLinkApi callback for " + key);
    }

    private static void captureNaviModel(Object dataModel) {
        try {
            Method getType = dataModel.getClass().getMethod("getType");
            Method getJson = dataModel.getClass().getMethod("getJsonData");
            String type = (String) getType.invoke(dataModel);
            String json = (String) getJson.invoke(dataModel);
            if (type != null && json != null && type.toLowerCase().contains("travel")) {
                sLastTravelJson = json;
            }
        } catch (Throwable ignored) {}
    }

    public static void schedulePush(long delayMs) {
        sMain.removeCallbacks(sPushTask);
        sMain.postDelayed(sPushTask, delayMs);
    }

    private static void handleCommand(String cmd) {
        try {
            if ("sync".equals(cmd)) {
                CoPadDeckApp.ensureWidgetManagerInit(sApp);
                wrapPadLinkCallbacks();
                refreshControllers();
                pushStateNow();
                return;
            }
            if ("map_cast".equals(cmd)) {
                sendMapCast();
                return;
            }
            if ("music_prev".equals(cmd)) {
                sendMusicCtrl("CTRL_PREV");
                return;
            }
            if ("music_next".equals(cmd)) {
                sendMusicCtrl("CTRL_NEXT");
                return;
            }
            if ("music_play_pause".equals(cmd)) {
                sendMusicPlayPause();
                return;
            }
            if ("music_enter_app".equals(cmd)) {
                sendMusicEnterApp();
            }
        } catch (Throwable t) {
            Log.e(TAG, "handleCommand(" + cmd + ") failed", t);
        }
    }

    private static void refreshControllers() {
        try {
            Class<?> mgrCls = Class.forName("com.flyme.pad.ecowidget.PadWidgetManager");
            Object mgr = mgrCls.getField("INSTANCE").get(null);
            mgrCls.getMethod("updateMusicCard", Context.class).invoke(mgr, sApp);
            mgrCls.getMethod("updateNaviCard", Context.class).invoke(mgr, sApp);
        } catch (Throwable t) {
            Log.w(TAG, "refreshControllers err", t);
        }
    }

    private static void sendMapCast() {
        try {
            Class<?> evtCls = Class.forName("com.flyme.pad.ecowidget.navi.LinkEventType");
            String evtType = (String) evtCls.getField("LINK_EVENT_MAP_CAST").get(null);
            Class<?> apiCls = Class.forName("com.flyme.pad.baselink.link.api.PadLinkApi");
            Object api = apiCls.getField("INSTANCE").get(null);
            apiCls.getMethod("sendDataToAutoMap", String.class, String.class).invoke(api, evtType, "");
            Log.i(TAG, "Sent map cast event: " + evtType);
        } catch (Throwable t) {
            Log.e(TAG, "sendMapCast failed", t);
        }
    }

    private static void sendMusicCtrl(String methodDefField) {
        try {
            Object client = getMusicLinkClient();
            Object info = client != null ? callNoArg(client, "getWidgetPlaybackInfoBean") : null;
            Object state = client != null ? callNoArg(client, "getWidgetPlaybackStateBean") : null;
            String pkg = (String) (info != null ? callNoArg(info, "getPackageName") : (state != null ? callNoArg(state, "getPackageName") : null));
            Integer mediaType = (Integer) (info != null ? callNoArg(info, "getMediaType") : (state != null ? callNoArg(state, "getMediaType") : null));
            String methodStr = getMethodDef(methodDefField);
            sendMusicEventBean(methodStr, pkg, mediaType, null, null);
        } catch (Throwable t) {
            Log.e(TAG, "sendMusicCtrl(" + methodDefField + ") failed", t);
        }
    }

    private static void sendMusicPlayPause() {
        try {
            Object client = getMusicLinkClient();
            Object state = client != null ? callNoArg(client, "getWidgetPlaybackStateBean") : null;
            if (state == null) {
                sendMusicEnterApp();
                return;
            }
            int playState = getIntNoArg(state, "getPlaySate", -1);
            boolean isPlaying = (playState == getPlayStateValue("PLAYING") || playState == getPlayStateValue("BUFFERING"));
            String methodStr = getMethodDef(isPlaying ? "CTRL_PAUSE" : "CTRL_PLAY");
            String pkg = (String) callNoArg(state, "getPackageName");
            Integer mediaType = (Integer) callNoArg(state, "getMediaType");
            sendMusicEventBean(methodStr, pkg, mediaType, null, null);
        } catch (Throwable t) {
            Log.e(TAG, "sendMusicPlayPause failed", t);
        }
    }

    private static void sendMusicEnterApp() {
        try {
            Object client = getMusicLinkClient();
            Object info = client != null ? callNoArg(client, "getWidgetPlaybackInfoBean") : null;
            Object state = client != null ? callNoArg(client, "getWidgetPlaybackStateBean") : null;
            String methodStr = getMethodDef("ENTER_APP");
            if (info != null) {
                int prio = getIntNoArg(info, "getPriorityLevel", 0);
                if (prio == 2) {
                    sMain.post(new Runnable() {
                        @Override public void run() {
                            if (sApp != null) Toast.makeText(sApp, "请在前排屏打开应用", Toast.LENGTH_SHORT).show();
                        }
                    });
                    return;
                }
            }
            if (state == null) {
                sendMusicEventBean(methodStr, "", -1, null, null);
            } else {
                String pkg = (String) callNoArg(state, "getPackageName");
                Integer mediaType = (Integer) callNoArg(state, "getMediaType");
                byte[] enterBytes = (byte[]) callNoArg(state, "getEnterIntentBytes");
                sendMusicEventBean(methodStr, pkg, mediaType, Intent.class.getSimpleName(), enterBytes);
            }
        } catch (Throwable t) {
            Log.e(TAG, "sendMusicEnterApp failed", t);
        }
    }

    private static void sendMusicEventBean(String methodStr, String pkg, Integer mediaType, String extraName, byte[] extraBytes) throws Exception {
        Class<?> beanCls = Class.forName("com.flyme.auto.mediacontrol.bean.WidgetEventBean");
        Constructor<?> ctor = beanCls.getConstructor(String.class, String.class, Integer.class, String.class, byte[].class);
        Object bean = ctor.newInstance(methodStr, pkg, mediaType, extraName, extraBytes);
        Class<?> apiCls = Class.forName("com.flyme.pad.baselink.link.api.PadLinkApi");
        Object api = apiCls.getField("INSTANCE").get(null);
        apiCls.getMethod("sendDataToAutoMusic", String.class, String.class)
                .invoke(api, beanCls.getSimpleName(), bean.toString());
        Log.i(TAG, "Sent music event: " + methodStr + " pkg=" + pkg);
    }

    private static String getMethodDef(String field) throws Exception {
        Class<?> cls = Class.forName("com.flyme.auto.mediacontrol.MethodDef");
        return (String) cls.getField(field).get(null);
    }

    private static int getPlayStateValue(String enumName) {
        try {
            Class<?> cls = Class.forName("com.flyme.auto.mediacontrol.constant.PlayState");
            Object val = Enum.valueOf((Class<Enum>) cls, enumName);
            return ((Integer) cls.getMethod("getValue").invoke(val)).intValue();
        } catch (Throwable t) {
            return -999;
        }
    }

    private static int getErrorCodeValue(String enumName) {
        try {
            Class<?> cls = Class.forName("com.flyme.auto.mediacontrol.constant.ErrorCode");
            Object val = Enum.valueOf((Class<Enum>) cls, enumName);
            return ((Integer) cls.getMethod("getValue").invoke(val)).intValue();
        } catch (Throwable t) {
            return -999;
        }
    }

    private static Object getMusicLinkClient() {
        try {
            Class<?> cls = Class.forName("com.flyme.auto.mediacontrol.WidgetMusicLinkClient");
            return cls.getField("INSTANCE").get(null);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean hasConnectedCar() {
        try {
            Class<?> apiCls = Class.forName("com.flyme.pad.baselink.link.api.PadLinkApi");
            Object api = apiCls.getField("INSTANCE").get(null);
            List<?> list = (List<?>) apiCls.getMethod("getConnectedList").invoke(api);
            return list != null && !list.isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    private static void pushStateNow() {
        if (sApp == null) return;
        try {
            boolean linkAlive = hasConnectedCar();
            Intent out = new Intent(ACTION_ECO_STATE);
            out.setPackage(KEEPER_PKG);
            out.putExtra("eco_linked", linkAlive || sNaviConnected || sMusicConnected);

            // 1. Extract NaviWidgetController state
            fillNaviExtras(out, linkAlive);

            // 2. Extract WidgetMusicLinkClient state
            fillMusicExtras(out, linkAlive);

            sApp.sendBroadcast(out);
        } catch (Throwable t) {
            Log.e(TAG, "pushStateNow failed", t);
        }
    }

    private static void fillNaviExtras(Intent out, boolean linkAlive) {
        boolean guiding = false;
        String title = "地图导航";
        String subtitle = "";
        try {
            Class<?> mgrCls = Class.forName("com.flyme.pad.ecowidget.PadWidgetManager");
            Field fNavi = mgrCls.getDeclaredField("naviController");
            fNavi.setAccessible(true);
            Object ctrl = fNavi.get(null);
            if (ctrl != null) {
                Object guidance = getField(ctrl, "mGuidanceEventBean");
                Object location = getField(ctrl, "mLocationMsgBean");
                Object travel = getField(ctrl, "mTravelInfoBean");
                if (guidance != null) {
                    Boolean g = (Boolean) callNoArg(guidance, "isGuidance");
                    guiding = g != null && g.booleanValue();
                }
                if (guiding) {
                    String dest = (String) callPrivateNoArg(ctrl, "formatDestName");
                    String rem = (String) callPrivateNoArg(ctrl, "formatRemainTime");
                    if (dest != null && !dest.isEmpty()) title = dest;
                    if (rem != null) subtitle = rem;
                } else if (location != null) {
                    String city = (String) callPrivateNoArg(ctrl, "formatCityName");
                    String addr = (String) callNoArg(location, "getAddress");
                    if (city != null && !city.isEmpty()) title = city;
                    if (addr != null) subtitle = addr;
                }
                if (travel == null) {
                    sLastTravelJson = "";
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "fillNaviExtras err", t);
        }
        out.putExtra("navi_connected", linkAlive || sNaviConnected);
        out.putExtra("navi_guiding", guiding);
        out.putExtra("navi_title", title);
        out.putExtra("navi_subtitle", subtitle);
        out.putExtra("navi_travel_json", sLastTravelJson == null ? "" : sLastTravelJson);
    }

    private static void fillMusicExtras(Intent out, boolean linkAlive) {
        int mode = 0; // 0=initial, 1=normal, 2=error
        String title = "";
        String artist = "";
        String appName = "";
        String pkg = "";
        String artworkUrl = "";
        String errorMsg = "";
        boolean playing = false;
        long progress = 0;
        long duration = 0;
        byte[] artBytes = null;
        byte[] logoBytes = null;

        try {
            Object client = getMusicLinkClient();
            if (client != null) {
                Object info = callNoArg(client, "getWidgetPlaybackInfoBean");
                Object state = callNoArg(client, "getWidgetPlaybackStateBean");
                int playState = state != null ? getIntNoArg(state, "getPlaySate", -1) : -1;
                int errCode = state != null ? getIntNoArg(state, "getErrorCode", -1) : -1;
                int statePlaying = getPlayStateValue("PLAYING");
                int stateBuffering = getPlayStateValue("BUFFERING");
                int stateError = getPlayStateValue("ERROR");
                int stateNone = getPlayStateValue("NONE");
                int errInitial = getErrorCodeValue("INITIAL");

                if (info != null) {
                    title = safeStr(callNoArg(info, "getTitle"));
                    artist = safeStr(callNoArg(info, "getArtist"));
                    appName = safeStr(callNoArg(info, "getAppName"));
                    pkg = safeStr(callNoArg(info, "getPackageName"));
                    artworkUrl = safeStr(callNoArg(info, "getArtworkUrl"));
                    duration = getLongNoArg(info, "getTotalTimeMillis", 0L);
                    progress = getLongNoArg(info, "getInitialPlayProgress", 0L);
                    Bitmap artBmp = (Bitmap) callNoArg(info, "getArtworkBitmap");
                    Bitmap logoBmp = (Bitmap) callNoArg(info, "getAppIconBitmap");
                    artBytes = compressArtCached(artBmp);
                    logoBytes = compressLogoCached(logoBmp);
                }
                if (state != null) {
                    long cur = getLongNoArg(state, "getCurPlayProgress", -1L);
                    if (cur >= 0) progress = cur;
                    errorMsg = safeStr(callNoArg(state, "getErrorMsg"));
                    if (pkg.isEmpty()) pkg = safeStr(callNoArg(state, "getPackageName"));
                    playing = (playState == statePlaying || playState == stateBuffering);

                    if (playState == stateError) {
                        mode = 2;
                    } else if (playState == stateNone && errCode == errInitial) {
                        mode = 0;
                    } else if (info != null) {
                        String itemId = safeStr(callNoArg(info, "getItemId"));
                        if (itemId.isEmpty() || "NONE".equals(itemId)) {
                            mode = title.isEmpty() ? 0 : 1;
                        } else {
                            mode = 1;
                        }
                    } else {
                        mode = 0;
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "fillMusicExtras err", t);
        }

        out.putExtra("music_connected", linkAlive || sMusicConnected);
        out.putExtra("music_mode", mode);
        out.putExtra("music_title", title);
        out.putExtra("music_artist", artist);
        out.putExtra("music_app_name", appName);
        out.putExtra("music_pkg", pkg);
        out.putExtra("music_artwork_url", artworkUrl);
        out.putExtra("music_error_msg", errorMsg);
        out.putExtra("music_playing", playing);
        out.putExtra("music_progress", (int) Math.min(Integer.MAX_VALUE, Math.max(0L, progress)));
        out.putExtra("music_duration", (int) Math.min(Integer.MAX_VALUE, Math.max(0L, duration)));
        if (artBytes != null) out.putExtra("music_artwork_bytes", artBytes);
        if (logoBytes != null) out.putExtra("music_app_icon_bytes", logoBytes);
    }

    private static byte[] compressArtCached(Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return null;
        int id = System.identityHashCode(bmp);
        if (id == sLastArtHash && sLastArtBytes != null) return sLastArtBytes;
        byte[] res = encodeBitmap(bmp, 220, Bitmap.CompressFormat.JPEG, 85);
        sLastArtHash = id;
        sLastArtBytes = res;
        return res;
    }

    private static byte[] compressLogoCached(Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return null;
        int id = System.identityHashCode(bmp);
        if (id == sLastLogoHash && sLastLogoBytes != null) return sLastLogoBytes;
        byte[] res = encodeBitmap(bmp, 72, Bitmap.CompressFormat.PNG, 100);
        sLastLogoHash = id;
        sLastLogoBytes = res;
        return res;
    }

    private static byte[] encodeBitmap(Bitmap src, int maxDim, Bitmap.CompressFormat fmt, int quality) {
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            if (w <= 0 || h <= 0) return null;
            Bitmap scaled = src;
            if (w > maxDim || h > maxDim) {
                float ratio = Math.min((float) maxDim / w, (float) maxDim / h);
                scaled = Bitmap.createScaledBitmap(src, Math.max(1, Math.round(w * ratio)), Math.max(1, Math.round(h * ratio)), true);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            scaled.compress(fmt, quality, bos);
            if (scaled != src) scaled.recycle();
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object getField(Object obj, String name) {
        try {
            Field f = obj.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(obj);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object callNoArg(Object obj, String name) {
        try {
            return obj.getClass().getMethod(name).invoke(obj);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object callPrivateNoArg(Object obj, String name) {
        try {
            Method m = obj.getClass().getDeclaredMethod(name);
            m.setAccessible(true);
            return m.invoke(obj);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int getIntNoArg(Object obj, String name, int def) {
        Object v = callNoArg(obj, name);
        return (v instanceof Number) ? ((Number) v).intValue() : def;
    }

    private static long getLongNoArg(Object obj, String name, long def) {
        Object v = callNoArg(obj, name);
        return (v instanceof Number) ? ((Number) v).longValue() : def;
    }

    private static String safeStr(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}

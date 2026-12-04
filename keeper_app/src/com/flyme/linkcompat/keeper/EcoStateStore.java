package com.flyme.linkcompat.keeper;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live state cache for Co Pad Map (NaviWidget) & Car Music (MediaControl) cards,
 * synced in real time from com.meizu.flyme.launcher.DeckBridge.
 */
public final class EcoStateStore {
    private static final String TAG = "CoPadEcoStore";

    public static final String ACTION_ECO_STATE = "com.flyme.linkcompat.keeper.ACTION_ECO_STATE";
    public static final String ACTION_DECK_CMD = "com.meizu.flyme.launcher.ACTION_DECK_CMD";
    public static final String LAUNCHER_PKG = "com.meizu.flyme.launcher";

    private final Context mContext;
    private final Handler mBgHandler;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Runnable> mListeners = new CopyOnWriteArrayList<>();

    public volatile boolean ecoLinked = false;

    // Navigation card state
    public volatile boolean naviConnected = false;
    public volatile boolean naviGuiding = false;
    public volatile String naviTitle = "地图导航";
    public volatile String naviSubtitle = "";
    public volatile String naviTravelJson = "";
    public volatile Bitmap naviRoadBitmap = null;

    // Car Music card state
    public volatile boolean musicConnected = false;
    public volatile int musicMode = 0; // 0=initial, 1=normal, 2=error
    public volatile String musicTitle = "";
    public volatile String musicArtist = "";
    public volatile String musicAppName = "";
    public volatile String musicPkg = "";
    public volatile String musicArtworkUrl = "";
    public volatile String musicErrorMsg = "";
    public volatile boolean musicPlaying = false;
    public volatile int musicProgress = 0;
    public volatile int musicDuration = 0;
    public volatile Bitmap musicArtworkBmp = null;
    public volatile Bitmap musicAppLogoBmp = null;

    private volatile String mLastDownloadedUrl = "";
    private volatile String mLastTravelRendered = "";

    private final Runnable mNotifyTask = new Runnable() {
        @Override
        public void run() {
            CoPadWidgetUpdater.updateAll(mContext);
            for (Runnable r : mListeners) {
                try { r.run(); } catch (Throwable ignored) {}
            }
        }
    };

    public EcoStateStore(Context context, Handler bgHandler) {
        this.mContext = context.getApplicationContext();
        this.mBgHandler = bgHandler;
    }

    public void addListener(Runnable r) { mListeners.addIfAbsent(r); }
    public void removeListener(Runnable r) { mListeners.remove(r); }

    public void requestSync() {
        sendDeckCmd("sync");
    }

    public void sendDeckCmd(String cmd) {
        try {
            KeeperApp app = KeeperApp.get();
            if (app != null) {
                KeeperApp.ServiceEntry deck = app.entries().get("copad_deck");
                if (deck != null && !deck.connected) {
                    app.scheduleBind(deck, 0L);
                }
            }
            Intent i = new Intent(ACTION_DECK_CMD);
            i.setPackage(LAUNCHER_PKG);
            i.putExtra("cmd", cmd);
            mContext.sendBroadcast(i);
            Log.i(TAG, "Sent deck cmd=" + cmd);
        } catch (Throwable t) {
            Log.e(TAG, "sendDeckCmd(" + cmd + ") err", t);
        }
    }

    public void onEcoStateBroadcast(Intent intent) {
        if (intent == null) return;
        ecoLinked = intent.getBooleanExtra("eco_linked", false);

        naviConnected = intent.getBooleanExtra("navi_connected", false);
        naviGuiding = intent.getBooleanExtra("navi_guiding", false);
        String nt = intent.getStringExtra("navi_title");
        String ns = intent.getStringExtra("navi_subtitle");
        String tj = intent.getStringExtra("navi_travel_json");
        naviTitle = (nt != null && !nt.isEmpty()) ? nt : "地图导航";
        naviSubtitle = ns != null ? ns : "";
        naviTravelJson = tj != null ? tj : "";
        if (naviGuiding) {
            if (!naviTravelJson.equals(mLastTravelRendered) || naviRoadBitmap == null) {
                mLastTravelRendered = naviTravelJson;
                naviRoadBitmap = buildRoadConditionBitmap(naviTravelJson);
            }
        } else {
            naviRoadBitmap = null;
            mLastTravelRendered = "";
        }

        musicConnected = intent.getBooleanExtra("music_connected", false);
        musicMode = intent.getIntExtra("music_mode", 0);
        musicTitle = nonNull(intent.getStringExtra("music_title"));
        musicArtist = nonNull(intent.getStringExtra("music_artist"));
        musicAppName = nonNull(intent.getStringExtra("music_app_name"));
        musicPkg = nonNull(intent.getStringExtra("music_pkg"));
        String artUrl = nonNull(intent.getStringExtra("music_artwork_url"));
        musicErrorMsg = nonNull(intent.getStringExtra("music_error_msg"));
        musicPlaying = intent.getBooleanExtra("music_playing", false);
        musicProgress = intent.getIntExtra("music_progress", 0);
        musicDuration = intent.getIntExtra("music_duration", 0);

        byte[] artBytes = intent.getByteArrayExtra("music_artwork_bytes");
        if (artBytes != null && artBytes.length > 0) {
            Bitmap raw = BitmapFactory.decodeByteArray(artBytes, 0, artBytes.length);
            if (raw != null) {
                musicArtworkBmp = roundRectBitmap(raw, 24f);
                mLastDownloadedUrl = artUrl;
            }
        } else if (!artUrl.isEmpty() && artUrl.startsWith("http")) {
            if (!artUrl.equals(mLastDownloadedUrl) || musicArtworkBmp == null) {
                musicArtworkUrl = artUrl;
                downloadArtworkAsync(artUrl);
            }
        } else if (musicMode == 0) {
            musicArtworkBmp = null;
            mLastDownloadedUrl = "";
        }
        musicArtworkUrl = artUrl;

        byte[] logoBytes = intent.getByteArrayExtra("music_app_icon_bytes");
        if (logoBytes != null && logoBytes.length > 0) {
            Bitmap rawLogo = BitmapFactory.decodeByteArray(logoBytes, 0, logoBytes.length);
            if (rawLogo != null) {
                musicAppLogoBmp = circleBitmap(rawLogo);
            }
        } else if (musicMode == 0) {
            musicAppLogoBmp = null;
        }

        notifyChanged();
    }

    private void downloadArtworkAsync(final String urlStr) {
        mLastDownloadedUrl = urlStr;
        mBgHandler.post(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                try {
                    URL u = new URL(urlStr);
                    conn = (HttpURLConnection) u.openConnection();
                    conn.setConnectTimeout(4000);
                    conn.setReadTimeout(4000);
                    conn.setInstanceFollowRedirects(true);
                    if (conn.getResponseCode() == 200) {
                        try (InputStream is = conn.getInputStream()) {
                            Bitmap raw = BitmapFactory.decodeStream(is);
                            if (raw != null && urlStr.equals(musicArtworkUrl)) {
                                Bitmap scaled = Bitmap.createScaledBitmap(raw, 180, 180, true);
                                musicArtworkBmp = roundRectBitmap(scaled, 24f);
                                if (scaled != raw) scaled.recycle();
                                raw.recycle();
                                notifyChanged();
                            }
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Artwork download failed: " + t.getMessage());
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        });
    }

    private void notifyChanged() {
        mMainHandler.removeCallbacks(mNotifyTask);
        mMainHandler.postDelayed(mNotifyTask, 100L);
    }

    private static String nonNull(String s) { return s == null ? "" : s; }

    private static Bitmap roundRectBitmap(Bitmap src, float radiusPx) {
        int w = src.getWidth();
        int h = src.getHeight();
        int size = Math.min(w, h);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF rf = new RectF(0, 0, size, size);
        c.drawRoundRect(rf, radiusPx, radiusPx, p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        int left = (w - size) / 2;
        int top = (h - size) / 2;
        c.drawBitmap(src, new Rect(left, top, left + size, top + size), new Rect(0, 0, size, size), p);
        return out;
    }

    private static Bitmap circleBitmap(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int size = Math.min(w, h);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawCircle(size / 2f, size / 2f, size / 2f, p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        int left = (w - size) / 2;
        int top = (h - size) / 2;
        c.drawBitmap(src, new Rect(left, top, left + size, top + size), new Rect(0, 0, size, size), p);
        return out;
    }

    /**
     * Renders a crisp pill-shaped route traffic bar matching Co Pad's RoadConditionView.
     */
    private static Bitmap buildRoadConditionBitmap(String travelJson) {
        int width = 360;
        int height = 18;
        Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        List<int[]> segs = parseTrafficSegments(travelJson); // each [status, weight]
        Bitmap bar = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas bc = new Canvas(bar);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        if (segs.isEmpty()) {
            p.setColor(0xFF22C55E);
            bc.drawRect(0, 0, width, height, p);
        } else {
            long total = 0;
            for (int[] s : segs) total += Math.max(1, s[1]);
            float x = 0f;
            for (int[] s : segs) {
                float w = (float) Math.max(1, s[1]) / total * width;
                p.setColor(trafficColor(s[0]));
                bc.drawRect(x, 0, x + w + 0.5f, height, p);
                x += w;
            }
        }

        // Clip into pill shape
        Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawRoundRect(new RectF(0, 0, width, height), height / 2f, height / 2f, mask);
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        c.drawBitmap(bar, 0, 0, mask);
        bar.recycle();
        return out;
    }

    private static List<int[]> parseTrafficSegments(String json) {
        List<int[]> res = new ArrayList<>();
        if (json == null || json.isEmpty()) return res;
        try {
            JSONObject obj = new JSONObject(json);
            String[] arrayKeys = {"tmcList", "tmcInfoList", "trafficList", "roadConditionList", "lightBarItems", "items", "segments"};
            JSONArray arr = null;
            for (String k : arrayKeys) {
                arr = obj.optJSONArray(k);
                if (arr != null && arr.length() > 0) break;
            }
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject it = arr.optJSONObject(i);
                    if (it == null) continue;
                    int status = it.optInt("status", it.optInt("trafficStatus", it.optInt("color", 1)));
                    int weight = it.optInt("distance", it.optInt("length", it.optInt("percent", 10)));
                    res.add(new int[]{status, Math.max(1, weight)});
                }
            }
        } catch (Throwable ignored) {}
        return res;
    }

    private static int trafficColor(int status) {
        // Standard Amap/Flyme Auto TMC codes: 1=smooth(green), 2=slow(yellow), 3=jam(red), 4=severe(dark red), 0/5=unknown/blue
        switch (status) {
            case 2: return 0xFFF59E0B;
            case 3: return 0xFFEF4444;
            case 4: return 0xFF991B1B;
            case 0: return 0xFF38BDF8;
            default: return 0xFF22C55E;
        }
    }
}

package com.flyme.linkcompat.keeper;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

/**
 * Shared builder & dispatcher for all 5 official-style Co Pad MIUI home-screen AppWidgets:
 * 1. CoPadNaviWidgetProvider (Map / Navigation, default 2x2)
 * 2. CoPadMusicWidgetProvider (Car Media Player, default 2x2)
 * 3. CoPadHvacWidgetProvider (Climate / Temperature, default 2x2)
 * 4. CoPadSeatWidgetProvider (Seat Vent / Heat / Massage, default 2x2)
 * 5. CoPadDeckBarWidgetProvider (4-in-1 panoramic bar: 1x4 row at 4x1/6x1, auto-switches to 2x2 grid at 4x2/4x3)
 */
public final class CoPadWidgetUpdater {
    public static final String ACTION_COPAD_WIDGET = "com.flyme.linkcompat.keeper.COPAD_WIDGET_ACTION";
    public static final String EXTRA_CMD = "cmd";

    private CoPadWidgetUpdater() {}

    public static void updateAll(Context ctx) {
        if (ctx == null) return;
        CarControlWidgetProvider.updateAllWidgets(ctx);
        updateProvider(ctx, CoPadNaviWidgetProvider.class);
        updateProvider(ctx, CoPadMusicWidgetProvider.class);
        updateProvider(ctx, CoPadHvacWidgetProvider.class);
        updateProvider(ctx, CoPadSeatWidgetProvider.class);
        updateProvider(ctx, CoPadDeckBarWidgetProvider.class);
    }

    public static void updateSingleProvider(Context ctx, Class<?> providerCls, int[] ids) {
        if (ctx == null || ids == null || ids.length == 0) return;
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        for (int id : ids) {
            Bundle opts = null;
            try { opts = mgr.getAppWidgetOptions(id); } catch (Throwable ignored) {}
            updateSingleWidget(ctx, providerCls, id, opts);
        }
    }

    public static void updateSingleWidget(Context ctx, Class<?> providerCls, int id, Bundle opts) {
        if (ctx == null) return;
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        if (opts == null) {
            try { opts = mgr.getAppWidgetOptions(id); } catch (Throwable ignored) {}
        }
        int[] wh = resolveSizeDp(ctx, opts);
        int w = wh[0];
        int h = wh[1];
        boolean standaloneCompact = (w > 0 && w < 185) || (h > 0 && h < 185);

        RemoteViews rv;
        if (providerCls == CoPadNaviWidgetProvider.class) {
            rv = buildNaviViews(ctx, standaloneCompact);
        } else if (providerCls == CoPadMusicWidgetProvider.class) {
            rv = buildMusicViews(ctx, standaloneCompact);
        } else if (providerCls == CoPadHvacWidgetProvider.class) {
            rv = buildHvacViews(ctx, standaloneCompact);
        } else if (providerCls == CoPadSeatWidgetProvider.class) {
            rv = buildSeatViews(ctx, standaloneCompact);
        } else {
            rv = buildDeckBarViews(ctx, w, h);
        }
        try {
            mgr.updateAppWidget(id, rv);
        } catch (Throwable ignored) {}
    }

    private static void updateProvider(Context ctx, Class<?> providerCls) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            ComponentName cn = new ComponentName(ctx, providerCls);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids == null || ids.length == 0) return;
            updateSingleProvider(ctx, providerCls, ids);
        } catch (Throwable ignored) {}
    }

    private static int[] resolveSizeDp(Context ctx, Bundle opts) {
        if (opts == null) return new int[] { 0, 0 };
        boolean landscape = ctx.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int minW = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        int maxW = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0);
        int minH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
        int maxH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        int w = landscape ? (maxW > 0 ? maxW : minW) : (minW > 0 ? minW : maxW);
        int h = landscape ? (minH > 0 ? minH : maxH) : (maxH > 0 ? maxH : minH);
        return new int[] { w, h };
    }

    private static boolean isNightMode(Context ctx) {
        int mask = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mask == Configuration.UI_MODE_NIGHT_YES;
    }

    public static void handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return;
        KeeperApp app = KeeperApp.get();
        NannyClient nc = app != null ? app.nanny() : null;
        EcoStateStore eco = app != null ? app.eco() : null;

        switch (cmd) {
            case "map_cast":
                if (eco != null) eco.sendDeckCmd("map_cast");
                break;
            case "music_prev":
                if (eco != null) eco.sendDeckCmd("music_prev");
                break;
            case "music_next":
                if (eco != null) eco.sendDeckCmd("music_next");
                break;
            case "music_play_pause":
                if (eco != null) eco.sendDeckCmd("music_play_pause");
                break;
            case "music_enter_app":
                if (eco != null) eco.sendDeckCmd("music_enter_app");
                break;
            case "hvac_toggle":
                if (nc != null) nc.toggleActiveHvac();
                break;
            case "hvac_lower":
                if (nc != null) nc.stepActiveTemp(-0.5f);
                break;
            case "hvac_rise":
                if (nc != null) nc.stepActiveTemp(0.5f);
                break;
            case "seat_vent":
                if (nc != null) nc.cycleActiveVent();
                break;
            case "seat_heat":
                if (nc != null) nc.cycleActiveHeat();
                break;
            case "seat_massage":
                if (nc != null) nc.cycleActiveMassage();
                break;
            case "sync":
                if (nc != null) nc.bindNow();
                if (eco != null) eco.requestSync();
                break;
        }
        updateAll(ctx);
    }

    private static PendingIntent cmdPending(Context ctx, String cmd, int reqCode) {
        Intent i = new Intent(ctx, CoPadNaviWidgetProvider.class);
        i.setAction(ACTION_COPAD_WIDGET);
        i.putExtra(EXTRA_CMD, cmd);
        return PendingIntent.getBroadcast(
                ctx, reqCode, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent openCarControlPending(Context ctx, int controlType, int reqCode) {
        KeeperApp app = KeeperApp.get();
        NannyClient nc = app != null ? app.nanny() : null;
        Intent target;
        if (nc != null && nc.linked) {
            target = new Intent("com.flyme.octonanny.intent.action.CAR_CONTROL");
            target.putExtra("car_control_type", controlType);
        } else {
            target = new Intent(ctx, CarControlLauncherActivity.class);
        }
        target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(
                ctx, reqCode, target, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * Adaptive 4-in-1 container:
     * - Wide horizontal bar (e.g. 4x1 = 528x130dp, ratio ~4.06): 1 row x 4 square cards.
     * - Taller/square widget (e.g. 4x2 = 528x261dp ratio 2.02, 4x3 = 528x392dp ratio 1.35):
     *   automatically switches to 2 rows x 2 columns so cards NEVER become skinny tall strips.
     */
    public static RemoteViews buildDeckBarViews(Context ctx, int wDp, int hDp) {
        boolean useGrid = !(wDp > 0 && hDp > 0 && (((float) wDp / (float) hDp) >= 2.8f));
        boolean compactCard;
        if (useGrid) {
            int cellW = wDp > 0 ? (wDp / 2) : 264;
            int cellH = hDp > 0 ? (hDp / 2) : 130;
            compactCard = (cellW < 175) || (cellH < 175);
        } else {
            int cellW = wDp / 4;
            int cellH = hDp;
            compactCard = (cellW < 175) || (cellH < 175);
        }

        RemoteViews bar = new RemoteViews(ctx.getPackageName(),
                useGrid ? R.layout.widget_copad_deck_grid : R.layout.widget_copad_deck_bar);
        bar.removeAllViews(R.id.bar_slot_music);
        bar.addView(R.id.bar_slot_music, buildMusicViews(ctx, compactCard));
        bar.removeAllViews(R.id.bar_slot_navi);
        bar.addView(R.id.bar_slot_navi, buildNaviViews(ctx, compactCard));
        bar.removeAllViews(R.id.bar_slot_seat);
        bar.addView(R.id.bar_slot_seat, buildSeatViews(ctx, compactCard));
        bar.removeAllViews(R.id.bar_slot_hvac);
        bar.addView(R.id.bar_slot_hvac, buildHvacViews(ctx, compactCard));
        return bar;
    }

    public static RemoteViews buildNaviViews(Context ctx, boolean compact) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(),
                compact ? R.layout.widget_copad_navi_compact : R.layout.widget_copad_navi);
        KeeperApp app = KeeperApp.get();
        EcoStateStore eco = app != null ? app.eco() : null;
        boolean night = isNightMode(ctx);

        boolean guiding = eco != null && eco.naviGuiding;
        String title = (eco != null && eco.naviTitle != null && !eco.naviTitle.isEmpty()) ? eco.naviTitle : "地图导航";
        String sub = (eco != null && eco.naviSubtitle != null) ? eco.naviSubtitle : "";

        rv.setImageViewResource(R.id.iv_navi_bg,
                guiding ? R.drawable.copad_navi_guide_bg
                        : (compact ? R.drawable.copad_navi_bg_wide : R.drawable.copad_navi_bg));
        rv.setTextViewText(R.id.tv_navi_title, title);
        rv.setTextViewText(R.id.tv_navi_subtitle, sub);
        rv.setTextColor(R.id.tv_navi_title, night ? 0xFFFFFFFF : 0xFF1F2937);
        rv.setTextColor(R.id.tv_navi_subtitle, night ? 0xCCFFFFFF : 0x991F2937);

        Bitmap road = eco != null ? eco.naviRoadBitmap : null;
        if (guiding && road != null) {
            rv.setViewVisibility(R.id.iv_navi_road, View.VISIBLE);
            rv.setImageViewBitmap(R.id.iv_navi_road, road);
        } else {
            rv.setViewVisibility(R.id.iv_navi_road, View.GONE);
        }

        rv.setOnClickPendingIntent(R.id.navi_card_root, cmdPending(ctx, "map_cast", 201));
        return rv;
    }

    public static RemoteViews buildMusicViews(Context ctx, boolean compact) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(),
                compact ? R.layout.widget_copad_music_compact : R.layout.widget_copad_music);
        KeeperApp app = KeeperApp.get();
        EcoStateStore eco = app != null ? app.eco() : null;

        int mode = eco != null ? eco.musicMode : 0;
        if (mode == 1) {
            rv.setImageViewResource(R.id.iv_music_bg, R.drawable.copad_music_bg_main);
            rv.setViewVisibility(R.id.music_initial_group, View.GONE);
            rv.setViewVisibility(R.id.music_normal_group, View.VISIBLE);

            String title = (eco.musicTitle != null && !eco.musicTitle.isEmpty()) ? eco.musicTitle : "未知歌曲";
            String artist = (eco.musicArtist != null && !eco.musicArtist.isEmpty()) ? eco.musicArtist
                    : (eco.musicAppName != null && !eco.musicAppName.isEmpty() ? eco.musicAppName : "车机媒体");
            rv.setTextViewText(R.id.tv_music_title, title);
            rv.setTextViewText(R.id.tv_music_artist, artist);

            if (eco.musicArtworkBmp != null) {
                rv.setImageViewBitmap(R.id.iv_music_artwork, eco.musicArtworkBmp);
            } else {
                rv.setImageViewResource(R.id.iv_music_artwork, R.drawable.copad_ic_music_note);
            }
            if (eco.musicAppLogoBmp != null) {
                rv.setViewVisibility(R.id.iv_music_app_logo, View.VISIBLE);
                rv.setImageViewBitmap(R.id.iv_music_app_logo, eco.musicAppLogoBmp);
            } else {
                rv.setViewVisibility(R.id.iv_music_app_logo, View.GONE);
            }

            if (eco.musicDuration > 0) {
                rv.setViewVisibility(R.id.pb_music_progress, View.VISIBLE);
                rv.setProgressBar(R.id.pb_music_progress, eco.musicDuration, eco.musicProgress, false);
            } else {
                rv.setViewVisibility(R.id.pb_music_progress, View.INVISIBLE);
            }

            rv.setImageViewResource(R.id.btn_music_play,
                    eco.musicPlaying ? R.drawable.copad_ic_pause : R.drawable.copad_ic_play);

            rv.setOnClickPendingIntent(R.id.music_header_click, cmdPending(ctx, "music_enter_app", 210));
            rv.setOnClickPendingIntent(R.id.btn_music_prev, cmdPending(ctx, "music_prev", 211));
            rv.setOnClickPendingIntent(R.id.btn_music_play, cmdPending(ctx, "music_play_pause", 212));
            rv.setOnClickPendingIntent(R.id.btn_music_next, cmdPending(ctx, "music_next", 213));
        } else {
            rv.setImageViewResource(R.id.iv_music_bg,
                    compact ? R.drawable.copad_music_bg_initial_wide : R.drawable.copad_music_bg_initial);
            rv.setViewVisibility(R.id.music_normal_group, View.GONE);
            rv.setViewVisibility(R.id.music_initial_group, View.VISIBLE);
            if (mode == 2 && eco != null && eco.musicErrorMsg != null && !eco.musicErrorMsg.isEmpty()) {
                rv.setTextViewText(R.id.tv_music_init_title, eco.musicErrorMsg);
                rv.setTextViewText(R.id.tv_music_init_sub, "点击进入车机媒体");
            } else {
                rv.setTextViewText(R.id.tv_music_init_title, "一起开启音乐之旅");
                rv.setTextViewText(R.id.tv_music_init_sub, "");
            }
            rv.setOnClickPendingIntent(R.id.music_initial_group, cmdPending(ctx, "music_enter_app", 214));
            rv.setOnClickPendingIntent(R.id.music_card_root, cmdPending(ctx, "music_enter_app", 214));
        }
        return rv;
    }

    public static RemoteViews buildHvacViews(Context ctx, boolean compact) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(),
                compact ? R.layout.widget_copad_hvac_compact : R.layout.widget_copad_hvac);
        KeeperApp app = KeeperApp.get();
        NannyClient nc = app != null ? app.nanny() : null;

        boolean linked = nc != null && nc.linked;
        boolean airOn = nc == null || !linked || nc.activeHvacOn();
        boolean natureOn = nc != null && nc.hvacNatureOpen;
        int natureMode = nc != null ? nc.hvacNatureMode : 1;
        float temp = (nc != null && nc.hasTempFL) ? nc.activeAirTemp() : 23.5f;

        String title;
        if (natureOn && natureMode == 1001) {
            title = "正在极速降温";
        } else if (natureOn && natureMode == 1002) {
            title = "正在极速升温";
        } else if (nc != null && nc.hvacBackSupported && (nc.padPosition == 0 || nc.padPosition == 1)) {
            title = "后排空调";
        } else if (nc != null && nc.hvacBackSupported && nc.padPosition == 2) {
            title = "前排空调";
        } else {
            title = "空调";
        }

        int bgRes;
        boolean darkText = false;
        if (natureOn) {
            darkText = true;
            if (natureMode == 2) {
                bgRes = airOn ? R.drawable.copad_air_nature_2_on : R.drawable.copad_air_nature_2_off;
            } else if (natureMode == 3) {
                bgRes = airOn ? R.drawable.copad_air_nature_3_on : R.drawable.copad_air_nature_3_off;
            } else if (natureMode == 4 || natureMode == 1002) {
                bgRes = airOn ? R.drawable.copad_air_nature_4_on : R.drawable.copad_air_nature_4_off;
            } else {
                bgRes = airOn ? R.drawable.copad_air_nature_1_on : R.drawable.copad_air_nature_1_off;
            }
        } else {
            bgRes = airOn ? R.drawable.copad_air_on : R.drawable.copad_air_off;
        }
        rv.setImageViewResource(R.id.iv_hvac_bg, bgRes);

        int mainColor = darkText ? (airOn ? 0xFF1F2937 : 0x661F2937) : (airOn ? 0xFFFFFFFF : 0x66FFFFFF);
        int titleColor = darkText ? 0xFF1F2937 : 0xFFFFFFFF;
        rv.setTextViewText(R.id.tv_hvac_title, title);
        rv.setTextColor(R.id.tv_hvac_title, titleColor);
        rv.setTextViewText(R.id.tv_hvac_state, linked ? (airOn ? "已开" : "关") : "");
        rv.setTextColor(R.id.tv_hvac_state, darkText ? 0xAA1F2937 : 0xCCFFFFFF);

        rv.setImageViewResource(R.id.btn_hvac_lower,
                darkText ? R.drawable.copad_air_lower_dark : R.drawable.copad_air_lower_light);
        rv.setImageViewResource(R.id.btn_hvac_rise,
                darkText ? R.drawable.copad_air_rise_dark : R.drawable.copad_air_rise_light);

        int intPart = (int) temp;
        int fracPart = Math.abs(Math.round((temp - intPart) * 10.0f));
        rv.setTextViewText(R.id.tv_hvac_temp_int, String.valueOf(intPart));
        rv.setTextViewText(R.id.tv_hvac_temp_frac, "." + fracPart + "°");
        rv.setTextColor(R.id.tv_hvac_temp_int, mainColor);
        rv.setTextColor(R.id.tv_hvac_temp_frac, mainColor);

        rv.setOnClickPendingIntent(R.id.hvac_header_click, openCarControlPending(ctx, 0, 220));
        rv.setOnClickPendingIntent(R.id.btn_hvac_toggle, cmdPending(ctx, "hvac_toggle", 221));
        rv.setOnClickPendingIntent(R.id.btn_hvac_lower, cmdPending(ctx, "hvac_lower", 222));
        rv.setOnClickPendingIntent(R.id.btn_hvac_rise, cmdPending(ctx, "hvac_rise", 223));
        return rv;
    }

    public static RemoteViews buildSeatViews(Context ctx, boolean compact) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(),
                compact ? R.layout.widget_copad_seat_compact : R.layout.widget_copad_seat);
        KeeperApp app = KeeperApp.get();
        NannyClient nc = app != null ? app.nanny() : null;
        boolean night = isNightMode(ctx);

        String title = nc != null ? nc.activeSeatLabel() : "副驾座椅";
        int vent = nc != null ? nc.activeVent() : 0;
        int heat = nc != null ? nc.activeHeat() : 0;
        int massage = nc != null ? nc.activeMassage() : 0;

        rv.setTextViewText(R.id.tv_seat_title, title);
        rv.setTextColor(R.id.tv_seat_title, night ? 0xFFFFFFFF : 0xFF1F2937);

        rv.setImageViewResource(R.id.btn_seat_vent, fanIcon(vent));
        rv.setImageViewResource(R.id.btn_seat_heat, warmIcon(heat));
        rv.setImageViewResource(R.id.btn_seat_massage, massageIcon(massage));

        rv.setOnClickPendingIntent(R.id.seat_header_click, openCarControlPending(ctx, 1, 230));
        rv.setOnClickPendingIntent(R.id.btn_seat_vent, cmdPending(ctx, "seat_vent", 231));
        rv.setOnClickPendingIntent(R.id.btn_seat_heat, cmdPending(ctx, "seat_heat", 232));
        rv.setOnClickPendingIntent(R.id.btn_seat_massage, cmdPending(ctx, "seat_massage", 233));
        return rv;
    }

    private static int fanIcon(int lv) {
        if (lv == 1) return R.drawable.copad_fan_1;
        if (lv == 2) return R.drawable.copad_fan_2;
        if (lv == 3) return R.drawable.copad_fan_3;
        if (lv == 4) return R.drawable.copad_fan_4;
        return R.drawable.copad_fan_0;
    }

    private static int warmIcon(int lv) {
        if (lv == 1) return R.drawable.copad_warm_1;
        if (lv == 2) return R.drawable.copad_warm_2;
        if (lv == 3) return R.drawable.copad_warm_3;
        if (lv == 4) return R.drawable.copad_warm_4;
        return R.drawable.copad_warm_0;
    }

    private static int massageIcon(int lv) {
        if (lv == 1) return R.drawable.copad_massage_1;
        if (lv == 2) return R.drawable.copad_massage_2;
        if (lv == 3) return R.drawable.copad_massage_3;
        return R.drawable.copad_massage_0;
    }
}

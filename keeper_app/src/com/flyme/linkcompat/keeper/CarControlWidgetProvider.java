package com.flyme.linkcompat.keeper;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import java.util.Locale;

public class CarControlWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_WIDGET = "com.flyme.linkcompat.keeper.WIDGET_ACTION";
    public static final String EXTRA_CMD = "cmd";

    @Override
    public void onUpdate(Context context, AppWidgetManager mgr, int[] appWidgetIds) {
        KeeperApp app = KeeperApp.get();
        if (app != null && app.nanny() != null) {
            app.nanny().bindNow();
        }
        for (int id : appWidgetIds) {
            mgr.updateAppWidget(id, buildViews(context));
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null || !ACTION_WIDGET.equals(intent.getAction())) return;
        String cmd = intent.getStringExtra(EXTRA_CMD);
        if (cmd == null) return;
        KeeperApp app = KeeperApp.get();
        NannyClient nc = app != null ? app.nanny() : null;
        if (nc != null) {
            switch (cmd) {
                case "hvac": nc.toggleHvac(); break;
                case "temp_down": nc.stepTemp(-0.5f); break;
                case "temp_up": nc.stepTemp(0.5f); break;
                case "ambient": nc.toggleAmbient(); break;
                case "heat_bl": nc.cycleHeatBL(); break;
                case "heat_br": nc.cycleHeatBR(); break;
                case "vent_bl": nc.cycleVentBL(); break;
                case "vent_br": nc.cycleVentBR(); break;
                case "audio": nc.toggleAudioCast(); break;
                case "refresh": nc.bindNow(); break;
            }
        }
        updateAllWidgets(context);
    }

    public static void updateAllWidgets(Context context) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(context);
            ComponentName cn = new ComponentName(context, CarControlWidgetProvider.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids == null || ids.length == 0) return;
            RemoteViews rv = buildViews(context);
            for (int id : ids) {
                mgr.updateAppWidget(id, rv);
            }
        } catch (Throwable ignored) {}
    }

    private static PendingIntent cmdPending(Context ctx, String cmd, int reqCode) {
        Intent i = new Intent(ctx, CarControlWidgetProvider.class);
        i.setAction(ACTION_WIDGET);
        i.putExtra(EXTRA_CMD, cmd);
        return PendingIntent.getBroadcast(
                ctx, reqCode, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent activityPending(Context ctx, Intent target, int reqCode) {
        target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(
                ctx, reqCode, target, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static String levelText(String label, int level) {
        return level <= 0 ? (label + "\n关") : (label + "\n" + level + "档");
    }

    private static RemoteViews buildViews(Context ctx) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_car_control);
        KeeperApp app = KeeperApp.get();
        NannyClient nc = app != null ? app.nanny() : null;

        boolean linked = nc != null && nc.linked;
        String name = (nc != null && nc.carName != null && !nc.carName.isEmpty()) ? nc.carName : "领克车辆";
        rv.setTextViewText(R.id.tv_car_title, linked ? ("● " + name + " · 已连接") : "○ 领克车控 · 点击刷新");
        rv.setTextColor(R.id.tv_car_title, linked ? 0xFF38BDF8 : 0xFF94A3B8);
        rv.setOnClickPendingIntent(R.id.tv_car_title, cmdPending(ctx, "refresh", 100));

        // Open Co Pad Card Deck (Map + Car Music + HVAC + Seats)
        Intent deckIntent = new Intent();
        deckIntent.setComponent(new ComponentName("com.meizu.flyme.launcher", "com.meizu.flyme.launcher.CoPadDeckActivity"));
        rv.setOnClickPendingIntent(R.id.btn_open_deck, activityPending(ctx, deckIntent, 112));

        // Open native Co Pad CarControlActivity
        Intent fullIntent = new Intent("com.flyme.octonanny.intent.action.CAR_CONTROL");
        rv.setOnClickPendingIntent(R.id.btn_open_full, activityPending(ctx, fullIntent, 101));

        // Open Rear-Seat Care PermissionManageActivity
        Intent permIntent = new Intent();
        permIntent.setComponent(new ComponentName("com.flyme.octonanny", "com.flyme.octonanny.regulatory.PermissionManageActivity"));
        rv.setOnClickPendingIntent(R.id.btn_open_perm, activityPending(ctx, permIntent, 102));

        // HVAC toggle
        boolean hvacOn = nc != null && nc.hvacOn;
        rv.setTextViewText(R.id.btn_hvac, hvacOn ? "空调 已开" : "空调 关");
        rv.setInt(R.id.btn_hvac, "setBackgroundResource", hvacOn ? R.drawable.bg_pill_on : R.drawable.bg_pill_off);
        rv.setOnClickPendingIntent(R.id.btn_hvac, cmdPending(ctx, "hvac", 103));

        // Temperature display & +/-
        float t = (nc != null) ? nc.tempFL : 24.0f;
        rv.setTextViewText(R.id.tv_temp, String.format(Locale.US, "%.1f°C", t));
        rv.setOnClickPendingIntent(R.id.btn_temp_down, cmdPending(ctx, "temp_down", 104));
        rv.setOnClickPendingIntent(R.id.btn_temp_up, cmdPending(ctx, "temp_up", 105));

        // Ambient light
        boolean ambOn = nc != null && nc.ambientOn;
        rv.setTextViewText(R.id.btn_ambient, ambOn ? "氛围灯 开" : "氛围灯 关");
        rv.setInt(R.id.btn_ambient, "setBackgroundResource", ambOn ? R.drawable.bg_pill_on : R.drawable.bg_pill_off);
        rv.setOnClickPendingIntent(R.id.btn_ambient, cmdPending(ctx, "ambient", 106));

        // Rear seat heating / ventilation / audio cast
        int hbl = nc != null ? nc.heatBL : 0;
        int hbr = nc != null ? nc.heatBR : 0;
        int vbl = nc != null ? nc.ventBL : 0;
        int vbr = nc != null ? nc.ventBR : 0;
        boolean audio = nc != null && nc.audioCast;

        rv.setTextViewText(R.id.btn_heat_bl, levelText("后左加热", hbl));
        rv.setInt(R.id.btn_heat_bl, "setBackgroundResource", hbl > 0 ? R.drawable.bg_pill_warm : R.drawable.bg_pill_off);
        rv.setOnClickPendingIntent(R.id.btn_heat_bl, cmdPending(ctx, "heat_bl", 107));

        rv.setTextViewText(R.id.btn_heat_br, levelText("后右加热", hbr));
        rv.setInt(R.id.btn_heat_br, "setBackgroundResource", hbr > 0 ? R.drawable.bg_pill_warm : R.drawable.bg_pill_off);
        rv.setOnClickPendingIntent(R.id.btn_heat_br, cmdPending(ctx, "heat_br", 108));

        rv.setTextViewText(R.id.btn_vent_bl, levelText("后左通风", vbl));
        rv.setInt(R.id.btn_vent_bl, "setBackgroundResource", vbl > 0 ? R.drawable.bg_pill_on : R.drawable.bg_pill_off);
        rv.setOnClickPendingIntent(R.id.btn_vent_bl, cmdPending(ctx, "vent_bl", 109));

        rv.setTextViewText(R.id.btn_vent_br, levelText("后右通风", vbr));
        rv.setInt(R.id.btn_vent_br, "setBackgroundResource", vbr > 0 ? R.drawable.bg_pill_on : R.drawable.bg_pill_off);
        rv.setOnClickPendingIntent(R.id.btn_vent_br, cmdPending(ctx, "vent_br", 110));

        rv.setTextViewText(R.id.btn_audio, audio ? "声音\n车机" : "声音\n平板");
        rv.setInt(R.id.btn_audio, "setBackgroundResource", audio ? R.drawable.bg_pill_on : R.drawable.bg_pill_off);
        rv.setOnClickPendingIntent(R.id.btn_audio, cmdPending(ctx, "audio", 111));

        return rv;
    }
}

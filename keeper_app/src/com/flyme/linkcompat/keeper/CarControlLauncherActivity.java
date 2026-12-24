package com.flyme.linkcompat.keeper;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;

public class CarControlLauncherActivity extends Activity {
    private static final String ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";

    private TextView tvStatus, tvTemp, tvWind, tvCarVol, tvPadVol, btnPadMute;
    private TextView btnHvac, btnHvacBack, btnHvacAuto, btnHvacSync, btnAmbient, btnReading, btnAudio;
    private TextView btnHeatFR, btnVentFR, btnMassageFR;
    private TextView btnHeatBL, btnVentBL, btnMassageBL;
    private TextView btnHeatBR, btnVentBR, btnMassageBR;
    private AudioManager mAudioManager;
    private int mSavedPadVolBeforeMute = -1;
    private boolean mVolReceiverRegistered = false;
    private final Runnable mRefresh = this::refreshUi;
    private final BroadcastReceiver mVolReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshPadVolumeUi();
        }
    };

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private GradientDrawable roundBg(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private TextView makeBtn(String text, int fill, int stroke, int textSizeSp, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(12), dp(13), dp(12), dp(13));
        tv.setBackground(roundBg(fill, stroke, 14));
        tv.setOnClickListener(click);
        return tv;
    }

    private LinearLayout makeCard(LinearLayout parent, String sectionTitle) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundBg(0xFF141B29, 0xFF28354D, 20));
        card.setPadding(dp(18), dp(16), dp(18), dp(18));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(0, dp(14), 0, 0);
        parent.addView(card, cardLp);

        TextView sec = new TextView(this);
        sec.setText(sectionTitle);
        sec.setTextColor(0xFFCBD5E1);
        sec.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sec.setPadding(dp(4), 0, 0, dp(10));
        card.addView(sec);
        return card;
    }

    private LinearLayout.LayoutParams equalLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mAudioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        getWindow().setStatusBarColor(0xFF0B0F17);
        getWindow().setNavigationBarColor(0xFF0B0F17);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0B0F17);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(24), dp(22), dp(28));
        scroll.addView(root);

        // Header
        TextView title = new TextView(this);
        title.setText("领克车控 · Co Pad 完整生态总控");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 23);
        root.addView(title);

        tvStatus = new TextView(this);
        tvStatus.setTextColor(0xFF38BDF8);
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvStatus.setPadding(0, dp(6), 0, dp(16));
        root.addView(tvStatus);

        // Primary feature launchers
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);

        topRow.addView(makeBtn("Co Pad 卡片桌面\n地图 / 音乐 / 空调 / 座椅", 0xFF0369A1, 0xFF38BDF8, 14, v -> {
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName("com.meizu.flyme.launcher", "com.meizu.flyme.launcher.CoPadDeckActivity"));
                startActivity(i);
            } catch (Throwable t) {
                Toast.makeText(this, "打开失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }), equalLp());

        topRow.addView(makeBtn("3D 完整控车\n原厂 OctoNanny 视图", 0xFF1D4ED8, 0xFF60A5FA, 14, v -> {
            NannyClient c = nc();
            if (c == null || !c.linked) {
                Toast.makeText(this, "需先连接领克车机，连上后自动进入 3D 车控", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                startActivity(new Intent("com.flyme.octonanny.intent.action.CAR_CONTROL"));
            } catch (Throwable t) {
                Toast.makeText(this, "打开失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }), equalLp());

        topRow.addView(makeBtn("FlymeLink 互联\n车辆连接 / 流转管理", 0xFF0F766E, 0xFF2DD4BF, 14, v -> {
            try {
                Intent i = new Intent("flyme.intent.action.LINK_SETTINGS");
                i.setComponent(new ComponentName("com.flyme.linkUnion", "com.flyme.linkUnion.phoneUi.settings.SettingsActivity"));
                startActivity(i);
            } catch (Throwable t) {
                Toast.makeText(this, "打开失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }), equalLp());

        topRow.addView(makeBtn("后排关怀权限\n车机控屏 / 摄像头开关", 0xFF1E293B, 0xFF475569, 14, v -> {
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName("com.flyme.octonanny", "com.flyme.octonanny.regulatory.PermissionManageActivity"));
                startActivity(i);
            } catch (Throwable t) {
                Toast.makeText(this, "打开失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }), equalLp());

        topRow.addView(makeBtn("桌面小组件\n添加至 MIUI 桌面", 0xFF155E75, 0xFF38BDF8, 14, v -> pinWidget()), equalLp());
        root.addView(topRow);

        // Card 1: HVAC + Cabin Lighting (mirrors Flyme SystemUI Co Pad tiles)
        LinearLayout hvacCard = makeCard(root, "空调与座舱照明（同步 Flyme SystemUI 快捷车控）");

        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        btnHvac = makeBtn("前排空调", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().toggleHvac(); });
        TextView btnMinus = makeBtn("－", 0xFF242C3D, 0xFF354057, 18, v -> { if (nc() != null) nc().stepTemp(-0.5f); });
        tvTemp = makeBtn("24.0°C", 0xFF1A2233, 0xFF2D3A52, 17, v -> { if (nc() != null) nc().queryAll(); });
        TextView btnPlus = makeBtn("＋", 0xFF242C3D, 0xFF354057, 18, v -> { if (nc() != null) nc().stepTemp(0.5f); });
        btnHvacBack = makeBtn("后排空调", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().toggleHvacBack(); });

        r1.addView(btnHvac, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f));
        r1.addView(spacer(6));
        r1.addView(btnMinus, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f));
        r1.addView(spacer(4));
        r1.addView(tvTemp, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f));
        r1.addView(spacer(4));
        r1.addView(btnPlus, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f));
        r1.addView(spacer(6));
        r1.addView(btnHvacBack, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f));
        hvacCard.addView(r1);

        LinearLayout r1b = new LinearLayout(this);
        r1b.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowTop = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowTop.setMargins(0, dp(10), 0, 0);

        btnHvacAuto = makeBtn("自动风速", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().toggleHvacAuto(); });
        btnHvacSync = makeBtn("温区同步", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().toggleHvacSync(); });
        TextView btnWindDown = makeBtn("风速－", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().stepWind(-1); });
        tvWind = makeBtn("风速 0", 0xFF1A2233, 0xFF2D3A52, 14, v -> { if (nc() != null) nc().queryAll(); });
        TextView btnWindUp = makeBtn("风速＋", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().stepWind(1); });
        btnAmbient = makeBtn("氛围灯", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().toggleAmbient(); });
        btnReading = makeBtn("阅读灯", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().toggleReadingLight(); });

        r1b.addView(btnHvacAuto, equalLp());
        r1b.addView(btnHvacSync, equalLp());
        r1b.addView(btnWindDown, equalLp());
        r1b.addView(tvWind, equalLp());
        r1b.addView(btnWindUp, equalLp());
        r1b.addView(btnAmbient, equalLp());
        r1b.addView(btnReading, equalLp());
        hvacCard.addView(r1b, rowTop);

        // Card 2: Car & Pad Volume Control + Audio Cast
        LinearLayout audioCard = makeCard(root, "音量控制与声音流转");
        LinearLayout rAudio = new LinearLayout(this);
        rAudio.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnVolDown = makeBtn("车机音量 －", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().stepMediaVol(-2); });
        tvCarVol = makeBtn("车机音量 12", 0xFF1A2233, 0xFF2D3A52, 15, v -> { if (nc() != null) nc().queryAll(); });
        TextView btnVolUp = makeBtn("车机音量 ＋", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().stepMediaVol(2); });
        btnAudio = makeBtn("声音输出：平板本机", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().toggleAudioCast(); });
        rAudio.addView(btnVolDown, equalLp());
        rAudio.addView(tvCarVol, equalLp());
        rAudio.addView(btnVolUp, equalLp());
        rAudio.addView(btnAudio, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.5f));
        audioCard.addView(rAudio);

        LinearLayout rPadAudio = new LinearLayout(this);
        rPadAudio.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnPadVolDown = makeBtn("平板音量 －", 0xFF242C3D, 0xFF354057, 14, v -> stepPadVolume(-1));
        tvPadVol = makeBtn("平板音量 50%", 0xFF1A2233, 0xFF2D3A52, 15, v -> refreshPadVolumeUi());
        TextView btnPadVolUp = makeBtn("平板音量 ＋", 0xFF242C3D, 0xFF354057, 14, v -> stepPadVolume(1));
        btnPadMute = makeBtn("平板静音", 0xFF242C3D, 0xFF354057, 14, v -> togglePadMute());
        rPadAudio.addView(btnPadVolDown, equalLp());
        rPadAudio.addView(tvPadVol, equalLp());
        rPadAudio.addView(btnPadVolUp, equalLp());
        rPadAudio.addView(btnPadMute, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.5f));
        audioCard.addView(rPadAudio, rowTop);

        // Card 3: Full Seat Comfort (Front-Right + Rear-Left + Rear-Right: Heat / Vent / Massage)
        LinearLayout seatCard = makeCard(root, "全车座椅舒享（副驾 / 后排左侧 / 后排右侧）");

        LinearLayout rSeatFR = new LinearLayout(this);
        rSeatFR.setOrientation(LinearLayout.HORIZONTAL);
        btnHeatFR = makeBtn("副驾加热", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().cycleHeatFR(); });
        btnVentFR = makeBtn("副驾通风", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().cycleVentFR(); });
        btnMassageFR = makeBtn("副驾按摩", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().cycleMassageFR(); });
        rSeatFR.addView(btnHeatFR, equalLp());
        rSeatFR.addView(btnVentFR, equalLp());
        rSeatFR.addView(btnMassageFR, equalLp());
        seatCard.addView(rSeatFR);

        LinearLayout rSeatBL = new LinearLayout(this);
        rSeatBL.setOrientation(LinearLayout.HORIZONTAL);
        btnHeatBL = makeBtn("后左加热", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().cycleHeatBL(); });
        btnVentBL = makeBtn("后左通风", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().cycleVentBL(); });
        btnMassageBL = makeBtn("后左按摩", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().cycleMassageBL(); });
        rSeatBL.addView(btnHeatBL, equalLp());
        rSeatBL.addView(btnVentBL, equalLp());
        rSeatBL.addView(btnMassageBL, equalLp());
        seatCard.addView(rSeatBL, rowTop);

        LinearLayout rSeatBR = new LinearLayout(this);
        rSeatBR.setOrientation(LinearLayout.HORIZONTAL);
        btnHeatBR = makeBtn("后右加热", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().cycleHeatBR(); });
        btnVentBR = makeBtn("后右通风", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().cycleVentBR(); });
        btnMassageBR = makeBtn("后右按摩", 0xFF242C3D, 0xFF354057, 14, v -> { if (nc() != null) nc().cycleMassageBR(); });
        rSeatBR.addView(btnHeatBR, equalLp());
        rSeatBR.addView(btnVentBR, equalLp());
        rSeatBR.addView(btnMassageBR, equalLp());
        seatCard.addView(rSeatBR, rowTop);

        // Card 4: One-tap MIUI Home Screen Co Pad Widget Pinning
        LinearLayout widgetCard = makeCard(root, "Co Pad 官方风格桌面小组件（一键添加到 MIUI 桌面）");
        LinearLayout rWidgets = new LinearLayout(this);
        rWidgets.setOrientation(LinearLayout.HORIZONTAL);
        rWidgets.addView(makeBtn("四合一宫格\n（4×2 紧凑四卡）", 0xFF0369A1, 0xFF38BDF8, 13,
                v -> pinSpecificWidget(CoPadDeckBarWidgetProvider.class, "Co Pad 四合一控车栏")), equalLp());
        rWidgets.addView(makeBtn("地图导航卡\n（2×2 独立）", 0xFF1E3A8A, 0xFF60A5FA, 13,
                v -> pinSpecificWidget(CoPadNaviWidgetProvider.class, "Co Pad 地图导航")), equalLp());
        rWidgets.addView(makeBtn("车机音乐卡\n（2×2 独立）", 0xFF4C1D95, 0xFFA78BFA, 13,
                v -> pinSpecificWidget(CoPadMusicWidgetProvider.class, "Co Pad 车机音乐")), equalLp());
        rWidgets.addView(makeBtn("空调控制卡\n（2×2 独立）", 0xFF155E75, 0xFF22D3EE, 13,
                v -> pinSpecificWidget(CoPadHvacWidgetProvider.class, "Co Pad 空调")), equalLp());
        rWidgets.addView(makeBtn("座椅舒享卡\n（2×2 独立）", 0xFF334155, 0xFF94A3B8, 13,
                v -> pinSpecificWidget(CoPadSeatWidgetProvider.class, "Co Pad 座椅")), equalLp());
        widgetCard.addView(rWidgets);

        setContentView(scroll);
    }

    private View spacer(int widthDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(widthDp), 1));
        return v;
    }

    private NannyClient nc() {
        KeeperApp app = KeeperApp.get();
        return app != null ? app.nanny() : null;
    }

    private void pinWidget() {
        final String[] names = {
                "Co Pad 四合一控车栏（4×2 宫格四卡）",
                "Co Pad 地图导航（2×2 独立卡）",
                "Co Pad 车机音乐（2×2 独立卡）",
                "Co Pad 空调（2×2 独立卡）",
                "Co Pad 座椅（2×2 独立卡）",
                "领克车控（紧凑快捷卡）"
        };
        final Class<?>[] providers = {
                CoPadDeckBarWidgetProvider.class,
                CoPadNaviWidgetProvider.class,
                CoPadMusicWidgetProvider.class,
                CoPadHvacWidgetProvider.class,
                CoPadSeatWidgetProvider.class,
                CarControlWidgetProvider.class
        };
        new AlertDialog.Builder(this)
                .setTitle("选择要添加到 MIUI 桌面的小组件")
                .setItems(names, (d, which) -> pinSpecificWidget(providers[which], names[which]))
                .setNegativeButton("取消", null)
                .show();
    }

    private void pinSpecificWidget(Class<?> providerCls, String label) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(this);
            ComponentName cn = new ComponentName(this, providerCls);
            if (mgr.isRequestPinAppWidgetSupported()) {
                boolean ok = mgr.requestPinAppWidget(cn, null, null);
                Toast.makeText(this,
                        ok ? ("已请求添加：" + label) : ("请双指捏合桌面 → 添加小部件 → 选择「" + label + "」"),
                        Toast.LENGTH_LONG).show();
                return;
            }
        } catch (Throwable ignored) {}
        Toast.makeText(this, "请双指捏合桌面 → 添加小部件 → 选择「" + label + "」", Toast.LENGTH_LONG).show();
    }

    private void stepPadVolume(int direction) {
        if (mAudioManager == null) return;
        try {
            int max = mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (max <= 0) return;
            int cur = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            int step = Math.max(1, Math.round(max * 0.07f));
            int next = Math.max(0, Math.min(max, cur + direction * step));
            if (next > 0) {
                mSavedPadVolBeforeMute = next;
            }
            mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0);
            refreshPadVolumeUi();
        } catch (Throwable ignored) {}
    }

    private void togglePadMute() {
        if (mAudioManager == null) return;
        try {
            int max = mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (max <= 0) return;
            int cur = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (cur > 0) {
                mSavedPadVolBeforeMute = cur;
                mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
            } else {
                int restore = (mSavedPadVolBeforeMute > 0 && mSavedPadVolBeforeMute <= max)
                        ? mSavedPadVolBeforeMute
                        : Math.max(1, Math.round(max * 0.5f));
                mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restore, 0);
            }
            refreshPadVolumeUi();
        } catch (Throwable ignored) {}
    }

    private void refreshPadVolumeUi() {
        if (mAudioManager == null || tvPadVol == null || btnPadMute == null) return;
        try {
            int max = mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int cur = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            int pct = (max > 0) ? Math.max(0, Math.min(100, Math.round(cur * 100.0f / max))) : 0;
            tvPadVol.setText("平板音量 " + pct + "%");
            boolean muted = (cur == 0);
            if (!muted) {
                mSavedPadVolBeforeMute = cur;
            }
            setPill(btnPadMute, muted ? "已静音 · 点击恢复" : "平板静音", muted, true);
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mVolReceiverRegistered) {
            try {
                IntentFilter filter = new IntentFilter(ACTION_VOLUME_CHANGED);
                if (Build.VERSION.SDK_INT >= 33) {
                    registerReceiver(mVolReceiver, filter, Context.RECEIVER_EXPORTED);
                } else {
                    registerReceiver(mVolReceiver, filter);
                }
                mVolReceiverRegistered = true;
            } catch (Throwable ignored) {}
        }
        NannyClient c = nc();
        if (c != null) {
            c.addListener(mRefresh);
            c.bindNow();
        }
        refreshUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mVolReceiverRegistered) {
            try { unregisterReceiver(mVolReceiver); } catch (Throwable ignored) {}
            mVolReceiverRegistered = false;
        }
        NannyClient c = nc();
        if (c != null) c.removeListener(mRefresh);
    }

    private void setPill(TextView tv, String text, boolean active, boolean warm) {
        tv.setText(text);
        if (active) {
            tv.setBackground(roundBg(warm ? 0xFF5C2B1A : 0xFF1F4E79, warm ? 0xFFFB923C : 0xFF38BDF8, 14));
        } else {
            tv.setBackground(roundBg(0xFF242C3D, 0xFF354057, 14));
        }
    }

    private String seatText(String label, int level) {
        return level > 0 ? (label + " · " + level + "档") : (label + " · 关");
    }

    private void refreshUi() {
        NannyClient c = nc();
        boolean linked = c != null && c.linked;
        String name = (c != null && c.carName != null && !c.carName.isEmpty()) ? c.carName : "领克车辆";
        tvStatus.setText(linked
                ? ("● 已连接：" + name + "（FlymeLink 全车控 & 后排关怀通道在线）")
                : "○ 等待车辆靠近自动互联（已配对领克 Z10，靠近车机将无感自动重连）");
        tvStatus.setTextColor(linked ? 0xFF38BDF8 : 0xFF94A3B8);

        float t = c != null ? c.tempFL : 24.0f;
        tvTemp.setText(String.format(Locale.US, "%.1f°C", t));
        tvWind.setText("风速 " + (c != null ? c.wind : 0) + "档");
        tvCarVol.setText("车机音量 " + (c != null ? c.mediaVol : 12));

        setPill(btnHvac, (c != null && c.hvacOn) ? "前排空调 · 开" : "前排空调 · 关", c != null && c.hvacOn, false);
        setPill(btnHvacBack, (c != null && c.hvacBackOn) ? "后排空调 · 开" : "后排空调 · 关", c != null && c.hvacBackOn, false);
        setPill(btnHvacAuto, (c != null && c.hvacAuto) ? "自动 · 开" : "自动 · 关", c != null && c.hvacAuto, false);
        setPill(btnHvacSync, (c != null && c.hvacSync) ? "同步 · 开" : "同步 · 关", c != null && c.hvacSync, false);
        setPill(btnAmbient, (c != null && c.ambientOn) ? "氛围灯 · 开" : "氛围灯 · 关", c != null && c.ambientOn, false);
        setPill(btnReading, (c != null && c.readingOn) ? "阅读灯 · 开" : "阅读灯 · 关", c != null && c.readingOn, true);

        boolean aud = c != null && c.audioCast;
        setPill(btnAudio, aud ? "声音输出 · 车机音响" : "声音输出 · 平板本机", aud, false);
        refreshPadVolumeUi();

        int hfr = c != null ? c.heatFR : 0;
        int vfr = c != null ? c.ventFR : 0;
        int mfr = c != null ? c.massageFR : 0;
        int hbl = c != null ? c.heatBL : 0;
        int vbl = c != null ? c.ventBL : 0;
        int mbl = c != null ? c.massageBL : 0;
        int hbr = c != null ? c.heatBR : 0;
        int vbr = c != null ? c.ventBR : 0;
        int mbr = c != null ? c.massageBR : 0;

        setPill(btnHeatFR, seatText("副驾加热", hfr), hfr > 0, true);
        setPill(btnVentFR, seatText("副驾通风", vfr), vfr > 0, false);
        setPill(btnMassageFR, seatText("副驾按摩", mfr), mfr > 0, false);

        setPill(btnHeatBL, seatText("后左加热", hbl), hbl > 0, true);
        setPill(btnVentBL, seatText("后左通风", vbl), vbl > 0, false);
        setPill(btnMassageBL, seatText("后左按摩", mbl), mbl > 0, false);

        setPill(btnHeatBR, seatText("后右加热", hbr), hbr > 0, true);
        setPill(btnVentBR, seatText("后右通风", vbr), vbr > 0, false);
        setPill(btnMassageBR, seatText("后右按摩", mbr), mbr > 0, false);
    }
}

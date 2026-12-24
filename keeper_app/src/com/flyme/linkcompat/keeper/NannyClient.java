package com.flyme.linkcompat.keeper;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.provider.Settings;
import android.util.Log;
import java.util.concurrent.CopyOnWriteArrayList;

public class NannyClient {
    private static final String TAG = "FlymeNannyClient";
    private static final String IFACE_DESC = "com.flyme.octonanny.INannyInterface";
    private static final String CB_DESC = "com.flyme.octonanny.INannyCallback";
    private static final String KEY_PAD_AUDIO_POLICY_LINK = "pad_audio_policy_link";

    // INannyInterface transaction codes
    private static final int TX_INIT_BOOL = 1;
    private static final int TX_CHANGE_BOOL = 2;
    private static final int TX_INIT_INT = 3;
    private static final int TX_CHANGE_INT = 4;
    private static final int TX_INIT_FLOAT = 5;
    private static final int TX_CHANGE_FLOAT = 6;
    private static final int TX_GET_PAD_POS = 7;
    private static final int TX_GET_DEVICE_NAME = 8;
    private static final int TX_REGISTER_CB = 9;
    private static final int TX_TOGGLE_AUDIO_CAST = 11;
    private static final int TX_IS_DEVICE_CASTING = 12;

    // INannyCallback transaction codes
    private static final int CB_FLYME_LINK_CHANGED = 1;
    private static final int CB_PAD_POS_CHANGED = 2;
    private static final int CB_BOOL_RESULT = 3;
    private static final int CB_INT_RESULT = 4;
    private static final int CB_FLOAT_RESULT = 5;
    private static final int CB_CASTING_CHANGED = 6;
    private static final int CB_DEVICE_NAME_CHANGED = 7;
    private static final int CB_AMBIENT_RESULT = 8;

    public static final String TYPE_B_HVAC = "type_b_hvac";
    public static final String TYPE_B_HVAC_BACK = "type_b_hvac_b";
    public static final String TYPE_B_HVAC_NATURE = "type_b_hvac_i_m_n";
    public static final String TYPE_B_HVAC_AUTO = "type_b_hvac_i_s_a";
    public static final String TYPE_B_HVAC_SYNC = "type_b_hvac_i_t_s";
    public static final String TYPE_B_AMBIENT = "type_b_a_l";
    public static final String TYPE_B_READING = "type_b_r_l";

    public static final String TYPE_F_TEMP_FL = "type_f_hvac_t_f_l";
    public static final String TYPE_F_TEMP_FR = "type_f_hvac_t_f_r";
    public static final String TYPE_F_TEMP_B = "type_f_hvac_t_b";

    public static final String TYPE_I_WIND = "type_i_hvac_w";
    public static final String TYPE_I_HVAC_NATURE_MODE = "type_i_hvac_n_m";
    public static final String TYPE_I_MEDIA_VOL = "type_i_m_v";
    public static final String TYPE_I_HEAT_FR = "type_i_s_h_f_r";
    public static final String TYPE_I_VENT_FR = "type_i_s_v_f_r";
    public static final String TYPE_I_MASSAGE_FR = "type_i_s_m_f_r";
    public static final String TYPE_I_HEAT_BL = "type_i_s_h_b_l";
    public static final String TYPE_I_HEAT_BR = "type_i_s_h_b_r";
    public static final String TYPE_I_VENT_BL = "type_i_s_v_b_l";
    public static final String TYPE_I_VENT_BR = "type_i_s_v_b_r";
    public static final String TYPE_I_MASSAGE_BL = "type_i_s_m_b_l";
    public static final String TYPE_I_MASSAGE_BR = "type_i_s_m_b_r";

    private final Context mContext;
    private final Handler mBgHandler;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Runnable> mListeners = new CopyOnWriteArrayList<>();

    private volatile IBinder mRemote;
    public volatile boolean linked = false;
    public volatile String carName = "";
    public volatile int padPosition = -1;
    public volatile boolean hvacOn = false;
    public volatile boolean hvacBackOn = false;
    public volatile boolean hvacBackSupported = false;
    public volatile boolean hvacNatureOpen = false;
    public volatile int hvacNatureMode = 1;
    public volatile boolean hvacAuto = false;
    public volatile boolean hvacSync = false;
    public volatile boolean ambientOn = false;
    public volatile boolean readingOn = false;
    public volatile float tempFL = 24.0f;
    public volatile float tempFR = 24.0f;
    public volatile float tempB = 24.0f;
    public volatile boolean hasTempFL = false;
    public volatile int wind = 0;
    public volatile int mediaVol = 12;
    public volatile int heatFR = 0;
    public volatile int ventFR = 0;
    public volatile int massageFR = 0;
    public volatile int heatBL = 0;
    public volatile int heatBR = 0;
    public volatile int ventBL = 0;
    public volatile int ventBR = 0;
    public volatile int massageBL = 0;
    public volatile int massageBR = 0;
    public volatile boolean audioCast = false;

    private final Runnable mNotifyTask = new Runnable() {
        @Override
        public void run() {
            CoPadWidgetUpdater.updateAll(mContext);
            for (Runnable r : mListeners) {
                try { r.run(); } catch (Throwable ignored) {}
            }
        }
    };

    private final Binder mCallback = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString(CB_DESC);
                return true;
            }
            if (code >= FIRST_CALL_TRANSACTION && code <= LAST_CALL_TRANSACTION) {
                data.enforceInterface(CB_DESC);
            }
            switch (code) {
                case CB_FLYME_LINK_CHANGED: {
                    linked = data.readInt() != 0;
                    Log.i(TAG, "onFlymeLinkChanged: " + linked);
                    if (linked) {
                        mBgHandler.post(NannyClient.this::queryAll);
                        KeeperApp app = KeeperApp.get();
                        if (app != null && app.eco() != null) {
                            mBgHandler.postDelayed(() -> app.eco().requestSync(), 500L);
                        }
                    }
                    reply.writeNoException();
                    notifyChanged();
                    return true;
                }
                case CB_PAD_POS_CHANGED: {
                    padPosition = data.readInt();
                    reply.writeNoException();
                    notifyChanged();
                    return true;
                }
                case CB_BOOL_RESULT: {
                    String type = data.readString();
                    boolean sup = data.readInt() != 0;
                    boolean act = data.readInt() != 0;
                    boolean val = data.readInt() != 0;
                    if (TYPE_B_HVAC_BACK.equals(type)) {
                        hvacBackSupported = sup;
                    }
                    if (sup && act) {
                        if (TYPE_B_HVAC.equals(type)) hvacOn = val;
                        else if (TYPE_B_HVAC_BACK.equals(type)) hvacBackOn = val;
                        else if (TYPE_B_HVAC_NATURE.equals(type)) hvacNatureOpen = val;
                        else if (TYPE_B_HVAC_AUTO.equals(type)) hvacAuto = val;
                        else if (TYPE_B_HVAC_SYNC.equals(type)) hvacSync = val;
                        else if (TYPE_B_AMBIENT.equals(type)) ambientOn = val;
                        else if (TYPE_B_READING.equals(type)) readingOn = val;
                    }
                    reply.writeNoException();
                    notifyChanged();
                    return true;
                }
                case CB_INT_RESULT: {
                    String type = data.readString();
                    boolean sup = data.readInt() != 0;
                    boolean act = data.readInt() != 0;
                    int val = data.readInt();
                    if (sup && act) {
                        if (TYPE_I_WIND.equals(type)) wind = val;
                        else if (TYPE_I_HVAC_NATURE_MODE.equals(type)) hvacNatureMode = val;
                        else if (TYPE_I_MEDIA_VOL.equals(type)) mediaVol = val;
                        else if (TYPE_I_HEAT_FR.equals(type)) heatFR = val;
                        else if (TYPE_I_VENT_FR.equals(type)) ventFR = val;
                        else if (TYPE_I_MASSAGE_FR.equals(type)) massageFR = val;
                        else if (TYPE_I_HEAT_BL.equals(type)) heatBL = val;
                        else if (TYPE_I_HEAT_BR.equals(type)) heatBR = val;
                        else if (TYPE_I_VENT_BL.equals(type)) ventBL = val;
                        else if (TYPE_I_VENT_BR.equals(type)) ventBR = val;
                        else if (TYPE_I_MASSAGE_BL.equals(type)) massageBL = val;
                        else if (TYPE_I_MASSAGE_BR.equals(type)) massageBR = val;
                    }
                    reply.writeNoException();
                    notifyChanged();
                    return true;
                }
                case CB_FLOAT_RESULT: {
                    String type = data.readString();
                    boolean sup = data.readInt() != 0;
                    boolean act = data.readInt() != 0;
                    float val = data.readFloat();
                    if (sup && act) {
                        if (TYPE_F_TEMP_FL.equals(type)) {
                            tempFL = val;
                            hasTempFL = true;
                        } else if (TYPE_F_TEMP_FR.equals(type)) {
                            tempFR = val;
                        } else if (TYPE_F_TEMP_B.equals(type)) {
                            tempB = val;
                        }
                    }
                    reply.writeNoException();
                    notifyChanged();
                    return true;
                }
                case CB_CASTING_CHANGED: {
                    data.readInt(); // consume binder payload; real audio-cast state comes from pad_audio_policy_link
                    audioCast = readPadAudioPolicyLink();
                    reply.writeNoException();
                    notifyChanged();
                    return true;
                }
                case CB_DEVICE_NAME_CHANGED: {
                    String name = data.readString();
                    carName = name != null ? name : "";
                    if (!carName.isEmpty()) linked = true;
                    reply.writeNoException();
                    notifyChanged();
                    return true;
                }
                case CB_AMBIENT_RESULT: {
                    reply.writeNoException();
                    return true;
                }
                default:
                    return false;
            }
        }
    };

    private final ServiceConnection mConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            mRemote = service;
            Log.i(TAG, "Connected to NannyService!");
            mBgHandler.post(() -> {
                registerCallback();
                queryAll();
                notifyChanged();
            });
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mRemote = null;
            Log.w(TAG, "Disconnected from NannyService, rebinding in 3s");
            notifyChanged();
            scheduleBind(3000L);
        }

        @Override
        public void onBindingDied(ComponentName name) {
            mRemote = null;
            Log.w(TAG, "NannyService binding died, rebinding in 3s");
            notifyChanged();
            scheduleBind(3000L);
        }
    };

    private final ContentObserver mAudioPolicyObserver;

    public NannyClient(Context context, Handler bgHandler) {
        this.mContext = context.getApplicationContext();
        this.mBgHandler = bgHandler;
        this.audioCast = readPadAudioPolicyLink();
        this.mAudioPolicyObserver = new ContentObserver(mMainHandler) {
            @Override
            public void onChange(boolean selfChange) {
                boolean cur = readPadAudioPolicyLink();
                audioCast = cur;
                Log.i(TAG, "pad_audio_policy_link changed -> " + cur);
                notifyChanged();
            }
        };
        try {
            Uri uri = Settings.Global.getUriFor(KEY_PAD_AUDIO_POLICY_LINK);
            if (uri != null) {
                mContext.getContentResolver().registerContentObserver(uri, false, mAudioPolicyObserver);
            }
        } catch (Throwable t) {
            Log.w(TAG, "register pad_audio_policy_link observer err: " + t);
        }
    }

    public boolean readPadAudioPolicyLink() {
        try {
            return Settings.Global.getInt(mContext.getContentResolver(), KEY_PAD_AUDIO_POLICY_LINK, 1) == 1;
        } catch (Throwable t) {
            return true;
        }
    }

    public boolean isBound() { return mRemote != null; }

    public void addListener(Runnable r) { mListeners.addIfAbsent(r); }

    public void removeListener(Runnable r) { mListeners.remove(r); }

    public void scheduleBind(long delayMs) {
        mBgHandler.postDelayed(this::bindNow, delayMs);
    }

    public void bindNow() {
        if (mRemote != null) {
            mBgHandler.post(this::queryAll);
            return;
        }
        try {
            Intent i = new Intent("com.flyme.octonanny.service.NannyService");
            i.setComponent(new ComponentName("com.flyme.octonanny", "com.flyme.octonanny.service.NannyService"));
            boolean ok = mContext.bindService(i, mConn, Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);
            Log.i(TAG, "bindService NannyService -> " + ok);
            if (!ok) scheduleBind(6000L);
        } catch (Throwable t) {
            Log.e(TAG, "bindService NannyService err: " + t);
            scheduleBind(8000L);
        }
    }

    private void notifyChanged() {
        mMainHandler.removeCallbacks(mNotifyTask);
        mMainHandler.postDelayed(mNotifyTask, 120L);
    }

    private void registerCallback() {
        IBinder r = mRemote;
        if (r == null) return;
        Parcel d = Parcel.obtain();
        Parcel rep = Parcel.obtain();
        try {
            d.writeInterfaceToken(IFACE_DESC);
            d.writeStrongBinder(mCallback);
            r.transact(TX_REGISTER_CB, d, rep, 0);
            rep.readException();
        } catch (Throwable t) {
            Log.e(TAG, "registerCallback err: " + t);
        } finally {
            rep.recycle();
            d.recycle();
        }
    }

    public void queryAll() {
        IBinder r = mRemote;
        if (r == null) {
            bindNow();
            return;
        }
        String name = getDeviceName();
        if (name != null && !name.isEmpty()) {
            carName = name;
            linked = true;
        }
        padPosition = queryPadPos();
        audioCast = queryCasting();
        initFunc(TX_INIT_BOOL, TYPE_B_HVAC);
        initFunc(TX_INIT_BOOL, TYPE_B_HVAC_BACK);
        initFunc(TX_INIT_BOOL, TYPE_B_HVAC_NATURE);
        initFunc(TX_INIT_BOOL, TYPE_B_HVAC_AUTO);
        initFunc(TX_INIT_BOOL, TYPE_B_HVAC_SYNC);
        initFunc(TX_INIT_BOOL, TYPE_B_AMBIENT);
        initFunc(TX_INIT_BOOL, TYPE_B_READING);
        initFunc(TX_INIT_FLOAT, TYPE_F_TEMP_FL);
        initFunc(TX_INIT_FLOAT, TYPE_F_TEMP_FR);
        initFunc(TX_INIT_FLOAT, TYPE_F_TEMP_B);
        initFunc(TX_INIT_INT, TYPE_I_WIND);
        initFunc(TX_INIT_INT, TYPE_I_HVAC_NATURE_MODE);
        initFunc(TX_INIT_INT, TYPE_I_MEDIA_VOL);
        initFunc(TX_INIT_INT, TYPE_I_HEAT_FR);
        initFunc(TX_INIT_INT, TYPE_I_VENT_FR);
        initFunc(TX_INIT_INT, TYPE_I_MASSAGE_FR);
        initFunc(TX_INIT_INT, TYPE_I_HEAT_BL);
        initFunc(TX_INIT_INT, TYPE_I_HEAT_BR);
        initFunc(TX_INIT_INT, TYPE_I_VENT_BL);
        initFunc(TX_INIT_INT, TYPE_I_VENT_BR);
        initFunc(TX_INIT_INT, TYPE_I_MASSAGE_BL);
        initFunc(TX_INIT_INT, TYPE_I_MASSAGE_BR);
        notifyChanged();
    }

    private String getDeviceName() {
        IBinder r = mRemote;
        if (r == null) return "";
        Parcel d = Parcel.obtain();
        Parcel rep = Parcel.obtain();
        try {
            d.writeInterfaceToken(IFACE_DESC);
            r.transact(TX_GET_DEVICE_NAME, d, rep, 0);
            rep.readException();
            String s = rep.readString();
            return s != null ? s : "";
        } catch (Throwable t) {
            return "";
        } finally {
            rep.recycle();
            d.recycle();
        }
    }

    private int queryPadPos() {
        IBinder r = mRemote;
        if (r == null) return -1;
        Parcel d = Parcel.obtain();
        Parcel rep = Parcel.obtain();
        try {
            d.writeInterfaceToken(IFACE_DESC);
            r.transact(TX_GET_PAD_POS, d, rep, 0);
            rep.readException();
            return rep.readInt();
        } catch (Throwable t) {
            return -1;
        } finally {
            rep.recycle();
            d.recycle();
        }
    }

    private boolean queryCasting() {
        return readPadAudioPolicyLink();
    }

    private void initFunc(int tx, String type) {
        IBinder r = mRemote;
        if (r == null) return;
        Parcel d = Parcel.obtain();
        Parcel rep = Parcel.obtain();
        try {
            d.writeInterfaceToken(IFACE_DESC);
            d.writeString(type);
            r.transact(tx, d, rep, 0);
            rep.readException();
        } catch (Throwable t) {
            Log.w(TAG, "initFunc " + type + " err: " + t);
        } finally {
            rep.recycle();
            d.recycle();
        }
    }

    public void setBool(final String type, final boolean val) {
        mBgHandler.post(() -> {
            IBinder r = mRemote;
            if (r == null) { bindNow(); return; }
            Parcel d = Parcel.obtain();
            Parcel rep = Parcel.obtain();
            try {
                d.writeInterfaceToken(IFACE_DESC);
                d.writeString(type);
                d.writeInt(val ? 1 : 0);
                r.transact(TX_CHANGE_BOOL, d, rep, 0);
                rep.readException();
                if (TYPE_B_HVAC.equals(type)) hvacOn = val;
                else if (TYPE_B_HVAC_BACK.equals(type)) hvacBackOn = val;
                else if (TYPE_B_HVAC_AUTO.equals(type)) hvacAuto = val;
                else if (TYPE_B_HVAC_SYNC.equals(type)) hvacSync = val;
                else if (TYPE_B_AMBIENT.equals(type)) ambientOn = val;
                else if (TYPE_B_READING.equals(type)) readingOn = val;
                notifyChanged();
            } catch (Throwable t) {
                Log.e(TAG, "setBool " + type + " err: " + t);
            } finally {
                rep.recycle();
                d.recycle();
            }
        });
    }

    public void setInt(final String type, final int val) {
        mBgHandler.post(() -> {
            IBinder r = mRemote;
            if (r == null) { bindNow(); return; }
            Parcel d = Parcel.obtain();
            Parcel rep = Parcel.obtain();
            try {
                d.writeInterfaceToken(IFACE_DESC);
                d.writeString(type);
                d.writeInt(val);
                r.transact(TX_CHANGE_INT, d, rep, 0);
                rep.readException();
                if (TYPE_I_WIND.equals(type)) wind = val;
                else if (TYPE_I_MEDIA_VOL.equals(type)) mediaVol = val;
                else if (TYPE_I_HEAT_FR.equals(type)) heatFR = val;
                else if (TYPE_I_VENT_FR.equals(type)) ventFR = val;
                else if (TYPE_I_MASSAGE_FR.equals(type)) massageFR = val;
                else if (TYPE_I_HEAT_BL.equals(type)) heatBL = val;
                else if (TYPE_I_HEAT_BR.equals(type)) heatBR = val;
                else if (TYPE_I_VENT_BL.equals(type)) ventBL = val;
                else if (TYPE_I_VENT_BR.equals(type)) ventBR = val;
                else if (TYPE_I_MASSAGE_BL.equals(type)) massageBL = val;
                else if (TYPE_I_MASSAGE_BR.equals(type)) massageBR = val;
                notifyChanged();
            } catch (Throwable t) {
                Log.e(TAG, "setInt " + type + " err: " + t);
            } finally {
                rep.recycle();
                d.recycle();
            }
        });
    }

    public void setFloat(final String type, final float val) {
        mBgHandler.post(() -> {
            IBinder r = mRemote;
            if (r == null) { bindNow(); return; }
            Parcel d = Parcel.obtain();
            Parcel rep = Parcel.obtain();
            try {
                d.writeInterfaceToken(IFACE_DESC);
                d.writeString(type);
                d.writeFloat(val);
                r.transact(TX_CHANGE_FLOAT, d, rep, 0);
                rep.readException();
                if (TYPE_F_TEMP_FL.equals(type)) {
                    tempFL = val;
                    hasTempFL = true;
                } else if (TYPE_F_TEMP_FR.equals(type)) {
                    tempFR = val;
                } else if (TYPE_F_TEMP_B.equals(type)) {
                    tempB = val;
                }
                notifyChanged();
            } catch (Throwable t) {
                Log.e(TAG, "setFloat " + type + " err: " + t);
            } finally {
                rep.recycle();
                d.recycle();
            }
        });
    }

    public void toggleHvac() { setBool(TYPE_B_HVAC, !hvacOn); }
    public void toggleHvacBack() { setBool(TYPE_B_HVAC_BACK, !hvacBackOn); }
    public void toggleHvacAuto() { setBool(TYPE_B_HVAC_AUTO, !hvacAuto); }
    public void toggleHvacSync() { setBool(TYPE_B_HVAC_SYNC, !hvacSync); }
    public void toggleAmbient() { setBool(TYPE_B_AMBIENT, !ambientOn); }
    public void toggleReadingLight() { setBool(TYPE_B_READING, !readingOn); }

    public void stepTemp(float delta) {
        float next = Math.round((tempFL + delta) * 2.0f) / 2.0f;
        if (next < 16.0f) next = 16.0f;
        if (next > 28.5f) next = 28.5f;
        setFloat(TYPE_F_TEMP_FL, next);
    }

    public void stepWind(int delta) {
        int next = Math.max(0, Math.min(8, wind + delta));
        setInt(TYPE_I_WIND, next);
    }

    public void stepMediaVol(int delta) {
        int next = Math.max(0, Math.min(39, mediaVol + delta));
        setInt(TYPE_I_MEDIA_VOL, next);
    }

    public void cycleHeatFR() { setInt(TYPE_I_HEAT_FR, (heatFR + 1) % 4); }
    public void cycleVentFR() { setInt(TYPE_I_VENT_FR, (ventFR + 1) % 4); }
    public void cycleMassageFR() { setInt(TYPE_I_MASSAGE_FR, (massageFR + 1) % 4); }

    public void cycleHeatBL() { setInt(TYPE_I_HEAT_BL, (heatBL + 1) % 4); }
    public void cycleHeatBR() { setInt(TYPE_I_HEAT_BR, (heatBR + 1) % 4); }
    public void cycleVentBL() { setInt(TYPE_I_VENT_BL, (ventBL + 1) % 4); }
    public void cycleVentBR() { setInt(TYPE_I_VENT_BR, (ventBR + 1) % 4); }
    public void cycleMassageBL() { setInt(TYPE_I_MASSAGE_BL, (massageBL + 1) % 4); }
    public void cycleMassageBR() { setInt(TYPE_I_MASSAGE_BR, (massageBR + 1) % 4); }

    // Co Pad active-zone helpers (follow padPosition seamlessly)
    public boolean activeHvacOn() {
        if (hvacBackSupported && (padPosition == 0 || padPosition == 1)) return hvacBackOn;
        return hvacOn;
    }

    public float activeAirTemp() {
        if (hvacBackSupported && (padPosition == 0 || padPosition == 1)) return tempB;
        return tempFL;
    }

    public void toggleActiveHvac() {
        if (hvacBackSupported && (padPosition == 0 || padPosition == 1)) {
            toggleHvacBack();
        } else {
            toggleHvac();
        }
    }

    public void stepActiveTemp(float delta) {
        if (hvacBackSupported && (padPosition == 0 || padPosition == 1)) {
            float next = Math.round((tempB + delta) * 2.0f) / 2.0f;
            if (next < 16.0f) next = 16.0f;
            if (next > 28.5f) next = 28.5f;
            setFloat(TYPE_F_TEMP_B, next);
        } else {
            stepTemp(delta);
        }
    }

    public String activeSeatLabel() {
        if (padPosition == 0) return "后排左侧座椅";
        if (padPosition == 1) return "后排右侧座椅";
        return "副驾座椅";
    }

    public int activeVent() {
        if (padPosition == 0) return ventBL;
        if (padPosition == 1) return ventBR;
        return ventFR;
    }

    public int activeHeat() {
        if (padPosition == 0) return heatBL;
        if (padPosition == 1) return heatBR;
        return heatFR;
    }

    public int activeMassage() {
        if (padPosition == 0) return massageBL;
        if (padPosition == 1) return massageBR;
        return massageFR;
    }

    public void cycleActiveVent() {
        if (padPosition == 0) cycleVentBL();
        else if (padPosition == 1) cycleVentBR();
        else cycleVentFR();
    }

    public void cycleActiveHeat() {
        if (padPosition == 0) cycleHeatBL();
        else if (padPosition == 1) cycleHeatBR();
        else cycleHeatFR();
    }

    public void cycleActiveMassage() {
        if (padPosition == 0) cycleMassageBL();
        else if (padPosition == 1) cycleMassageBR();
        else cycleMassageFR();
    }

    public void toggleAudioCast() {
        mBgHandler.post(() -> {
            IBinder r = mRemote;
            if (r == null) { bindNow(); return; }
            boolean next = !readPadAudioPolicyLink();
            Parcel d = Parcel.obtain();
            Parcel rep = Parcel.obtain();
            try {
                d.writeInterfaceToken(IFACE_DESC);
                d.writeInt(next ? 1 : 0);
                r.transact(TX_TOGGLE_AUDIO_CAST, d, rep, 0);
                rep.readException();
                audioCast = readPadAudioPolicyLink();
                notifyChanged();
                mMainHandler.postDelayed(() -> {
                    audioCast = readPadAudioPolicyLink();
                    notifyChanged();
                }, 250L);
            } catch (Throwable t) {
                Log.e(TAG, "toggleAudioCast err: " + t);
            } finally {
                rep.recycle();
                d.recycle();
            }
        });
    }
}

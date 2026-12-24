package com.meizu.flyme.launcher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class CoPadDeckActivity extends Activity {
    private static final String TAG = "CoPadDeck";

    // Official Co Pad FlymeLauncher resource IDs (from TableModePresenter)
    private static final int LAYOUT_CAR_CONTROL_PORT = 2131492946; // 0x7f0c0052
    private static final int LAYOUT_CAR_CONTROL_LAND = 2131492947; // 0x7f0c0053

    private static final int ID_FLT_MUSIC = 2131296658;
    private static final int ID_FLT_NAVIGATION = 2131296659;
    private static final int ID_RLT_AIR_CONDITIONER = 2131297219;
    private static final int ID_RLT_FAN = 2131297221;
    private static final int ID_IMV_AIR_LOWER = 2131296763;
    private static final int ID_IMV_AIR_RISE = 2131296764;
    private static final int ID_IMV_FAN = 2131296766;
    private static final int ID_IMV_MASSAGE = 2131296767;
    private static final int ID_IMV_TEMPERATURE = 2131296769;
    private static final int ID_IMV_WARM = 2131296770;
    private static final int ID_TXT_AIR_CONDITIONER = 2131297460;
    private static final int ID_TXT_FAN = 2131297463;
    private static final int ID_TXT_NUM_1 = 2131297465;
    private static final int ID_TXT_NUM_2 = 2131297466;
    private static final int ID_TXT_TIME = 2131297470;
    private static final int ID_DATE_FIRST = 2131296559;
    private static final int ID_DATE_LAST = 2131296560;
    private static final int ID_WEATHER_DETAIL = 2131297507;
    private static final int ID_WEATHER_LOCATION = 2131297508;
    private static final int ID_VIEW_AIR_CLICK = 2131297489;
    private static final int ID_VIEW_SEAT_CLICK = 2131297490;

    private static final int COLOR_NATURE_TEXT = 2131099751;

    private static final int DRAWABLE_AIR_OFF = 2131232030;
    private static final int DRAWABLE_AIR_ON = 2131232031;
    private static final int DRAWABLE_NATURE_1_ON = 2131232034;
    private static final int DRAWABLE_NATURE_1_OFF = 2131232035;
    private static final int DRAWABLE_NATURE_2_ON = 2131232050;
    private static final int DRAWABLE_NATURE_2_OFF = 2131232051;
    private static final int DRAWABLE_NATURE_3_ON = 2131232057;
    private static final int DRAWABLE_NATURE_3_OFF = 2131232058;
    private static final int DRAWABLE_NATURE_4_ON = 2131232042;
    private static final int DRAWABLE_NATURE_4_OFF = 2131232043;

    private static final int DRAWABLE_TEMP_LIGHT = 2131232059;
    private static final int DRAWABLE_TEMP_DARK = 2131232066;
    private static final int DRAWABLE_LOWER_LIGHT = 2131232061;
    private static final int DRAWABLE_LOWER_DARK = 2131232062;
    private static final int DRAWABLE_RISE_LIGHT = 2131232064;
    private static final int DRAWABLE_RISE_DARK = 2131232065;

    private static final int DRAWABLE_FAN_0 = 2131232036;
    private static final int DRAWABLE_FAN_1 = 2131232037;
    private static final int DRAWABLE_FAN_2 = 2131232038;
    private static final int DRAWABLE_FAN_3 = 2131232039;
    private static final int DRAWABLE_FAN_4 = 2131232040;

    private static final int DRAWABLE_WARM_0 = 2131232069;
    private static final int DRAWABLE_WARM_1 = 2131232070;
    private static final int DRAWABLE_WARM_2 = 2131232071;
    private static final int DRAWABLE_WARM_3 = 2131232072;
    private static final int DRAWABLE_WARM_4 = 2131232073;

    private static final int DRAWABLE_MASSAGE_0 = 2131232045;
    private static final int DRAWABLE_MASSAGE_1 = 2131232046;
    private static final int DRAWABLE_MASSAGE_2 = 2131232047;
    private static final int DRAWABLE_MASSAGE_3 = 2131232048;

    // OctoNanny Binder constants
    private static final String NANNY_PKG = "com.flyme.octonanny";
    private static final String NANNY_ACTION = "com.flyme.octonanny.service.NannyService";
    private static final String IFACE_DESC = "com.flyme.octonanny.INannyInterface";
    private static final String CB_DESC = "com.flyme.octonanny.INannyCallback";
    private static final String KEY_PAD_AUDIO_POLICY_LINK = "pad_audio_policy_link";

    private static final int TX_INIT_BOOL = 1;
    private static final int TX_CHANGE_BOOL = 2;
    private static final int TX_INIT_INT = 3;
    private static final int TX_CHANGE_INT = 4;
    private static final int TX_INIT_FLOAT = 5;
    private static final int TX_CHANGE_FLOAT = 6;
    private static final int TX_GET_PAD_POS = 7;
    private static final int TX_GET_DEVICE_NAME = 8;
    private static final int TX_REGISTER_CB = 9;
    private static final int TX_UNREGISTER_CB = 10;
    private static final int TX_TOGGLE_AUDIO_CAST = 11;
    private static final int TX_IS_DEVICE_CASTING = 12;

    private static final int CB_FLYME_LINK_CHANGED = 1;
    private static final int CB_PAD_POS_CHANGED = 2;
    private static final int CB_BOOL_RESULT = 3;
    private static final int CB_INT_RESULT = 4;
    private static final int CB_FLOAT_RESULT = 5;
    private static final int CB_CASTING_CHANGED = 6;
    private static final int CB_DEVICE_NAME_CHANGED = 7;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private View mRootView;
    private FrameLayout mFltMusic;
    private FrameLayout mFltNavigation;
    private RelativeLayout mRltAir;
    private RelativeLayout mRltSeat;
    private ImageView mImvAirLower;
    private ImageView mImvAirRise;
    private ImageView mImvTemperature;
    private ImageView mImvFan;
    private ImageView mImvWarm;
    private ImageView mImvMassage;
    private TextView mTxtAir;
    private TextView mTxtSeat;
    private TextView mTxtNum1;
    private TextView mTxtNum2;
    private TextView mTxtTime;
    private TextView mDateFirst;
    private TextView mDateLast;
    private TextView mWeatherLocation;
    private TextView mWeatherDetail;

    // Quick-action cockpit pills (replicating Flyme SystemUI Co Pad quick controls)
    private TextView mPillHvac;
    private TextView mPillAmbient;
    private TextView mPillReading;
    private TextView mPillAudio;
    private TextView mPillVol;

    private final SimpleDateFormat mTimeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat mMonthDayFmt = new SimpleDateFormat("M月d日", Locale.getDefault());
    private final SimpleDateFormat mWeekFmt = new SimpleDateFormat("EEE", Locale.getDefault());

    // Live car state
    private boolean mCarConnected = false;
    private String mCarName = "";
    private int mPadPosition = -1;
    private boolean mSupportAirConB = false;
    private int mIsAirConOpenState = 0;   // 0=unknown, 1=off, 2=on
    private int mIsAirConBOpenState = 0;
    private int mIsNatureOpenState = 1;   // default off until reported
    private int mNatureMode = 1;
    private float mAirTemp = 23.5f;
    private int mFanLevel = 0;
    private int mWarmLevel = 0;
    private int mMassageLevel = 0;
    private boolean mAmbientOn = false;
    private boolean mReadingOn = false;
    private boolean mAudioCast = false;
    private int mCarMediaVol = -1;

    private String mCurAirSwitch = "type_b_hvac";
    private String mCurAirTemp = "type_f_hvac_t_f_l";
    private String mCurSeatVent = "type_i_s_v_f_r";
    private String mCurSeatHeat = "type_i_s_h_f_r";
    private String mCurSeatMassage = "type_i_s_m_f_r";

    private IBinder mNannyBinder;
    private boolean mIsBound = false;
    private boolean mTimeReceiverRegistered = false;
    private boolean mAudioPolicyObserverRegistered = false;

    private final ContentObserver mAudioPolicyObserver = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            mAudioCast = readPadAudioPolicyLink();
            updateQuickPills();
        }
    };

    private final Binder mNannyCallback = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString(CB_DESC);
                return true;
            }
            if (code >= FIRST_CALL_TRANSACTION && code <= LAST_CALL_TRANSACTION) {
                data.enforceInterface(CB_DESC);
            }
            switch (code) {
                case CB_FLYME_LINK_CHANGED: {
                    final boolean connected = data.readInt() != 0;
                    mHandler.post(new Runnable() {
                        @Override public void run() {
                            mCarConnected = connected;
                            updateCarBanner();
                            updateQuickPills();
                            if (connected) {
                                requestAllCarData();
                                refreshEcoWidgets();
                            }
                        }
                    });
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                case CB_PAD_POS_CHANGED: {
                    final int pos = data.readInt();
                    mHandler.post(new Runnable() {
                        @Override public void run() {
                            applyPadPosition(pos);
                            requestAllCarData();
                        }
                    });
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                case CB_BOOL_RESULT: {
                    final String type = data.readString();
                    final boolean supported = data.readInt() != 0;
                    final boolean active = data.readInt() != 0;
                    final boolean value = data.readInt() != 0;
                    mHandler.post(new Runnable() {
                        @Override public void run() {
                            onBooleanDataChanged(type, supported, active, value);
                        }
                    });
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                case CB_INT_RESULT: {
                    final String type = data.readString();
                    final boolean supported = data.readInt() != 0;
                    final boolean active = data.readInt() != 0;
                    final int value = data.readInt();
                    mHandler.post(new Runnable() {
                        @Override public void run() {
                            onIntDataChanged(type, supported, active, value);
                        }
                    });
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                case CB_FLOAT_RESULT: {
                    final String type = data.readString();
                    final boolean supported = data.readInt() != 0;
                    final boolean active = data.readInt() != 0;
                    final float value = data.readFloat();
                    mHandler.post(new Runnable() {
                        @Override public void run() {
                            onFloatDataChanged(type, supported, active, value);
                        }
                    });
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                case CB_CASTING_CHANGED: {
                    data.readInt(); // real audio-cast state is governed by pad_audio_policy_link
                    mHandler.post(new Runnable() {
                        @Override public void run() {
                            mAudioCast = readPadAudioPolicyLink();
                            updateQuickPills();
                        }
                    });
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                case CB_DEVICE_NAME_CHANGED: {
                    final String name = data.readString();
                    mHandler.post(new Runnable() {
                        @Override public void run() {
                            mCarName = name == null ? "" : name;
                            if (!mCarName.isEmpty()) mCarConnected = true;
                            updateCarBanner();
                        }
                    });
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                default:
                    if (reply != null) reply.writeNoException();
                    return true;
            }
        }
    };

    private final ServiceConnection mServiceConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            Log.i(TAG, "NannyService connected");
            mNannyBinder = service;
            registerNannyCallback();
            final String devName = queryDeviceName();
            final int pos = queryPadPosition();
            final boolean casting = queryIsDeviceCasting();
            mHandler.post(new Runnable() {
                @Override public void run() {
                    if (devName != null && !devName.isEmpty()) {
                        mCarName = devName;
                        mCarConnected = true;
                    }
                    mAudioCast = casting;
                    updateCarBanner();
                    applyPadPosition(pos);
                    updateQuickPills();
                    requestAllCarData();
                }
            });
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            Log.w(TAG, "NannyService disconnected");
            mNannyBinder = null;
            mCarConnected = false;
            mHandler.post(new Runnable() {
                @Override public void run() {
                    updateCarBanner();
                    updateQuickPills();
                }
            });
        }
    };

    private final BroadcastReceiver mTimeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateClock();
        }
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        // Match Co Pad native 320dpi (2.0x) on Xiaomi Pad 5's 2560x1600 screen
        // so hardcoded 580x472px card slots align 1:1 with dp-based Map & Music cards.
        Configuration cfg = new Configuration(newBase.getResources().getConfiguration());
        cfg.densityDpi = 320;
        cfg.fontScale = 1.0f;
        super.attachBaseContext(newBase.createConfigurationContext(cfg));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CoPadDeckApp.ensureWidgetManagerInit(getApplication());
        mAudioCast = readPadAudioPolicyLink();
        setupEdgeToEdgeWindow();
        buildContentView();
        registerTimeReceiver();
        registerAudioPolicyObserver();
        bindNannyService();
    }

    private void setupEdgeToEdgeWindow() {
        Window w = getWindow();
        if (w == null) return;
        w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        View decor = w.getDecorView();
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        decor.setSystemUiVisibility(flags);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private GradientDrawable pillBg(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(18));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private TextView makeQuickPill(String text, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(16), dp(10), dp(16), dp(10));
        tv.setBackground(pillBg(0x66111827, 0x44FFFFFF));
        tv.setOnClickListener(click);
        return tv;
    }

    private void buildContentView() {
        boolean isLand = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int layoutId = isLand ? LAYOUT_CAR_CONTROL_LAND : LAYOUT_CAR_CONTROL_PORT;
        Log.i(TAG, "Inflating car control layout isLand=" + isLand + " id=" + layoutId);

        FrameLayout outer = new FrameLayout(this);
        // Subtle translucent dark scrim over live wallpaper for crisp white clock & cards
        outer.setBackgroundColor(0x55000000);

        mRootView = LayoutInflater.from(this).inflate(layoutId, outer, false);
        outer.addView(mRootView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Mount sleek translucent quick-control strip (replicating Flyme SystemUI Co Pad tiles)
        addCockpitQuickControls(outer, isLand);

        setContentView(outer);

        mFltMusic = (FrameLayout) mRootView.findViewById(ID_FLT_MUSIC);
        mFltNavigation = (FrameLayout) mRootView.findViewById(ID_FLT_NAVIGATION);
        mRltAir = (RelativeLayout) mRootView.findViewById(ID_RLT_AIR_CONDITIONER);
        mRltSeat = (RelativeLayout) mRootView.findViewById(ID_RLT_FAN);
        mImvAirLower = (ImageView) mRootView.findViewById(ID_IMV_AIR_LOWER);
        mImvAirRise = (ImageView) mRootView.findViewById(ID_IMV_AIR_RISE);
        mImvTemperature = (ImageView) mRootView.findViewById(ID_IMV_TEMPERATURE);
        mImvFan = (ImageView) mRootView.findViewById(ID_IMV_FAN);
        mImvWarm = (ImageView) mRootView.findViewById(ID_IMV_WARM);
        mImvMassage = (ImageView) mRootView.findViewById(ID_IMV_MASSAGE);
        mTxtAir = (TextView) mRootView.findViewById(ID_TXT_AIR_CONDITIONER);
        mTxtSeat = (TextView) mRootView.findViewById(ID_TXT_FAN);
        mTxtNum1 = (TextView) mRootView.findViewById(ID_TXT_NUM_1);
        mTxtNum2 = (TextView) mRootView.findViewById(ID_TXT_NUM_2);
        mTxtTime = (TextView) mRootView.findViewById(ID_TXT_TIME);
        mDateFirst = (TextView) mRootView.findViewById(ID_DATE_FIRST);
        mDateLast = (TextView) mRootView.findViewById(ID_DATE_LAST);
        mWeatherLocation = (TextView) mRootView.findViewById(ID_WEATHER_LOCATION);
        mWeatherDetail = (TextView) mRootView.findViewById(ID_WEATHER_DETAIL);

        // Set crisp white text on clock header
        setTextColorSafe(mTxtTime, Color.WHITE);
        setTextColorSafe(mDateFirst, 0xE6FFFFFF);
        setTextColorSafe(mDateLast, 0xE6FFFFFF);
        setTextColorSafe(mWeatherLocation, Color.WHITE);
        setTextColorSafe(mWeatherDetail, 0xCCFFFFFF);

        mountEcoWidgets();
        setupClickListeners();
        updateClock();
        updateCarBanner();
        updateAirConditionerBg();
        updateQuickPills();
    }

    private void addCockpitQuickControls(FrameLayout outer, boolean isLand) {
        mPillHvac = makeQuickPill("空调", new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean curOn = "type_b_hvac_b".equals(mCurAirSwitch)
                        ? (mIsAirConBOpenState == 2) : (mIsAirConOpenState == 2);
                changeBoolFunc(mCurAirSwitch, !curOn);
            }
        });
        mPillAmbient = makeQuickPill("氛围灯", new View.OnClickListener() {
            @Override public void onClick(View v) {
                changeBoolFunc("type_b_a_l", !mAmbientOn);
            }
        });
        mPillReading = makeQuickPill("阅读灯", new View.OnClickListener() {
            @Override public void onClick(View v) {
                changeBoolFunc("type_b_r_l", !mReadingOn);
            }
        });
        mPillAudio = makeQuickPill("声音·平板", new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleAudioCast(!mAudioCast);
            }
        });
        mPillVol = makeQuickPill("车机音量 +", new View.OnClickListener() {
            @Override public void onClick(View v) {
                int next = (mCarMediaVol < 0) ? 10 : Math.min(39, mCarMediaVol + 2);
                changeIntFunc("type_i_m_v", next);
            }
        });
        TextView pillPanel = makeQuickPill("全车控面板", new View.OnClickListener() {
            @Override public void onClick(View v) {
                openFullControlPanel();
            }
        });
        TextView pillLink = makeQuickPill("互联设置", new View.OnClickListener() {
            @Override public void onClick(View v) {
                openFlymeLinkSettings();
            }
        });
        TextView pillCare = makeQuickPill("后排关怀", new View.OnClickListener() {
            @Override public void onClick(View v) {
                openPadCareSettings();
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(5), dp(5), dp(5), dp(5));

        if (isLand) {
            // Two neat 4-pill glass rows in the upper-right cockpit zone (opposite the clock, well above cards)
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.END);

            LinearLayout row1 = new LinearLayout(this);
            row1.setOrientation(LinearLayout.HORIZONTAL);
            row1.addView(mPillHvac, lp);
            row1.addView(mPillAmbient, lp);
            row1.addView(mPillReading, lp);
            row1.addView(mPillAudio, lp);

            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            row2.addView(mPillVol, lp);
            row2.addView(pillPanel, lp);
            row2.addView(pillLink, lp);
            row2.addView(pillCare, lp);

            box.addView(row1);
            box.addView(row2);

            FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.END);
            boxLp.topMargin = dp(82);
            boxLp.rightMargin = dp(38);
            outer.addView(box, boxLp);
        } else {
            // Single sleek horizontally scrollable pill ribbon above cards in portrait
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(mPillHvac, lp);
            row.addView(mPillAmbient, lp);
            row.addView(mPillReading, lp);
            row.addView(mPillAudio, lp);
            row.addView(mPillVol, lp);
            row.addView(pillPanel, lp);
            row.addView(pillLink, lp);
            row.addView(pillCare, lp);
            hsv.addView(row);

            FrameLayout.LayoutParams hsvLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.START);
            hsvLp.topMargin = dp(348);
            hsvLp.leftMargin = dp(24);
            hsvLp.rightMargin = dp(24);
            outer.addView(hsv, hsvLp);
        }
    }

    private void updateQuickPills() {
        boolean hvacOn = "type_b_hvac_b".equals(mCurAirSwitch)
                ? (mIsAirConBOpenState == 2) : (mIsAirConOpenState == 2);
        stylePill(mPillHvac, hvacOn ? "空调 · 开" : "空调 · 关", hvacOn);
        stylePill(mPillAmbient, mAmbientOn ? "氛围灯 · 开" : "氛围灯 · 关", mAmbientOn);
        stylePill(mPillReading, mReadingOn ? "阅读灯 · 开" : "阅读灯 · 关", mReadingOn);
        stylePill(mPillAudio, mAudioCast ? "声音 · 车机" : "声音 · 平板", mAudioCast);
        if (mPillVol != null) {
            mPillVol.setText(mCarMediaVol >= 0 ? ("车机音量 " + mCarMediaVol + " +") : "车机音量 +");
        }
    }

    private void stylePill(TextView tv, String label, boolean active) {
        if (tv == null) return;
        tv.setText(label);
        if (active) {
            tv.setBackground(pillBg(0xAA0284C7, 0xCC38BDF8));
        } else {
            tv.setBackground(pillBg(0x66111827, 0x44FFFFFF));
        }
    }

    private void setTextColorSafe(TextView tv, int color) {
        if (tv != null) tv.setTextColor(color);
    }

    private void mountEcoWidgets() {
        try {
            Class<?> cls = Class.forName("com.flyme.pad.ecowidget.PadWidgetManager");
            Field f = cls.getField("INSTANCE");
            Object mgr = f.get(null);

            Method getMusic = cls.getMethod("getMusicCardView", Context.class);
            View musicView = (View) getMusic.invoke(mgr, this);
            if (mFltMusic != null && musicView != null) {
                detachFromParent(musicView);
                mFltMusic.removeAllViews();
                mFltMusic.setVisibility(View.VISIBLE);
                mFltMusic.addView(musicView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                Log.i(TAG, "Mounted official MusicCardView");
            }

            Method getNavi = cls.getMethod("getNaviCardView", Context.class);
            View naviView = (View) getNavi.invoke(mgr, this);
            if (mFltNavigation != null && naviView != null) {
                detachFromParent(naviView);
                mFltNavigation.removeAllViews();
                mFltNavigation.setVisibility(View.VISIBLE);
                mFltNavigation.addView(naviView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                Log.i(TAG, "Mounted official NaviCardView");
            }
        } catch (Throwable t) {
            Log.e(TAG, "mountEcoWidgets failed", t);
        }
    }

    private void detachFromParent(View v) {
        if (v != null && v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    private void refreshEcoWidgets() {
        try {
            Class<?> cls = Class.forName("com.flyme.pad.ecowidget.PadWidgetManager");
            Field f = cls.getField("INSTANCE");
            Object mgr = f.get(null);
            cls.getMethod("updateMusicCard", Context.class).invoke(mgr, this);
            cls.getMethod("updateNaviCard", Context.class).invoke(mgr, this);
        } catch (Throwable t) {
            Log.e(TAG, "refreshEcoWidgets failed", t);
        }
    }

    private void setupClickListeners() {
        View seatClick = mRootView.findViewById(ID_VIEW_SEAT_CLICK);
        if (seatClick != null) {
            seatClick.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    openOctoNannyCarControl(1);
                }
            });
        }
        View airClick = mRootView.findViewById(ID_VIEW_AIR_CLICK);
        if (airClick != null) {
            airClick.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    openOctoNannyCarControl(0);
                }
            });
        }
        if (mWeatherLocation != null) {
            mWeatherLocation.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    openOctoNannyCarControl(0);
                }
            });
        }
        if (mWeatherDetail != null) {
            mWeatherDetail.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (mCarConnected) {
                        openOctoNannyCarControl(0);
                    } else {
                        openFlymeLinkSettings();
                    }
                }
            });
        }
        if (mImvAirLower != null) {
            mImvAirLower.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    float next = Math.max(15.5f, mAirTemp - 0.5f);
                    changeFloatFunc(mCurAirTemp, next);
                }
            });
        }
        if (mImvAirRise != null) {
            mImvAirRise.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    float next = Math.min(28.5f, mAirTemp + 0.5f);
                    changeFloatFunc(mCurAirTemp, next);
                }
            });
        }
        if (mImvFan != null) {
            mImvFan.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int setVal = (mFanLevel > 3 || mFanLevel < 1) ? 4 : mFanLevel;
                    changeIntFunc(mCurSeatVent, setVal - 1);
                }
            });
        }
        if (mImvWarm != null) {
            mImvWarm.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int setVal = (mWarmLevel > 3 || mWarmLevel < 1) ? 4 : mWarmLevel;
                    changeIntFunc(mCurSeatHeat, setVal - 1);
                }
            });
        }
        if (mImvMassage != null) {
            mImvMassage.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int setVal = (mMassageLevel > 3 || mMassageLevel < 1) ? 4 : mMassageLevel;
                    changeIntFunc(mCurSeatMassage, setVal - 1);
                }
            });
        }
    }

    private void openOctoNannyCarControl(int controlType) {
        if (!mCarConnected) {
            Toast.makeText(this, "当前未连接车机，已打开领克车控总面板", Toast.LENGTH_SHORT).show();
            openFullControlPanel();
            return;
        }
        try {
            Intent intent = new Intent("com.flyme.octonanny.intent.action.CAR_CONTROL");
            intent.putExtra("car_control_type", controlType);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "未找到 3D 车控页面", Toast.LENGTH_SHORT).show();
            Log.e(TAG, "openOctoNannyCarControl failed", e);
        }
    }

    private void openFullControlPanel() {
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName("com.flyme.linkcompat.keeper",
                    "com.flyme.linkcompat.keeper.CarControlLauncherActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Log.e(TAG, "openFullControlPanel failed", t);
        }
    }

    private void openFlymeLinkSettings() {
        try {
            Intent i = new Intent("flyme.intent.action.LINK_SETTINGS");
            i.setComponent(new ComponentName("com.flyme.linkUnion",
                    "com.flyme.linkUnion.phoneUi.settings.SettingsActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开 FlymeLink 设置", Toast.LENGTH_SHORT).show();
            Log.e(TAG, "openFlymeLinkSettings failed", t);
        }
    }

    private void openPadCareSettings() {
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName("com.flyme.octonanny",
                    "com.flyme.octonanny.regulatory.PermissionManageActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开后排关怀权限", Toast.LENGTH_SHORT).show();
            Log.e(TAG, "openPadCareSettings failed", t);
        }
    }

    private void updateClock() {
        Date now = new Date();
        Calendar cal = Calendar.getInstance();
        mTimeFmt.setTimeZone(cal.getTimeZone());
        mMonthDayFmt.setTimeZone(cal.getTimeZone());
        mWeekFmt.setTimeZone(cal.getTimeZone());
        if (mTxtTime != null) mTxtTime.setText(mTimeFmt.format(now));
        if (mDateFirst != null) mDateFirst.setText(mMonthDayFmt.format(now));
        if (mDateLast != null) mDateLast.setText("  " + mWeekFmt.format(now));
    }

    private void updateCarBanner() {
        if (mWeatherDetail != null) {
            if (mCarConnected || !mCarName.isEmpty()) {
                String label = mCarName.isEmpty() ? "领克车辆" : mCarName;
                mWeatherDetail.setText("● " + label + " · 已互联");
            } else {
                mWeatherDetail.setText("○ FlymeLink · 等待互联");
            }
        }
        if (mWeatherLocation != null) {
            mWeatherLocation.setText("    3D 车控 ›");
        }
    }

    private void applyPadPosition(int position) {
        mPadPosition = position;
        if (position == 2) {
            mCurSeatVent = "type_i_s_v_f_r";
            mCurSeatHeat = "type_i_s_h_f_r";
            mCurSeatMassage = "type_i_s_m_f_r";
            if (mTxtSeat != null) mTxtSeat.setText("副驾座椅");
        } else if (position == 0) {
            mCurSeatVent = "type_i_s_v_b_l";
            mCurSeatHeat = "type_i_s_h_b_l";
            mCurSeatMassage = "type_i_s_m_b_l";
            if (mTxtSeat != null) mTxtSeat.setText("后排左侧座椅");
        } else if (position == 1) {
            mCurSeatVent = "type_i_s_v_b_r";
            mCurSeatHeat = "type_i_s_h_b_r";
            mCurSeatMassage = "type_i_s_m_b_r";
            if (mTxtSeat != null) mTxtSeat.setText("后排右侧座椅");
        } else {
            mCurSeatVent = "type_i_s_v_f_r";
            mCurSeatHeat = "type_i_s_h_f_r";
            mCurSeatMassage = "type_i_s_m_f_r";
            if (mTxtSeat != null) mTxtSeat.setText("副驾座椅");
        }
        updateAirConditionerBg();
    }

    private void onBooleanDataChanged(String type, boolean supported, boolean active, boolean value) {
        if (mRootView == null || type == null) return;
        if ("type_b_hvac".equals(type)) {
            mIsAirConOpenState = value ? 2 : 1;
            updateAirConditionerBg();
            updateQuickPills();
        } else if ("type_b_hvac_i_m_n".equals(type)) {
            mIsNatureOpenState = value ? 2 : 1;
            updateAirConditionerBg();
        } else if ("type_b_hvac_b".equals(type)) {
            mSupportAirConB = supported;
            mIsAirConBOpenState = value ? 2 : 1;
            updateAirConditionerBg();
            updateQuickPills();
        } else if ("type_b_a_l".equals(type)) {
            mAmbientOn = value;
            updateQuickPills();
        } else if ("type_b_r_l".equals(type)) {
            mReadingOn = value;
            updateQuickPills();
        }
    }

    private void onIntDataChanged(String type, boolean supported, boolean active, int value) {
        if (mRootView == null || type == null) return;
        if ("type_i_hvac_n_m".equals(type)) {
            mNatureMode = value;
            updateAirConditionerBg();
            return;
        }
        if ("type_i_m_v".equals(type)) {
            if (supported) {
                mCarMediaVol = value;
                updateQuickPills();
            }
            return;
        }
        if (mCurSeatVent.equals(type) && mImvFan != null) {
            if (!supported) {
                mImvFan.setVisibility(View.INVISIBLE);
            } else {
                mImvFan.setVisibility(View.VISIBLE);
                mImvFan.setClickable(active);
                mImvFan.setAlpha(active ? 1.0f : 0.5f);
                mFanLevel = value;
                int res = DRAWABLE_FAN_0;
                if (value == 1) res = DRAWABLE_FAN_1;
                else if (value == 2) res = DRAWABLE_FAN_2;
                else if (value == 3) res = DRAWABLE_FAN_3;
                else if (value == 4) res = DRAWABLE_FAN_4;
                mImvFan.setImageResource(res);
            }
        }
        if (mCurSeatHeat.equals(type) && mImvWarm != null) {
            if (!supported) {
                mImvWarm.setVisibility(View.INVISIBLE);
            } else {
                mImvWarm.setVisibility(View.VISIBLE);
                mImvWarm.setClickable(active);
                mImvWarm.setAlpha(active ? 1.0f : 0.5f);
                mWarmLevel = value;
                int res = DRAWABLE_WARM_0;
                if (value == 1) res = DRAWABLE_WARM_1;
                else if (value == 2) res = DRAWABLE_WARM_2;
                else if (value == 3) res = DRAWABLE_WARM_3;
                else if (value == 4) res = DRAWABLE_WARM_4;
                mImvWarm.setImageResource(res);
            }
        }
        if (mCurSeatMassage.equals(type) && mImvMassage != null) {
            if (!supported) {
                mImvMassage.setVisibility(View.INVISIBLE);
            } else {
                mImvMassage.setVisibility(View.VISIBLE);
                mImvMassage.setClickable(active);
                mImvMassage.setAlpha(active ? 1.0f : 0.5f);
                mMassageLevel = value;
                int res = DRAWABLE_MASSAGE_0;
                if (value == 1) res = DRAWABLE_MASSAGE_1;
                else if (value == 2) res = DRAWABLE_MASSAGE_2;
                else if (value == 3) res = DRAWABLE_MASSAGE_3;
                mImvMassage.setImageResource(res);
            }
        }
    }

    private void onFloatDataChanged(String type, boolean supported, boolean active, float value) {
        if (mRootView == null || type == null) return;
        if (!mCurAirTemp.equals(type)) return;
        mAirTemp = value;
        if (value <= 15.5f) {
            mAirTemp = 15.5f;
            if (mImvAirLower != null) { mImvAirLower.setClickable(false); mImvAirLower.setAlpha(0.3f); }
            if (mImvAirRise != null) { mImvAirRise.setClickable(true); mImvAirRise.setAlpha(1.0f); }
        } else if (value >= 28.5f) {
            mAirTemp = 28.5f;
            if (mImvAirRise != null) { mImvAirRise.setClickable(false); mImvAirRise.setAlpha(0.3f); }
            if (mImvAirLower != null) { mImvAirLower.setClickable(true); mImvAirLower.setAlpha(1.0f); }
        } else {
            if (mImvAirLower != null) { mImvAirLower.setClickable(true); mImvAirLower.setAlpha(1.0f); }
            if (mImvAirRise != null) { mImvAirRise.setClickable(true); mImvAirRise.setAlpha(1.0f); }
        }
        int intPart = (int) mAirTemp;
        int fracPart = Math.round((mAirTemp - intPart) * 10.0f);
        if (mTxtNum1 != null) mTxtNum1.setText(String.valueOf(intPart));
        if (mTxtNum2 != null) mTxtNum2.setText("." + Math.abs(fracPart));
    }

    private void updateAirConditionerBg() {
        if (mRltAir == null) return;
        boolean airOn;
        if (!mSupportAirConB || mPadPosition == 2 || mPadPosition == -1) {
            airOn = (mIsAirConOpenState != 1);
            mCurAirSwitch = "type_b_hvac";
            mCurAirTemp = "type_f_hvac_t_f_l";
        } else {
            airOn = (mIsAirConBOpenState == 2);
            mCurAirSwitch = "type_b_hvac_b";
            mCurAirTemp = "type_f_hvac_t_b";
        }
        float alpha = airOn ? 1.0f : 0.35f;
        if (mTxtNum1 != null) mTxtNum1.setAlpha(alpha);
        if (mTxtNum2 != null) mTxtNum2.setAlpha(alpha);
        if (mImvTemperature != null) mImvTemperature.setAlpha(alpha);

        if (mIsNatureOpenState == 2) {
            int bg = airOn ? DRAWABLE_NATURE_1_ON : DRAWABLE_NATURE_1_OFF;
            if (mNatureMode == 2) bg = airOn ? DRAWABLE_NATURE_2_ON : DRAWABLE_NATURE_2_OFF;
            else if (mNatureMode == 3) bg = airOn ? DRAWABLE_NATURE_3_ON : DRAWABLE_NATURE_3_OFF;
            else if (mNatureMode == 4 || mNatureMode == 1002) bg = airOn ? DRAWABLE_NATURE_4_ON : DRAWABLE_NATURE_4_OFF;
            mRltAir.setBackgroundResource(bg);
            int darkCol = getColor(COLOR_NATURE_TEXT);
            setTextColorSafe(mTxtNum1, darkCol);
            setTextColorSafe(mTxtNum2, darkCol);
            setTextColorSafe(mTxtAir, darkCol);
            if (mImvTemperature != null) mImvTemperature.setImageResource(DRAWABLE_TEMP_DARK);
            if (mImvAirRise != null) mImvAirRise.setImageResource(DRAWABLE_RISE_DARK);
            if (mImvAirLower != null) mImvAirLower.setImageResource(DRAWABLE_LOWER_DARK);
        } else {
            mRltAir.setBackgroundResource(airOn ? DRAWABLE_AIR_ON : DRAWABLE_AIR_OFF);
            setTextColorSafe(mTxtNum1, Color.WHITE);
            setTextColorSafe(mTxtNum2, Color.WHITE);
            setTextColorSafe(mTxtAir, Color.WHITE);
            if (mImvTemperature != null) mImvTemperature.setImageResource(DRAWABLE_TEMP_LIGHT);
            if (mImvAirRise != null) mImvAirRise.setImageResource(DRAWABLE_RISE_LIGHT);
            if (mImvAirLower != null) mImvAirLower.setImageResource(DRAWABLE_LOWER_LIGHT);
        }

        if (mTxtAir != null) {
            if (mIsNatureOpenState == 2 && mNatureMode == 1001) {
                mTxtAir.setText("正在极速降温");
            } else if (mIsNatureOpenState == 2 && mNatureMode == 1002) {
                mTxtAir.setText("正在极速升温");
            } else if (mSupportAirConB && (mPadPosition == 0 || mPadPosition == 1)) {
                mTxtAir.setText("后排空调");
            } else if (mSupportAirConB && mPadPosition == 2) {
                mTxtAir.setText("前排空调");
            } else {
                mTxtAir.setText("空调");
            }
        }
    }

    private void bindNannyService() {
        if (mIsBound) return;
        try {
            Intent intent = new Intent(NANNY_ACTION);
            intent.setPackage(NANNY_PKG);
            mIsBound = bindService(intent, mServiceConn, Context.BIND_AUTO_CREATE);
            Log.i(TAG, "bindNannyService -> " + mIsBound);
        } catch (Throwable t) {
            Log.e(TAG, "bindNannyService error", t);
        }
    }

    private void unbindNannyService() {
        unregisterNannyCallback();
        if (mIsBound) {
            try { unbindService(mServiceConn); } catch (Throwable ignored) {}
            mIsBound = false;
        }
        mNannyBinder = null;
    }

    private void registerNannyCallback() {
        IBinder b = mNannyBinder;
        if (b == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(IFACE_DESC);
            data.writeStrongBinder(mNannyCallback);
            b.transact(TX_REGISTER_CB, data, reply, 0);
            reply.readException();
        } catch (Throwable t) {
            Log.e(TAG, "registerNannyCallback error", t);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void unregisterNannyCallback() {
        IBinder b = mNannyBinder;
        if (b == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(IFACE_DESC);
            data.writeStrongBinder(mNannyCallback);
            b.transact(TX_UNREGISTER_CB, data, reply, 0);
            reply.readException();
        } catch (Throwable ignored) {
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private String queryDeviceName() {
        IBinder b = mNannyBinder;
        if (b == null) return "";
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(IFACE_DESC);
            b.transact(TX_GET_DEVICE_NAME, data, reply, 0);
            reply.readException();
            String name = reply.readString();
            return name == null ? "" : name;
        } catch (Throwable t) {
            return "";
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private int queryPadPosition() {
        IBinder b = mNannyBinder;
        if (b == null) return -1;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(IFACE_DESC);
            b.transact(TX_GET_PAD_POS, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (Throwable t) {
            return -1;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private boolean readPadAudioPolicyLink() {
        try {
            return Settings.Global.getInt(getContentResolver(), KEY_PAD_AUDIO_POLICY_LINK, 1) == 1;
        } catch (Throwable t) {
            return true;
        }
    }

    private void registerAudioPolicyObserver() {
        if (mAudioPolicyObserverRegistered) return;
        try {
            Uri uri = Settings.Global.getUriFor(KEY_PAD_AUDIO_POLICY_LINK);
            if (uri != null) {
                getContentResolver().registerContentObserver(uri, false, mAudioPolicyObserver);
                mAudioPolicyObserverRegistered = true;
            }
        } catch (Throwable t) {
            Log.w(TAG, "registerAudioPolicyObserver err", t);
        }
    }

    private boolean queryIsDeviceCasting() {
        return readPadAudioPolicyLink();
    }

    private void toggleAudioCast(boolean enable) {
        IBinder b = mNannyBinder;
        if (b == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(IFACE_DESC);
            data.writeInt(enable ? 1 : 0);
            b.transact(TX_TOGGLE_AUDIO_CAST, data, reply, 0);
            reply.readException();
            mAudioCast = readPadAudioPolicyLink();
            updateQuickPills();
            mHandler.postDelayed(new Runnable() {
                @Override public void run() {
                    mAudioCast = readPadAudioPolicyLink();
                    updateQuickPills();
                }
            }, 250L);
        } catch (Throwable t) {
            Log.e(TAG, "toggleAudioCast error", t);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void requestAllCarData() {
        initFunc(TX_INIT_BOOL, "type_b_hvac");
        initFunc(TX_INIT_BOOL, "type_b_hvac_b");
        initFunc(TX_INIT_BOOL, "type_b_hvac_i_m_n");
        initFunc(TX_INIT_BOOL, "type_b_a_l");
        initFunc(TX_INIT_BOOL, "type_b_r_l");
        initFunc(TX_INIT_INT, "type_i_hvac_n_m");
        initFunc(TX_INIT_INT, "type_i_m_v");
        initFunc(TX_INIT_FLOAT, "type_f_hvac_t_f_l");
        initFunc(TX_INIT_FLOAT, "type_f_hvac_t_f_r");
        initFunc(TX_INIT_FLOAT, "type_f_hvac_t_b");
        initFunc(TX_INIT_INT, "type_i_s_v_f_r");
        initFunc(TX_INIT_INT, "type_i_s_h_f_r");
        initFunc(TX_INIT_INT, "type_i_s_m_f_r");
        initFunc(TX_INIT_INT, "type_i_s_v_b_l");
        initFunc(TX_INIT_INT, "type_i_s_h_b_l");
        initFunc(TX_INIT_INT, "type_i_s_m_b_l");
        initFunc(TX_INIT_INT, "type_i_s_v_b_r");
        initFunc(TX_INIT_INT, "type_i_s_h_b_r");
        initFunc(TX_INIT_INT, "type_i_s_m_b_r");
    }

    private void initFunc(int txCode, String type) {
        IBinder b = mNannyBinder;
        if (b == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(IFACE_DESC);
            data.writeString(type);
            b.transact(txCode, data, reply, 0);
            reply.readException();
        } catch (Throwable ignored) {
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void changeBoolFunc(String type, boolean value) {
        IBinder b = mNannyBinder;
        if (b == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(IFACE_DESC);
            data.writeString(type);
            data.writeInt(value ? 1 : 0);
            b.transact(TX_CHANGE_BOOL, data, reply, 0);
            reply.readException();
        } catch (Throwable t) {
            Log.e(TAG, "changeBoolFunc error", t);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void changeIntFunc(String type, int value) {
        IBinder b = mNannyBinder;
        if (b == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(IFACE_DESC);
            data.writeString(type);
            data.writeInt(value);
            b.transact(TX_CHANGE_INT, data, reply, 0);
            reply.readException();
        } catch (Throwable t) {
            Log.e(TAG, "changeIntFunc error", t);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void changeFloatFunc(String type, float value) {
        IBinder b = mNannyBinder;
        if (b == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(IFACE_DESC);
            data.writeString(type);
            data.writeFloat(value);
            b.transact(TX_CHANGE_FLOAT, data, reply, 0);
            reply.readException();
        } catch (Throwable t) {
            Log.e(TAG, "changeFloatFunc error", t);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void registerTimeReceiver() {
        if (mTimeReceiverRegistered) return;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_LOCALE_CHANGED);
        registerReceiver(mTimeReceiver, f);
        mTimeReceiverRegistered = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateClock();
        mAudioCast = readPadAudioPolicyLink();
        updateQuickPills();
        refreshEcoWidgets();
        if (mNannyBinder == null) {
            bindNannyService();
        } else {
            requestAllCarData();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        buildContentView();
        requestAllCarData();
        refreshEcoWidgets();
    }

    @Override
    protected void onDestroy() {
        if (mAudioPolicyObserverRegistered) {
            try { getContentResolver().unregisterContentObserver(mAudioPolicyObserver); } catch (Throwable ignored) {}
            mAudioPolicyObserverRegistered = false;
        }
        if (mTimeReceiverRegistered) {
            try { unregisterReceiver(mTimeReceiver); } catch (Throwable ignored) {}
            mTimeReceiverRegistered = false;
        }
        unbindNannyService();
        super.onDestroy();
    }
}

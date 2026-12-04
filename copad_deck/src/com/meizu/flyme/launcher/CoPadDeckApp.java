package com.meizu.flyme.launcher;

import android.app.Application;
import android.util.Log;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class CoPadDeckApp extends Application {
    private static final String TAG = "CoPadDeckApp";
    private static final String UNITE_CODE = "com.upuphone.easyshare.sdk";
    private static volatile boolean sInitialized = false;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "onCreate: initializing CoPadDeckApp");
        ensureWidgetManagerInit(this);
        DeckBridge.install(this);
    }

    public static synchronized void ensureWidgetManagerInit(Application app) {
        if (sInitialized || app == null) {
            return;
        }
        try {
            Class<?> cls = Class.forName("com.flyme.pad.ecowidget.PadWidgetManager");
            Field f = cls.getField("INSTANCE");
            Object mgr = f.get(null);
            Method init = cls.getMethod("init", Application.class, String.class);
            init.invoke(mgr, app, UNITE_CODE);
            sInitialized = true;
            Log.i(TAG, "PadWidgetManager.init succeeded");
        } catch (Throwable t) {
            Log.e(TAG, "PadWidgetManager.init failed", t);
        }
    }
}

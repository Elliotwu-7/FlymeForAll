package com.flyme.linkcompat.keeper;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.Log;
import java.util.LinkedHashMap;
import java.util.Map;

public class KeeperApp extends Application {
    public static final String TAG = "FlymeLinkKeeper";
    private static volatile KeeperApp sInstance;

    private HandlerThread mThread;
    private Handler mHandler;
    private final Map<String, ServiceEntry> mEntries = new LinkedHashMap<>();
    private NannyClient mNannyClient;
    private EcoStateStore mEcoStore;

    public static final class ServiceEntry {
        public final String key;
        public final String pkg;
        public final String cls;
        public final String action;
        public volatile boolean connected;
        public volatile IBinder binder;
        public final ServiceConnection conn;

        ServiceEntry(String key, String pkg, String cls, String action, final KeeperApp app) {
            this.key = key;
            this.pkg = pkg;
            this.cls = cls;
            this.action = action;
            this.conn = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder service) {
                    connected = true;
                    binder = service;
                    Log.i(TAG, "CONNECTED: " + key + " (" + name.flattenToShortString() + ")");
                    if ("copad_deck".equals(key) && app.eco() != null) {
                        app.mHandler.postDelayed(() -> app.eco().requestSync(), 1000L);
                    }
                }
                @Override
                public void onServiceDisconnected(ComponentName name) {
                    connected = false;
                    binder = null;
                    Log.w(TAG, "DISCONNECTED: " + key + ", scheduling rebind in 3s");
                    app.scheduleBind(ServiceEntry.this, 3000L);
                }
                @Override
                public void onBindingDied(ComponentName name) {
                    connected = false;
                    binder = null;
                    Log.w(TAG, "BINDING_DIED: " + key + ", scheduling rebind in 3s");
                    app.scheduleBind(ServiceEntry.this, 3000L);
                }
            };
        }
    }

    public static KeeperApp get() { return sInstance; }

    public NannyClient nanny() { return mNannyClient; }

    public EcoStateStore eco() { return mEcoStore; }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        Log.i(TAG, "KeeperApp onCreate pid=" + android.os.Process.myPid() + " uid=" + android.os.Process.myUid());
        mThread = new HandlerThread("FlymeLinkKeeper");
        mThread.start();
        mHandler = new Handler(mThread.getLooper());

        addEntry("starrynet", "com.upuphone.starrynet", "com.upuphone.runasone.host.RunAsOneService", null);
        addEntry("linkunion_share", "com.flyme.linkUnion", "com.flyme.linkUnion.base.ShareService", "com.meizu.bluetooth.BootAppSerivce.action");
        addEntry("launcherflow", "com.flyme.auto.launcherflow", "com.flyme.auto.launcherflow.LauncherFlowService", null);
        addEntry("virtualdevice", "com.flyme.virtualdevice", "com.flyme.virtualdevice.VirtualDeviceService", null);
        addEntry("autocast", "com.flyme.auto.cast", "com.flyme.auto.cast.service.CastService", null);
        addEntry("copad_deck", "com.meizu.flyme.launcher", "com.upuphone.starrynetsdk.ability.lifecycle.service.LifecycleService", null);

        mHandler.postDelayed(this::whitelistRestrictedPerms, 2500L);

        scheduleBind(mEntries.get("starrynet"), 4000L);
        scheduleBind(mEntries.get("linkunion_share"), 6500L);
        scheduleBind(mEntries.get("launcherflow"), 7500L);
        scheduleBind(mEntries.get("virtualdevice"), 8000L);
        scheduleBind(mEntries.get("autocast"), 8500L);
        scheduleBind(mEntries.get("copad_deck"), 9000L);

        mEcoStore = new EcoStateStore(this, mHandler);
        mNannyClient = new NannyClient(this, mHandler);
        mNannyClient.scheduleBind(9500L);
    }

    public void whitelistRestrictedPerms() {
        String[] pkgs = new String[] {
                "com.upuphone.starrynet",
                "com.flyme.linkUnion",
                "com.flyme.octonanny",
                "com.meizu.flyme.launcher"
        };
        PackageManager pm = getPackageManager();
        for (String pkg : pkgs) {
            try {
                boolean added = pm.addWhitelistedRestrictedPermission(
                        pkg,
                        "android.permission.ACCESS_BACKGROUND_LOCATION",
                        PackageManager.FLAG_PERMISSION_WHITELIST_SYSTEM);
                Log.i(TAG, "addWhitelistedRestrictedPermission(" + pkg + ", ACCESS_BACKGROUND_LOCATION) -> " + added);
            } catch (Throwable t) {
                Log.w(TAG, "whitelistRestrictedPerms(" + pkg + ") err: " + t.getMessage());
            }
        }
    }

    private void addEntry(String key, String pkg, String cls, String action) {
        mEntries.put(key, new ServiceEntry(key, pkg, cls, action, this));
    }

    public void scheduleBind(final ServiceEntry e, long delayMs) {
        if (e == null || mHandler == null) return;
        mHandler.postDelayed(() -> bindOne(e), delayMs);
    }

    public void bindAllNow() {
        for (ServiceEntry e : mEntries.values()) {
            scheduleBind(e, 100L);
        }
        if (mNannyClient != null) {
            mNannyClient.scheduleBind(500L);
        }
    }

    private void bindOne(ServiceEntry e) {
        if (e.connected) return;
        try {
            Intent i = new Intent();
            if (e.action != null) i.setAction(e.action);
            i.setComponent(new ComponentName(e.pkg, e.cls));
            boolean ok = bindService(i, e.conn, Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);
            Log.i(TAG, "bindService " + e.key + " -> " + ok);
            if (!ok) {
                scheduleBind(e, 8000L);
            }
        } catch (Throwable t) {
            Log.e(TAG, "bindService failed for " + e.key + ": " + t);
            scheduleBind(e, 10000L);
        }
    }

    public String dumpStatus() {
        StringBuilder sb = new StringBuilder();
        for (ServiceEntry e : mEntries.values()) {
            sb.append(e.key).append("=").append(e.connected ? "CONNECTED" : "DOWN").append("; ");
        }
        if (mNannyClient != null) {
            sb.append("nanny=").append(mNannyClient.isBound() ? "BOUND" : "DOWN")
              .append(", car=").append(mNannyClient.carName)
              .append(", linked=").append(mNannyClient.linked);
        }
        return sb.toString();
    }

    public Map<String, ServiceEntry> entries() { return mEntries; }
}

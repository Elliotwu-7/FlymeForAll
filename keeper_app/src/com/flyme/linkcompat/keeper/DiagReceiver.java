package com.flyme.linkcompat.keeper;

import android.app.ActivityOptions;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.ImageReader;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

public class DiagReceiver extends BroadcastReceiver {
    private static final String TAG = "FlymeLinkKeeperDiag";
    // PUBLIC(1) | PRESENTATION(2) | SECURE(4) | OWN_CONTENT_ONLY(8) | TRUSTED(1024) | SUPPORTS_TOUCH(64)
    private static final int TEST_FLAGS = 1 | 2 | 4 | 8 | 1024;

    @Override
    public void onReceive(Context context, Intent intent) {
        String cmd = intent != null ? intent.getStringExtra("cmd") : "status";
        if (cmd == null) cmd = "status";
        KeeperApp app = KeeperApp.get();
        Log.i(TAG, "DIAG cmd=" + cmd);
        if ("rebind".equals(cmd) && app != null) {
            app.bindAllNow();
            Log.i(TAG, "DIAG rebind triggered");
        } else if ("whitelist_bg_loc".equals(cmd) && app != null) {
            app.whitelistRestrictedPerms();
            Log.i(TAG, "DIAG whitelist_bg_loc triggered");
        } else if ("test_vdisplay".equals(cmd)) {
            testVirtualDisplay(context);
        } else if (app != null) {
            Log.i(TAG, "DIAG status: " + app.dumpStatus());
        }
    }

    private void testVirtualDisplay(final Context context) {
        try {
            DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
            final ImageReader reader = ImageReader.newInstance(1280, 720, 1, 2);
            final VirtualDisplay vd = dm.createVirtualDisplay(
                    "FlymeTrustedTest", 1280, 720, 240, reader.getSurface(), TEST_FLAGS);
            if (vd == null || vd.getDisplay() == null) {
                Log.e(TAG, "DIAG test_vdisplay FAIL: vd or display is null");
                reader.close();
                return;
            }
            int displayId = vd.getDisplay().getDisplayId();
            Log.i(TAG, "DIAG test_vdisplay PASS: created TRUSTED+SECURE displayId=" + displayId + " flags=" + TEST_FLAGS);

            // Launch Settings on the trusted virtual display
            Intent launch = new Intent("android.settings.SETTINGS");
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            ActivityOptions opts = ActivityOptions.makeBasic();
            opts.setLaunchDisplayId(displayId);
            context.startActivity(launch, opts.toBundle());
            Log.i(TAG, "DIAG test_vdisplay PASS: launched Settings onto displayId=" + displayId);

            // Release after 3 seconds
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try { vd.release(); } catch (Throwable ignored) {}
                try { reader.close(); } catch (Throwable ignored) {}
                Log.i(TAG, "DIAG test_vdisplay cleaned up displayId=" + displayId);
            }, 3000L);
        } catch (Throwable t) {
            Log.e(TAG, "DIAG test_vdisplay EXCEPTION: " + t, t);
        }
    }
}

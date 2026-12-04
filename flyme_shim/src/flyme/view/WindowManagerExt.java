package flyme.view;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.view.SurfaceControl;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

public class WindowManagerExt {
    public static final int FLYME_FEATURE_SWITCH_TASK_TO_DISPLAY = 20;
    public static final int FLYME_FEATURE_FORCE_INPUT = 21;
    public static final int FLYME_FEATURE_ALLOW_ACCESSIBILITY = 22;
    public static final int FLYME_FEATURE_APP_FULLSCREEN = 23;
    public static final int FLYME_FEATURE_ASSURANCE_SECURITY = 24;
    public static final int FLYME_FEATURE_CONTINUE_DISPLAY_ID = 25;
    public static final int FLYME_FEATURE_MAGIC_WINDOW = 26;
    public static final int FLYME_FEATURE_CUSTOM_HOME = 27;
    public static final int FLYME_FEATURE_DISABLE_HOME_START = 28;
    public static final int FLYME_FEATURE_NOT_REMOVE_ON_DESTROY = 4;

    private static final WindowManagerExt INSTANCE = new WindowManagerExt();

    public interface DisplayUIListener {
        default void onDisplayEmpty(int displayId) {}
        default void onDisplayFinishAsyncRotation(int displayId) {}
        default void onDisplayStartAsyncRotation(int displayId, int oldRot, int newRot) {}
        default void onSystemBarVisibleChanged(int displayId, boolean isImmersive, boolean statusVis, boolean navVis, String pkg) {}
    }

    public interface WindowModeListener {
        default void onBoundChanged(int a, int b, int c, Rect r1, Rect r2, int rot) {}
        default void onWindowModeBoundChanged(int taskId, Rect rect, int mode) {}
        default void onWindowModeChanged(int taskId, boolean inMode) {}
    }

    public interface AppEventListener {
        default void onActivityStateChange(String pkg, String cls, Bundle extras) {}
    }

    public static WindowManagerExt getInstance(Context context) {
        return INSTANCE;
    }

    @SuppressWarnings("unchecked")
    public List<ActivityManager.RunningTaskInfo> geTaskInfos(int[] ids) {
        try {
            Class<?> atm = Class.forName("android.app.ActivityTaskManager");
            Object svc = atm.getMethod("getService").invoke(null);
            Method m = svc.getClass().getMethod("getTasks", int.class, boolean.class, boolean.class);
            List<ActivityManager.RunningTaskInfo> res = (List<ActivityManager.RunningTaskInfo>) m.invoke(svc, 1000, true, true);
            if (res != null) {
                if (ids != null && ids.length > 0) {
                    java.util.ArrayList<ActivityManager.RunningTaskInfo> filtered = new java.util.ArrayList<>();
                    for (ActivityManager.RunningTaskInfo ti : res) {
                        for (int id : ids) {
                            if (ti.taskId == id) { filtered.add(ti); break; }
                        }
                    }
                    return filtered;
                }
                return res;
            }
        } catch (Throwable ignored) {}
        return Collections.emptyList();
    }

    public void setFeatureOpen(String tag, int feature, boolean open) {}
    public void setFeatureOpen(int uid, String tag, int feature, boolean open) {}
    public void setDisplayHomePackage(int uid, String tag, String pkg, String category) {}
    public void setDisplayHomePackage(int uid, String tag, String pkg, String category, Bundle bundle) {}
    public void addDisplayAccessUIDs(int uid, String tag, int targetUid) {}
    public void setStartPackageInDisplay(int displayId, String pkg, int mode) {}
    public void setDisplayBackgroundColor(int displayId, int color) {}
    public void setForceFullScreenApp(int displayId, String pkg, int dpi) {}
    public void setForceWindowModeApp(int displayId, String pkg, int mode) {}
    public void setAppAspectRatioList(int displayId, float[] ratios) {}
    public void setAppAspectRatioList(int displayId, String pkg, float[] ratios) {}
    public void setMagicWindowIcon(int displayId, Icon light, Icon dark) {}
    public void moveTaskToBackInDisplay(int taskId, int displayId, int flags) {}
    public void registerDisplayUIListener(int displayId, DisplayUIListener listener) {}
    public void unregisterDisplayUIListener(int displayId, DisplayUIListener listener) {}
    public void registerWindowModeListener(int mode, WindowModeListener listener) {}
    public void registerWindowModeListener(int displayId, int mode, WindowModeListener listener) {}
    public void unregisterWindowModeListener(WindowModeListener listener) {}
    public void unregisterWindowModeListener(int displayId, WindowModeListener listener) {}
    public void registerAppEventListener(AppEventListener listener) {}
    public void unregisterAppEventListener(AppEventListener listener) {}
    public void registerAppEventsListener(AppEventListener listener) {}
    public void unRegisterAppEventsListener(AppEventListener listener) {}
    public void closeWindowMode(int taskId) {}
    public void closeWindowMode(int taskId, boolean flag) {}
    public Rect getWindowModeBound(int taskId) { return new Rect(); }
    public boolean mirrorTaskToDisplay(int taskId, int displayId, Rect rect) { return false; }
    public boolean mirrorTaskToDisplay(int taskId, int displayId, SurfaceControl sc, Rect rect) { return false; }
    public void moveTaskToDisplay(int taskId, int displayId) {
        try {
            Class<?> atm = Class.forName("android.app.ActivityTaskManager");
            Object svc = atm.getMethod("getService").invoke(null);
            Method m = svc.getClass().getMethod("moveRootTaskToDisplay", int.class, int.class);
            m.invoke(svc, taskId, displayId);
        } catch (Throwable ignored) {}
    }
    public void setCSDWindowModeApp(int taskId) {}
    public void setMoveToMainDisplayOnBack(int displayId, boolean enable) {}
}

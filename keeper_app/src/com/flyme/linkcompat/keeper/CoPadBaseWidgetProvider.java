package com.flyme.linkcompat.keeper;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

public abstract class CoPadBaseWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager mgr, int[] appWidgetIds) {
        KeeperApp app = KeeperApp.get();
        if (app != null) {
            if (app.nanny() != null) app.nanny().bindNow();
            if (app.eco() != null) app.eco().requestSync();
        }
        CoPadWidgetUpdater.updateSingleProvider(context, getClass(), appWidgetIds);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager mgr, int appWidgetId, Bundle newOptions) {
        super.onAppWidgetOptionsChanged(context, mgr, appWidgetId, newOptions);
        CoPadWidgetUpdater.updateSingleWidget(context, getClass(), appWidgetId, newOptions);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent != null && CoPadWidgetUpdater.ACTION_COPAD_WIDGET.equals(intent.getAction())) {
            String cmd = intent.getStringExtra(CoPadWidgetUpdater.EXTRA_CMD);
            CoPadWidgetUpdater.handleCommand(context, cmd);
        }
    }
}

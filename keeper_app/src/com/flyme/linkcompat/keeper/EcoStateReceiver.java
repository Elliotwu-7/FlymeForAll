package com.flyme.linkcompat.keeper;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class EcoStateReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !EcoStateStore.ACTION_ECO_STATE.equals(intent.getAction())) return;
        KeeperApp app = KeeperApp.get();
        if (app != null && app.eco() != null) {
            app.eco().onEcoStateBroadcast(intent);
        }
    }
}

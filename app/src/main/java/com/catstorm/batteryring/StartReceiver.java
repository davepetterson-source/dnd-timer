package com.catstorm.batteryring;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts the ring again after the phone restarts or the app is updated. */
public class StartReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        RingWidget.refresh(context, RingWidget.level(context));
        BatteryService.start(context);
    }
}

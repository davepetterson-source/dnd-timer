package com.catstorm.batteryring;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/** First tap on the widget: show the time in the ring for five seconds, then go back to the percentage. */
public class TapReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        RingWidget.showTime(true);
        RingWidget.refresh(app);
        BatteryService.start(app);
        PendingResult wait = goAsync();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            RingWidget.showTime(false);
            RingWidget.refresh(app);
            wait.finish();
        }, RingWidget.SHOW_TIME_MS);
    }
}

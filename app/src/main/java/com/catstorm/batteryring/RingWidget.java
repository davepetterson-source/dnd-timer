package com.catstorm.batteryring;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

public class RingWidget extends AppWidgetProvider {
    static final int SHOW_TIME_MS = 5000;
    /** While this is in the future the ring shows the time instead of the percentage. */
    private static long timeUntil;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        refresh(context);
        BatteryService.start(context);
    }

    @Override
    public void onDisabled(Context context) {
        context.stopService(new Intent(context, BatteryService.class));
    }

    static boolean isOnHomeScreen(Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(new ComponentName(context, RingWidget.class)).length > 0;
    }

    /** The battery level, 0 to 100, or -1 if the phone doesn't say. */
    static int level(Intent battery) {
        if (battery == null) return -1;
        int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return level < 0 || scale <= 0 ? -1 : Math.min(100, level * 100 / scale);
    }

    static Intent battery(Context context) {
        return context.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }

    static void showTime(boolean show) {
        timeUntil = show ? SystemClock.elapsedRealtime() + SHOW_TIME_MS : 0;
    }

    static void refresh(Context context) {
        refresh(context, battery(context));
    }

    static void refresh(Context context, Intent battery) {
        int level = level(battery);
        if (level < 0) return;
        boolean charging = Estimate.charging(battery), showTime = SystemClock.elapsedRealtime() < timeUntil;
        RemoteViews views = new RemoteViews(context.getPackageName(),
            charging ? R.layout.ring_widget_charging : R.layout.ring_widget);
        String says = "Battery " + level + " percent";
        PendingIntent tap;
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        if (charging) views.setViewVisibility(R.id.bolt, showTime ? View.GONE : View.VISIBLE);
        if (showTime) {
            boolean plugged = Estimate.pluggedIn(battery), full = Estimate.full(battery);
            int minutes = full ? 0 : Estimate.minutes(context, battery);
            views.setImageViewBitmap(R.id.ring, Ring.drawTime(level, 480, minutes, plugged, full));
            says += full ? ", full" : minutes < 0 ? ", no estimate yet"
                : ", " + minutes / 60 + " hours " + minutes % 60 + " minutes " + (plugged ? "to full" : "left");
            // A second tap, while the time is showing, opens the phone's battery page.
            tap = PendingIntent.getActivity(context, 0,
                new Intent(context, TapActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags);
        } else {
            views.setImageViewBitmap(R.id.ring, Ring.draw(level, 480, charging));
            if (charging) says += ", charging";
            tap = PendingIntent.getBroadcast(context, 0,
                new Intent(context, TapReceiver.class).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), flags);
        }
        Log.i("BatteryRing", says);
        views.setContentDescription(R.id.ring, says);
        views.setOnClickPendingIntent(R.id.ring, tap);
        AppWidgetManager.getInstance(context).updateAppWidget(new ComponentName(context, RingWidget.class), views);
    }
}

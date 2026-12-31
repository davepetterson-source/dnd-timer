package com.catstorm.batteryring;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.widget.RemoteViews;

public class RingWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        refresh(context, level(context));
        BatteryService.start(context);
    }

    @Override
    public void onDisabled(Context context) {
        context.stopService(new Intent(context, BatteryService.class));
    }

    static boolean isOnHomeScreen(Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(new ComponentName(context, RingWidget.class)).length > 0;
    }

    /** The battery level now, 0 to 100, or -1 if the phone doesn't say. */
    static int level(Context context) {
        return level(context.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
    }

    static int level(Intent battery) {
        if (battery == null) return -1;
        int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return level < 0 || scale <= 0 ? -1 : Math.min(100, level * 100 / scale);
    }

    static void refresh(Context context, int level) {
        if (level < 0) return;
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.ring_widget);
        views.setImageViewBitmap(R.id.ring, Ring.draw(level, 480));
        views.setContentDescription(R.id.ring, "Battery " + level + " percent");
        Intent tap = new Intent(context, TapActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        views.setOnClickPendingIntent(R.id.ring, PendingIntent.getActivity(context, 0, tap,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        AppWidgetManager.getInstance(context).updateAppWidget(new ComponentName(context, RingWidget.class), views);
    }
}

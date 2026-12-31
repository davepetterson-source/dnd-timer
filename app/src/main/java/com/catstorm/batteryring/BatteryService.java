package com.catstorm.batteryring;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Android only reports battery changes to a running app, so this listens and redraws when the number changes. */
public class BatteryService extends Service {
    private static final String CHANNEL = "ring";
    private int shown = -1;
    private int toFull = Estimate.UNKNOWN;
    private boolean pluggedIn, charging;
    private boolean listening;

    private final BroadcastReceiver battery = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int level = RingWidget.level(intent);
            boolean plugged = Estimate.pluggedIn(intent);
            boolean filling = Estimate.charging(intent);
            // Android reports often while charging, so the time to full keeps counting down between percentages.
            int minutes = Estimate.toFull(BatteryService.this, intent);
            if (level == shown && plugged == pluggedIn && filling == charging && minutes == toFull) return;
            toFull = minutes;
            charging = filling;
            shown = level;
            pluggedIn = plugged;
            Estimate.record(BatteryService.this, intent);
            RingWidget.refresh(BatteryService.this, intent);
        }
    };

    static void start(Context context) {
        if (!RingWidget.isOnHomeScreen(context)) return;
        try {
            context.startForegroundService(new Intent(context, BatteryService.class));
        } catch (IllegalStateException e) {
            // Android won't allow a start from the background just now. The half-hourly update tries again.
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Keeps the ring up to date", NotificationManager.IMPORTANCE_MIN);
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        Notification note = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle("Battery Ring")
            .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(1, note);
        } catch (IllegalStateException e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!RingWidget.isOnHomeScreen(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!listening) {
            listening = true;
            registerReceiver(battery, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (listening) unregisterReceiver(battery);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

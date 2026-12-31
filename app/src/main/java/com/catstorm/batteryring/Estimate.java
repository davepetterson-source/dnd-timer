package com.catstorm.batteryring;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import java.time.Duration;

/**
 * How long the battery will last, or how long until it is full.
 * Android's own figure comes first. If the phone doesn't give one, it is worked out from the last few 1% changes.
 */
final class Estimate {
    static final int UNKNOWN = -1;
    private static final int KEEP = 12;

    private Estimate() {}

    static boolean pluggedIn(Intent battery) {
        return battery != null && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    /** Really taking charge: not full, and not being held at 80% by battery protection. */
    static boolean charging(Intent battery) {
        return pluggedIn(battery) && !full(battery)
            && battery.getIntExtra(BatteryManager.EXTRA_STATUS, 0) == BatteryManager.BATTERY_STATUS_CHARGING;
    }

    /** Minutes to full while charging, otherwise UNKNOWN. */
    static int toFull(Context context, Intent battery) {
        return charging(battery) ? minutes(context, battery) : UNKNOWN;
    }

    static boolean full(Intent battery) {
        return pluggedIn(battery) && (RingWidget.level(battery) >= 100
            || battery.getIntExtra(BatteryManager.EXTRA_STATUS, 0) == BatteryManager.BATTERY_STATUS_FULL);
    }

    /** Minutes left, or minutes to full when plugged in. UNKNOWN if there is nothing to go on yet. */
    static int minutes(Context context, Intent battery) {
        long ms = -1;
        if (pluggedIn(battery)) {
            // Plugged in but not filling, for example held at 80% by battery protection.
            if (battery.getIntExtra(BatteryManager.EXTRA_STATUS, 0) != BatteryManager.BATTERY_STATUS_CHARGING) return UNKNOWN;
            ms = context.getSystemService(BatteryManager.class).computeChargeTimeRemaining();
        } else if (Build.VERSION.SDK_INT >= 31) {
            Duration left = context.getSystemService(PowerManager.class).getBatteryDischargePrediction();
            if (left != null) ms = left.toMillis();
        }
        if (ms <= 0) ms = fromHistory(context, RingWidget.level(battery), pluggedIn(battery));
        return ms <= 0 ? UNKNOWN : (int) Math.max(1, Math.min(99 * 60 + 59, Math.round(ms / 60000.0)));
    }

    /** Notes the time of each change of level. Plugging in or unplugging starts again. */
    static void record(Context context, Intent battery) {
        int level = RingWidget.level(battery);
        if (level < 0) return;
        SharedPreferences store = context.getSharedPreferences("history", Context.MODE_PRIVATE);
        boolean plugged = pluggedIn(battery);
        String past = store.getBoolean("plugged", false) == plugged ? store.getString("changes", "") : "";
        String[] changes = past.isEmpty() ? new String[0] : past.split(",");
        if (changes.length > 0) {
            if (changes[changes.length - 1].endsWith(":" + level)) return;
            if (changes.length >= KEEP) past = past.substring(past.indexOf(',') + 1);
            past += ",";
        }
        store.edit().putBoolean("plugged", plugged).putString("changes", past + System.currentTimeMillis() + ":" + level).apply();
    }

    private static long fromHistory(Context context, int level, boolean plugged) {
        SharedPreferences store = context.getSharedPreferences("history", Context.MODE_PRIVATE);
        if (store.getBoolean("plugged", false) != plugged) return -1;
        String[] changes = store.getString("changes", "").split(",");
        // The first note is part-way through a percent, so it takes three to measure one whole step.
        if (changes.length < 3) return -1;
        String[] first = changes[1].split(":"), last = changes[changes.length - 1].split(":");
        long start = Long.parseLong(first[0]), end = Long.parseLong(last[0]);
        int moved = Integer.parseInt(last[1]) - Integer.parseInt(first[1]);
        if (!plugged) moved = -moved;
        if (moved <= 0 || end <= start) return -1;
        double perPercent = (end - start) / (double) moved;
        double total = perPercent * (plugged ? 100 - level : level);
        long since = Math.max(0, System.currentTimeMillis() - end);
        return (long) Math.max(60000, total - Math.min(since, perPercent));
    }
}

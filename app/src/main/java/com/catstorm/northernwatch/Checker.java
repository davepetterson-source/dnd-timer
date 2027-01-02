package com.catstorm.northernwatch;

import android.app.*;
import android.content.*;
import android.os.SystemClock;
import org.json.JSONObject;

/** Wakes about every 15 minutes, reads the alert level and notifies if wanted. */
public class Checker extends BroadcastReceiver {
    static final String STATUS = "https://aurorawatch-api.lancs.ac.uk/0.2/status/current-status.xml";
    static final String CHANNEL = "alerts";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("nw", Context.MODE_PRIVATE); }

    static void schedule(Context c) {
        PendingIntent p = PendingIntent.getBroadcast(c, 1, new Intent(c, Checker.class).setAction("check"),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 15 * 60_000L, p);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        schedule(c);
        PendingResult r = goAsync();
        new Thread(() -> {
            try { check(c); } catch (Exception e) { android.util.Log.w("NorthernWatch", e); }
            r.finish();
        }).start();
    }

    static void check(Context c) throws Exception {
        SharedPreferences p = prefs(c);
        int level = Rules.level(Net.get(STATUS));
        long now = System.currentTimeMillis(), since = now - p.getLong("lastTime", 0);
        int last = p.getInt("lastLevel", 0);
        android.util.Log.i("NorthernWatch", "woke: level " + level);
        if (level == 0 && since > Rules.REARM) { p.edit().putInt("lastLevel", 0).apply(); return; }
        boolean[] wanted = {false, p.getBoolean("yellow", false), p.getBoolean("amber", true), p.getBoolean("red", true)};
        int cloud = -1;
        try {
            String url = "https://api.open-meteo.com/v1/forecast?latitude=" + p.getFloat("lat", 54.28f)
                    + "&longitude=" + p.getFloat("lon", -0.40f) + "&current=cloud_cover";
            cloud = new JSONObject(Net.get(url)).getJSONObject("current").getInt("cloud_cover");
        } catch (Exception e) { android.util.Log.w("NorthernWatch", e); }
        android.util.Log.i("NorthernWatch", "check: level " + level + " cloud " + cloud);
        if (!Rules.notify(level, wanted, p.getBoolean("cloudFilter", true), cloud, last, since)) return;
        String[] titles = {"", "Yellow: minor geomagnetic activity", "Amber alert: possible aurora", "Red alert: aurora likely"};
        String text = "Look north from a dark spot." + (cloud < 0 ? "" : " Cloud at " + p.getString("town", "Scarborough") + " " + cloud + "%.");
        if (show(c, level, titles[level], text)) p.edit().putInt("lastLevel", level).putLong("lastTime", now).apply();
    }

    static boolean show(Context c, int level, String title, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Aurora alerts", NotificationManager.IMPORTANCE_HIGH));
        if (!nm.areNotificationsEnabled()) return false;
        int[] col = {0xff36e85a, 0xffffe438, 0xffff9f1a, 0xffff3030};
        nm.notify(1, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_wave).setColor(col[level])
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).build());
        return true;
    }
}

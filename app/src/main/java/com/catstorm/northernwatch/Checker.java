package com.catstorm.northernwatch;

import android.app.*;
import android.content.*;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

/** Wakes about every 15 minutes: checks the aurora level, then the sky for astronomy, and notifies if wanted. */
public class Checker extends BroadcastReceiver {
    static final String STATUS = "https://aurorawatch-api.lancs.ac.uk/0.2/status/current-status.xml";
    static final String CHANNEL = "alerts", SKY = "sky";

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
            try { checkSky(c); } catch (Exception e) { android.util.Log.w("NorthernWatch", e); }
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
        int[] col = {0xff36e85a, 0xffffe438, 0xffff9f1a, 0xffff3030};
        if (show(c, CHANNEL, col[level], titles[level], text)) p.edit().putInt("lastLevel", level).putLong("lastTime", now).apply();
    }

    /** Once a night, before 11pm: tell him when it is dark, clear and staying clear. */
    static void checkSky(Context c) throws Exception {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(new Date(now));
        float lat = p.getFloat("lat", 54.28f), lon = p.getFloat("lon", -0.40f);
        if (!p.getBoolean("clearSky", true) || hour < 12 || hour >= 23 || today.equals(p.getString("skyTold", ""))
                || !Rules.dark(lat, lon, now)) return;
        JSONObject j = new JSONObject(Net.get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                + "&current=cloud_cover&hourly=cloud_cover&forecast_hours=24&timeformat=unixtime"));
        JSONArray t = j.getJSONObject("hourly").getJSONArray("time"), v = j.getJSONObject("hourly").getJSONArray("cloud_cover");
        long[] times = new long[t.length()];
        int[] clouds = new int[t.length()];
        for (int i = 0; i < times.length; i++) { times[i] = t.getLong(i) * 1000; clouds[i] = v.isNull(i) ? 100 : v.getInt(i); }
        int cloud = j.getJSONObject("current").getInt("cloud_cover"), limit = p.getInt("skyCloud", 20);
        long until = Rules.clearUntil(now, cloud, times, clouds, limit, lat, lon);
        String end = new SimpleDateFormat("HH:mm", Locale.UK).format(new Date(until));
        android.util.Log.i("NorthernWatch", "sky: cloud " + cloud + " limit " + limit + " hours " + times.length + " clear until " + (until == 0 ? "-" : end));
        if (until != 0 && show(c, SKY, 0xff5aa9ff, "Clear sky tonight: telescope weather", p.getString("town", "Scarborough") + ": " + cloud
                + "% cloud and dark now. Forecast to stay clear until about " + end + ".")) p.edit().putString("skyTold", today).apply();
    }

    static boolean show(Context c, String channel, int colour, String title, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(channel, channel.equals(SKY) ? "Clear sky for astronomy" : "Aurora alerts", NotificationManager.IMPORTANCE_HIGH));
        if (!nm.areNotificationsEnabled()) return false;
        nm.notify(channel.equals(SKY) ? 2 : 1, new Notification.Builder(c, channel).setSmallIcon(R.drawable.ic_wave).setColor(colour)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).build());
        return true;
    }
}

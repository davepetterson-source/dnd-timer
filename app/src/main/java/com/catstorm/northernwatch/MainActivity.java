package com.catstorm.northernwatch;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.webkit.*;
import org.json.*;

public class MainActivity extends Activity {
    private WebView web;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xff0b0f16);
        getWindow().setNavigationBarColor(0xff0b0f16);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setTextZoom(100);
        web.setBackgroundColor(0xff0b0f16);
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                android.util.Log.i("NorthernWatchJS", m.messageLevel() + " " + m.message() + " line " + m.lineNumber());
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");
        setContentView(web);
        Checker.schedule(this);
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.evaluateJavascript("window.resumed&&resumed()", null);
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.goBack&&goBack()", r -> { if (!"true".equals(r)) finish(); });
    }

    class Bridge {
        @JavascriptInterface
        public void fetch(String id, String url) {
            new Thread(() -> {
                String text = "";
                boolean ok = true;
                try { text = Net.get(url); } catch (Exception e) { ok = false; android.util.Log.w("NorthernWatch", url + " " + e); }
                final String js = "onData(" + JSONObject.quote(id) + "," + ok + "," + JSONObject.quote(text) + ")";
                runOnUiThread(() -> web.evaluateJavascript(js, null));
            }).start();
        }

        @JavascriptInterface
        public String settings() {
            try {
                android.content.SharedPreferences p = Checker.prefs(MainActivity.this);
                return new JSONObject().put("yellow", p.getBoolean("yellow", false)).put("amber", p.getBoolean("amber", true))
                        .put("red", p.getBoolean("red", true)).put("cloudFilter", p.getBoolean("cloudFilter", true))
                        .put("town", p.getString("town", "Scarborough")).put("lat", p.getFloat("lat", 54.28f))
                        .put("lon", p.getFloat("lon", -0.40f))
                        .put("batteryOk", getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()))
                        .put("notifyOk", getSystemService(android.app.NotificationManager.class).areNotificationsEnabled())
                        .toString();
            } catch (JSONException e) { return "{}"; }
        }

        @JavascriptInterface
        public void flag(String key, boolean v) { Checker.prefs(MainActivity.this).edit().putBoolean(key, v).apply(); }

        @JavascriptInterface
        public void town(String name, float lat, float lon) {
            Checker.prefs(MainActivity.this).edit().putString("town", name).putFloat("lat", lat).putFloat("lon", lon).apply();
        }

        @JavascriptInterface
        public void share(String text) {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share"));
        }

        @JavascriptInterface
        public void open(String url) {
            if (url.startsWith("https://")) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        }

        @JavascriptInterface
        public void testAlert() { Checker.show(MainActivity.this, 2, "Test: amber alert", "This is what an aurora alert will look like."); }

        @JavascriptInterface
        public void allowBackground() {
            // Android shows nothing if this is already allowed, so open the app's own settings page instead.
            boolean on = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
            startActivity(new Intent(on ? Settings.ACTION_APPLICATION_DETAILS_SETTINGS : Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        }

        @JavascriptInterface
        public void allowNotifications() {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }
}

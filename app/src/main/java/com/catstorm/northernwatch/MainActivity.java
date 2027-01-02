package com.catstorm.northernwatch;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.PixelCopy;
import android.webkit.*;
import java.io.FileOutputStream;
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

    /** Takes a picture of the screen, down to the tabs, and offers it to other apps. */
    private void sharePicture(String text, int height) {
        int[] at = new int[2];
        web.getLocationInWindow(at);
        int w = web.getWidth(), h = Math.max(1, Math.min(height, web.getHeight()));
        Bitmap pic = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        PixelCopy.request(getWindow(), new Rect(at[0], at[1], at[0] + w, at[1] + h), pic, result -> {
            Intent send = new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text).setType("text/plain");
            if (result == PixelCopy.SUCCESS) try (FileOutputStream out = new FileOutputStream(ShareFile.file(this))) {
                pic.compress(Bitmap.CompressFormat.PNG, 100, out);
                Uri uri = ShareFile.uri(this);
                send.setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(ClipData.newRawUri("Aurora", uri));
            } catch (java.io.IOException e) { android.util.Log.w("NorthernWatch", e); }
            android.util.Log.i("NorthernWatch", "share: picture " + result + " " + w + "x" + h);
            startActivity(Intent.createChooser(send, "Share"));
        }, new Handler(Looper.getMainLooper()));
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
                        .put("clearSky", p.getBoolean("clearSky", true)).put("skyCloud", p.getInt("skyCloud", 20))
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
        public void skyCloud(int limit) { Checker.prefs(MainActivity.this).edit().putInt("skyCloud", limit).apply(); }

        @JavascriptInterface
        public void town(String name, float lat, float lon) {
            Checker.prefs(MainActivity.this).edit().putString("town", name).putFloat("lat", lat).putFloat("lon", lon).apply();
        }

        @JavascriptInterface
        public void share(String text, int height) { runOnUiThread(() -> sharePicture(text, height)); }

        @JavascriptInterface
        public void open(String url) {
            if (url.startsWith("https://")) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        }

        @JavascriptInterface
        public void testAlert() { Checker.show(MainActivity.this, Checker.CHANNEL, 0xffff9f1a, "Test: amber alert", "This is what an aurora alert will look like."); }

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

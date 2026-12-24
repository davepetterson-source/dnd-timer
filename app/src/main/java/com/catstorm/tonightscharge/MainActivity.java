package com.catstorm.tonightscharge;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONObject;

/** Shows the bundled Tonight's Charge dashboard (works offline; settings are kept in the WebView's storage). */
public class MainActivity extends Activity {

    private static final int BG = 0xFF030D13;
    private WebView web;
    private static final int SAVE_FILE = 1, OPEN_FILE = 2, BACKUP_FILE = 3;
    private static final int MAX_FILE = 5 * 1024 * 1024;
    private static final ExecutorService backups = Executors.newSingleThreadExecutor(); // one at a time, in order
    private static int toSaveCount = 0;
    private static String toSave = null;   // the log text waiting for a place to be saved

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        web = new WebView(this);
        web.setBackgroundColor(BG);
        web.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setTextZoom(100);
        ws.setBuiltInZoomControls(false);
        ws.setSupportZoom(false);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                return true;   // the dashboard never navigates anywhere
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Rates(), "NativeRates");
        web.addJavascriptInterface(new Files(), "NativeFiles");
        web.addJavascriptInterface(new Backup(), "NativeBackup");
        web.loadUrl(getString(R.string.start_url));
        setContentView(web);
    }

    /** Fetches the one GOV.UK rates page and hands the text to the dashboard. The address is fixed here. */
    private class Rates {
        @JavascriptInterface
        public void load() {
            new Thread(() -> {
                String text = "";
                String error = "";
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL("https://www.gov.uk/api/content/guidance/advisory-fuel-rates").openConnection();
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(15000);
                    c.setRequestProperty("Accept", "application/json");
                    int code = c.getResponseCode();
                    if (code != 200) throw new java.io.IOException("status " + code);
                    try (InputStream in = c.getInputStream()) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        text = out.toString("UTF-8");
                    }
                } catch (Exception e) {
                    error = String.valueOf(e.getMessage());
                } finally {
                    if (c != null) c.disconnect();
                }
                final String js = "window.ratesLoaded&&window.ratesLoaded(" + JSONObject.quote(text) + "," + JSONObject.quote(error) + ")";
                runOnUiThread(() -> web.evaluateJavascript(js, null));
            }).start();
        }
    }

    /** Journey log export and import. Android's own file screen picks the file, so no storage permission is needed. */
    private class Files {
        @JavascriptInterface
        public void save(String name, String text) {
            runOnUiThread(() -> {
                toSave = text;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("text/csv");
                i.putExtra(Intent.EXTRA_TITLE, name);
                ask(i, SAVE_FILE);
            });
        }

        @JavascriptInterface
        public void open() {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");   // phones label .csv files in different ways
                ask(i, OPEN_FILE);
            });
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("backup", MODE_PRIVATE);
    }

    /** Automatic backup: one file, picked once (Google Drive or anywhere else), rewritten after each change to the log. */
    private class Backup {
        @JavascriptInterface
        public String info() {
            SharedPreferences p = prefs();
            JSONObject j = new JSONObject();
            try {
                j.put("on", p.getString("uri", null) != null);
                j.put("where", p.getString("where", ""));
                j.put("count", p.getInt("count", 0));
                j.put("when", p.getLong("when", 0));
            } catch (Exception e) {
                return "{}";
            }
            return j.toString();
        }

        @JavascriptInterface
        public void start(String name, String text, int count) {
            runOnUiThread(() -> {
                toSave = text;
                toSaveCount = count;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("text/csv");
                i.putExtra(Intent.EXTRA_TITLE, name);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                ask(i, BACKUP_FILE);
            });
        }

        @JavascriptInterface
        public void write(String text, int count) {
            String at = prefs().getString("uri", null);
            if (at == null) return;
            backups.execute(() -> tell(BACKUP_FILE, "saved", put(Uri.parse(at), text, count)));
        }

        @JavascriptInterface
        public void stop() {
            forget();
        }
    }

    private void forget() {
        String at = prefs().getString("uri", null);
        prefs().edit().clear().commit();
        if (at == null) return;
        try {
            getContentResolver().releasePersistableUriPermission(Uri.parse(at), Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception e) {
            // already gone
        }
    }

    /** Replaces the whole backup file. Returns "" when it worked. */
    private String put(Uri uri, String text, int count) {
        String error = "";
        for (String mode : new String[] {"wt", "rwt"}) {   // both clear the old contents first
            try (OutputStream o = getContentResolver().openOutputStream(uri, mode)) {
                if (o == null) throw new java.io.IOException("could not open");
                o.write(text.getBytes("UTF-8"));
                o.flush();
                error = "";
            } catch (Exception e) {
                error = "failed: " + e.getMessage();
                continue;
            }
            prefs().edit().putInt("count", count).putLong("when", System.currentTimeMillis()).commit();
            return "";
        }
        return error;
    }

    private void backupPicked(Uri uri, Intent data) {
        final String text = toSave;
        final int count = toSaveCount;
        toSave = null;
        backups.execute(() -> {
            String error;
            try {
                if (text == null) throw new java.io.IOException("nothing to save");
                // keeps the right to write to this one file after the app is closed
                getContentResolver().takePersistableUriPermission(uri, data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
                error = put(uri, text, count);
                if (error.isEmpty()) {
                    String a = String.valueOf(uri.getAuthority());
                    prefs().edit().putString("uri", uri.toString()).putString("where", a.startsWith("com.google.android.apps.docs") ? "Google Drive" : "your chosen file").commit();
                }
            } catch (Exception e) {
                error = "not allowed: " + e.getMessage();
            }
            tell(BACKUP_FILE, "started", error);
        });
    }

    private void ask(Intent i, int code) {
        try {
            startActivityForResult(i, code);
        } catch (Exception e) {
            tell(code, "", "no file app");
        }
    }

    private void tell(int code, String text, String error) {
        final String fn = code == SAVE_FILE ? "fileSaved" : code == OPEN_FILE ? "fileOpened" : "backupDone";
        final String js = "window." + fn + "&&window." + fn + "(" + JSONObject.quote(text) + "," + JSONObject.quote(error) + ")";
        runOnUiThread(() -> web.evaluateJavascript(js, null));
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != SAVE_FILE && code != OPEN_FILE && code != BACKUP_FILE) return;
        final Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (uri == null) {
            tell(code, "", "cancelled");
            return;
        }
        if (code == BACKUP_FILE) {
            backupPicked(uri, data);
            return;
        }
        final String out = toSave;
        toSave = null;
        new Thread(() -> {
            String text = "";
            String error = "";
            try {
                if (code == SAVE_FILE) {
                    if (out == null) throw new java.io.IOException("nothing to save");
                    try (OutputStream o = getContentResolver().openOutputStream(uri, "wt")) {
                        if (o == null) throw new java.io.IOException("could not open");
                        o.write(out.getBytes("UTF-8"));
                    }
                } else {
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new java.io.IOException("could not open");
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            b.write(buf, 0, n);
                            if (b.size() > MAX_FILE) throw new java.io.IOException("too big");
                        }
                        text = b.toString("UTF-8");
                    }
                }
            } catch (Exception e) {
                error = String.valueOf(e.getMessage());
            }
            tell(code, text, error);
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.onResume();
        }
    }

    @Override
    protected void onPause() {
        if (web != null) {
            web.onPause();
        }
        super.onPause();
    }
}

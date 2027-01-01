package com.catstorm.staralign;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.*;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.WindowManager;
import java.util.Locale;

public class MainActivity extends Activity implements SensorEventListener, LocationListener, Screen.Taps {
    private SensorManager sensors;
    private LocationManager places;
    private SharedPreferences saved;
    private Screen screen;
    private final Handler hand = new Handler(Looper.getMainLooper());

    private final float[] acc = new float[3], mag = new float[3], rot = new float[9];
    private boolean haveAcc, haveMag, haveRotationSensor;
    private double sin, cos;                 // smoothed heading, magnetic
    private boolean haveDirection;
    private double zeroX, zeroY;             // the phone's own tilt error, degrees
    private int magAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH;
    private long accTime, rotTime, magTime, drawn, logged;

    private static final int NONE = 0, FIRST = 1, SECOND = 2, MEASURING = 3, CALIBRATE = 4, MESSAGE = 5;
    private int step = NONE, measuringFor;
    private boolean collecting;
    private double sumX, sumY, minX, maxX, minY, maxY, firstX, firstY, firstHeading;
    private int count;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sensors = getSystemService(SensorManager.class);
        places = getSystemService(LocationManager.class);
        saved = getSharedPreferences("star", MODE_PRIVATE);
        screen = new Screen(this, this);
        setContentView(screen);
        zeroX = saved.getFloat("zeroX", 0); zeroY = saved.getFloat("zeroY", 0);
        screen.zeroed = saved.contains("zeroX");
        if (saved.contains("lat")) place(saved.getFloat("lat", 0), saved.getFloat("lon", 0), 0);
        if (!allowed() && !saved.getBoolean("asked", false)) ask();
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void ask() {
        saved.edit().putBoolean("asked", true).apply();
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) { findPlace(); }

    @Override protected void onResume() {
        super.onResume();
        haveAcc = haveMag = haveDirection = false;
        listen(Sensor.TYPE_ACCELEROMETER); listen(Sensor.TYPE_MAGNETIC_FIELD);
        haveRotationSensor = listen(Sensor.TYPE_ROTATION_VECTOR);
        findPlace();
    }

    private boolean listen(int type) {
        Sensor s = sensors.getDefaultSensor(type);
        return s != null && sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override protected void onPause() {
        super.onPause();
        sensors.unregisterListener(this);
        places.removeUpdates(this);
        if (step == MEASURING) close();
    }

    // ---- Position: needed for true north and for the angle to aim at ----

    private void findPlace() {
        places.removeUpdates(this);
        if (allowed()) {
            Location best = null;
            for (String name : places.getProviders(true)) {
                try {
                    Location l = places.getLastKnownLocation(name);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                    if (!name.equals(LocationManager.PASSIVE_PROVIDER)) places.requestLocationUpdates(name, 5000, 50, this);
                } catch (SecurityException | IllegalArgumentException e) { Log.w("StarAlign", "no " + name); }
            }
            if (best != null) onLocationChanged(best);
        }
        header();
    }

    @Override public void onLocationChanged(Location l) {
        place(l.getLatitude(), l.getLongitude(), l.hasAltitude() ? l.getAltitude() : 0);
        saved.edit().putFloat("lat", (float) l.getLatitude()).putFloat("lon", (float) l.getLongitude()).apply();
        header();
    }
    @Override public void onProviderEnabled(String p) { header(); }
    @Override public void onProviderDisabled(String p) { header(); }
    @Override public void onStatusChanged(String p, int s, Bundle b) {}

    private void place(double lat, double lon, double height) {
        GeomagneticField g = new GeomagneticField((float) lat, (float) lon, (float) height, System.currentTimeMillis());
        screen.latitude = lat; screen.longitude = lon;
        screen.declination = g.getDeclination();
        screen.fieldExpected = g.getFieldStrength() / 1000;
        screen.hasPlace = true;
        header();
    }

    private void header() {
        if (screen.hasPlace) {
            double d = screen.declination;
            screen.header = String.format(Locale.UK, "%.2f\u00B0 %s   %.2f\u00B0 %s   \u2022   magnetic is %.1f\u00B0 %s of true",
                    Math.abs(screen.latitude), screen.latitude < 0 ? "S" : "N",
                    Math.abs(screen.longitude), screen.longitude < 0 ? "W" : "E", Math.abs(d), d < 0 ? "west" : "east");
        } else if (!allowed()) screen.header = "TAP HERE to allow location, for true north";
        else if (!places.isLocationEnabled()) screen.header = "TAP HERE to switch Location on";
        else screen.header = "Finding your position\u2026";
        screen.invalidate();
    }

    @Override public void headerTap() {
        if (!allowed()) {
            if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) ask();
            else startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
        } else if (!places.isLocationEnabled()) startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
    }

    /** Tap the heading: true or magnetic. Always opens on true, the one the mount needs. */
    @Override public void headingTap() {
        if (!screen.hasPlace) { headerTap(); return; }
        screen.showMagnetic = !screen.showMagnetic;
        screen.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        screen.invalidate();
    }

    // ---- Sensors ----

    private static double weight(long now, long before, double seconds) {
        return before == 0 ? 1 : 1 - Math.exp(-(now - before) / 1e9 / seconds);
    }

    @Override public void onSensorChanged(SensorEvent e) {
        switch (e.sensor.getType()) {
            case Sensor.TYPE_ACCELEROMETER: {
                double w = haveAcc ? weight(e.timestamp, accTime, .35) : 1;
                for (int i = 0; i < 3; i++) acc[i] += (float) (w * (e.values[i] - acc[i]));
                accTime = e.timestamp; haveAcc = true;
                if (collecting) collect(e.values);
                if (!haveRotationSensor && haveMag && SensorManager.getRotationMatrix(rot, null, acc, mag)) direction(e.timestamp);
                break;
            }
            case Sensor.TYPE_MAGNETIC_FIELD: {
                double w = haveMag ? weight(e.timestamp, magTime, .35) : 1;
                for (int i = 0; i < 3; i++) mag[i] += (float) (w * (e.values[i] - mag[i]));
                magTime = e.timestamp; haveMag = true;
                break;
            }
            case Sensor.TYPE_ROTATION_VECTOR:
                SensorManager.getRotationMatrixFromVector(rot, e.values);
                direction(e.timestamp);
                break;
        }
        show();
    }

    private void direction(long now) {
        double b = Math.toRadians(Aim.bearing(rot)), w = haveDirection ? weight(now, rotTime, .3) : 1;
        sin += w * (Math.sin(b) - sin); cos += w * (Math.cos(b) - cos);
        rotTime = now; haveDirection = true;
    }

    @Override public void onAccuracyChanged(Sensor s, int a) {
        if (s.getType() == Sensor.TYPE_MAGNETIC_FIELD) { magAccuracy = a; if (step == CALIBRATE) calibrateText(); }
    }

    private double heading() {
        return Aim.norm360(Math.toDegrees(Math.atan2(sin, cos)) + (screen.hasPlace ? screen.declination : 0));
    }

    private void show() {
        long now = SystemClock.uptimeMillis();
        if (now - drawn < 33 || !haveAcc) return;
        drawn = now;
        if (!screen.locked) {
            screen.altitude = Aim.tilt(acc[1], acc[0], acc[1], acc[2]) - zeroY;
            screen.sideTilt = Aim.tilt(acc[0], acc[0], acc[1], acc[2]) - zeroX;
            screen.hasHeading = haveDirection;
            screen.heading = heading();
            screen.hasField = haveMag;
            screen.field = Math.sqrt(mag[0] * mag[0] + mag[1] * mag[1] + mag[2] * mag[2]);
        }
        screen.compassPoor = magAccuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW;
        if (step == CALIBRATE) calibrateText();
        screen.invalidate();
        if (now - logged > 1000) {
            logged = now;  // local phone log, no position in it
            Log.i("StarAlign", String.format(Locale.UK, "heading=%.1f true=%b declination=%.2f altitude=%.2f side=%.2f field=%.1f metal=%b locked=%b zero=%.2f,%.2f step=%d cal=%s zerobtn=%s lock=%s a=%s b=%s shown=%.1f magnetic=%b head=%s",
                    screen.heading, screen.hasPlace, screen.declination, screen.altitude, screen.sideTilt, screen.field, screen.metalNear(), screen.locked,
                    zeroX, zeroY, step, screen.where("cal"), screen.where("zero"), screen.where("lock"), screen.where("a"), screen.where("b"), screen.shown(), screen.showMagnetic, screen.where("head")));
        }
    }

    // ---- Buttons ----

    private void panel(int newStep, int colour, String title, String text, String a, String b) {
        step = newStep;
        screen.panelTitle = title; screen.panelText = text; screen.panelA = a; screen.panelB = b; screen.panelColour = colour;
        screen.invalidate();
    }

    private void close() {
        step = NONE; collecting = false;
        hand.removeCallbacksAndMessages(null);
        screen.panelTitle = null;
        screen.invalidate();
    }

    @Override public void onBackPressed() { if (step != NONE) close(); else super.onBackPressed(); }

    @Override public void lock() {
        screen.locked = !screen.locked;
        screen.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        screen.invalidate();
    }

    @Override public void calibrate() { screen.locked = false; calibrateText(); }

    private void calibrateText() {
        String how = !haveMag ? "not found on this phone" : magAccuracy == 3 ? "good" : magAccuracy == 2 ? "fair" : "poor";
        String near = !haveMag ? "" : "\n\nMagnetic field: " + Math.round(screen.field) + " \u00B5T"
                + (screen.hasPlace ? (screen.metalNear() ? ", should be about " : ", normal is about ") + Math.round(screen.fieldExpected) : "");
        panel(CALIBRATE, magAccuracy >= 2 && !screen.metalNear() ? Screen.GREEN : Screen.AMBER, "Calibrate compass",
                "Hold the phone well away from metal and magnets, and wave it in a big figure of eight, turning your wrist as you go."
                + "\n\nCompass: " + how + near, "DONE", null);
    }

    @Override public void zero() {
        screen.locked = false;
        panel(FIRST, Screen.WHITE, "Zero the levels  1 of 2",
                "Lay the phone flat on a steady table, screen up. The table doesn't have to be level.\n\nTap MEASURE and let go.",
                "MEASURE", screen.zeroed ? "CLEAR ZERO" : "CANCEL");
    }

    @Override public void panel(int button) {
        if (step == FIRST) {
            if (button == 0) measure(FIRST);
            else {
                if (screen.zeroed) { zeroX = zeroY = 0; screen.zeroed = false; saved.edit().remove("zeroX").remove("zeroY").apply(); }
                close();
            }
        } else if (step == SECOND) { if (button == 0) measure(SECOND); else close(); }
        else if (step != MEASURING) close();
    }

    private void measure(int which) {
        measuringFor = which;
        panel(MEASURING, Screen.CYAN, "Measuring\u2026", "Hands off for three seconds.", null, null);
        hand.postDelayed(() -> {
            sumX = sumY = 0; count = 0; minX = minY = 99; maxX = maxY = -99; collecting = true;
        }, 1000);
        hand.postDelayed(this::measured, 3000);
    }

    private void collect(float[] v) {
        double x = Aim.tilt(v[0], v[0], v[1], v[2]), y = Aim.tilt(v[1], v[0], v[1], v[2]);
        sumX += x; sumY += y; count++;
        minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y);
    }

    private void fail(String why) { panel(MESSAGE, Screen.AMBER, "Not zeroed", why + "\n\nNothing has been changed.", "OK", null); }

    private void measured() {
        collecting = false;
        if (count < 10) { fail("The tilt sensor didn't answer."); return; }
        double x = sumX / count, y = sumY / count;
        if (maxX - minX > 2 || maxY - minY > 2) { fail("The phone moved while it was measuring. Lay it down and try again."); return; }
        if (Math.hypot(x, y) > 10 || acc[2] < 0) { fail("The phone needs to be lying flat, screen up."); return; }
        if (measuringFor == FIRST) {
            firstX = x; firstY = y; firstHeading = heading();
            panel(SECOND, Screen.WHITE, "Zero the levels  2 of 2",
                    "Now turn the phone half way round on the same spot, so the top points the opposite way.\n\nTap MEASURE and let go.",
                    "MEASURE", "CANCEL");
            return;
        }
        if (haveDirection && Math.abs(Aim.turn(firstHeading, heading())) < 120) {
            fail("It looks like the phone wasn't turned half way round. Start again, and spin it so the top points the other way."); return;
        }
        double ex = Aim.ownError(firstX, x), ey = Aim.ownError(firstY, y);
        if (Math.hypot(ex, ey) > 4) { fail("The two readings don't agree. Use the same spot both times."); return; }
        zeroX = ex; zeroY = ey; screen.zeroed = true;
        saved.edit().putFloat("zeroX", (float) ex).putFloat("zeroY", (float) ey).apply();
        panel(MESSAGE, Screen.GREEN, "Levels zeroed",
                String.format(Locale.UK, "Your phone was reading %.1f\u00B0 out. That is now taken off every reading.", Math.hypot(ex, ey)), "OK", null);
    }
}

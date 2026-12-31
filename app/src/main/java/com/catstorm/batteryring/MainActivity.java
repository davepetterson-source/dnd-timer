package com.catstorm.batteryring;

import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** One screen: the live ring and the two set-up buttons. */
public class MainActivity extends Activity {
    private ImageView ring, bolt;
    private ObjectAnimator pulse;
    private Button add, keep;

    private final BroadcastReceiver battery = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int level = RingWidget.level(intent);
            boolean charging = Estimate.charging(intent);
            int toFull = Estimate.toFull(context, intent);
            if (level >= 0) ring.setImageBitmap(Ring.draw(level, dp(240), charging, toFull));
            bolt.setImageResource(toFull < 0 ? R.drawable.bolt : R.drawable.bolt_small);
            bolt.setVisibility(charging ? View.VISIBLE : View.GONE);
            if (charging && !pulse.isStarted()) pulse.start();
            if (!charging) pulse.cancel();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xFF2C2B30);
        getWindow().setNavigationBarColor(0xFF2C2B30);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setPadding(dp(24), dp(24), dp(24), dp(24));
        page.setBackgroundColor(0xFF2C2B30);

        ring = new ImageView(this);
        bolt = new ImageView(this);
        bolt.setVisibility(View.GONE);
        pulse = ObjectAnimator.ofFloat(bolt, View.ALPHA, 1f, .2f).setDuration(900);
        pulse.setRepeatCount(ObjectAnimator.INFINITE);
        pulse.setRepeatMode(ObjectAnimator.REVERSE);
        FrameLayout dial = new FrameLayout(this);
        dial.addView(ring);
        dial.addView(bolt);
        page.addView(dial, new LinearLayout.LayoutParams(dp(240), dp(240)));

        add = button(page);
        add.setOnClickListener(v -> addWidget());
        keep = button(page);
        keep.setOnClickListener(v -> keepRunning());

        TextView note = new TextView(this);
        note.setText("No adverts, no tracking,\nno internet access.");
        note.setTextSize(14);
        note.setTextColor(0xFFB9B8BE);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, dp(28), 0, 0);
        page.addView(note);
        setContentView(page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        registerReceiver(battery, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        RingWidget.refresh(this);
        BatteryService.start(this);
        showState();
    }

    @Override
    protected void onPause() {
        unregisterReceiver(battery);
        pulse.cancel();
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) showState();
    }

    private void showState() {
        style(add, RingWidget.isOnHomeScreen(this), "Add to home screen", "On your home screen");
        add.setEnabled(!RingWidget.isOnHomeScreen(this));
        style(keep, unrestricted(), "Keep it running", "Allowed to keep running");
    }

    private void addWidget() {
        AppWidgetManager manager = getSystemService(AppWidgetManager.class);
        if (!manager.isRequestPinAppWidgetSupported()
            || !manager.requestPinAppWidget(new ComponentName(this, RingWidget.class), null, null)) {
            Toast.makeText(this, "Hold a blank part of your home screen, tap Widgets, then Battery Ring", Toast.LENGTH_LONG).show();
        }
    }

    private boolean unrestricted() {
        return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
    }

    /** Not allowed yet: the phone asks one yes/no question. Already allowed: say so, and offer the phone's list of apps. */
    @SuppressLint("BatteryLife")
    private void keepRunning() {
        if (unrestricted()) {
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("All done")
                .setMessage("Your phone already lets Battery Ring keep running. There is nothing else to set.")
                .setPositiveButton("OK", null)
                .setNeutralButton("Show the list", (dialog, which) -> openList())
                .show();
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            openList();
        }
    }

    /** The phone's list of every app and whether battery saving may stop it. */
    private void openList() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private Button button(LinearLayout page) {
        Button b = new Button(this);
        b.setAllCaps(false);
        // One line that shrinks to fit, whatever text size the phone is set to.
        b.setMaxLines(1);
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setAutoSizeTextTypeUniformWithConfiguration(8, 18, 1, TypedValue.COMPLEX_UNIT_SP);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(280), dp(56));
        size.topMargin = page.getChildCount() == 1 ? dp(40) : dp(14);
        page.addView(b, size);
        return b;
    }

    /** Green while there is something to do, quiet with a tick once it is done. */
    private void style(Button b, boolean done, String todo, String finished) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(28));
        shape.setColor(done ? 0xFF3A393F : 0xFF7EEC16);
        b.setBackground(shape);
        b.setTextColor(done ? 0xFFFFFFFF : 0xFF000000);
        b.setText(done ? "✓  " + finished : todo);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}

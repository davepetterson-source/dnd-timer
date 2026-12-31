package com.catstorm.batteryring;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;

/** Draws sample times with the app's real drawing code, for the test's screenshot. */
public class SamplesActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setPadding(0, 80, 0, 0);
        grid.setBackgroundColor(0xFF2C2B30);
        int size = getResources().getDisplayMetrics().widthPixels / 3;
        int[][] samples = {{76, 860, 0, 0}, {28, 245, 0, 0}, {60, 70, 1, 0}, {76, 45, 1, 0},
            {12, 8, 0, 0}, {50, -1, 0, 0}, {100, 0, 1, 1}, {88, 2908, 0, 0}};
        for (int[] s : samples) {
            ImageView view = new ImageView(this);
            view.setPadding(20, 20, 20, 20);
            view.setImageBitmap(Ring.drawTime(s[0], 480, s[1], s[2] == 1, s[3] == 1));
            grid.addView(view, size, size);
        }
        for (int[] s : new int[][] {{76, 45}, {28, 245}, {9, 648}, {99, -1}, {88, 5999}, {12, 8}}) {
            FrameLayout cell = new FrameLayout(this);
            cell.setPadding(20, 20, 20, 20);
            ImageView ring = new ImageView(this), bolt = new ImageView(this);
            ring.setImageBitmap(Ring.draw(s[0], 480, true, s[1]));
            bolt.setImageResource(s[1] < 0 ? R.drawable.bolt : R.drawable.bolt_small);
            cell.addView(ring);
            cell.addView(bolt);
            grid.addView(cell, size, size);
        }
        setContentView(grid);
        checkEveryTime();
    }

    /** Every time from 1 minute to 99h 59m, both labels, in the phone's font and some wider and narrower ones. */
    private void checkEveryTime() {
        String usual = Ring.family;
        for (String family : new String[] {usual, "sans-serif-condensed", "serif", "monospace", "casual"}) {
            Ring.family = family;
            ClashCheck c = new ClashCheck();
            for (int m = 1; m <= 99 * 60 + 59; m++) {
                c.check(m, false, false);
                c.check(m, true, false);
                c.checkCharging(m);
            }
            c.check(-1, false, false);
            c.check(-1, true, false);
            c.check(0, true, true);
            boolean ok = c.leastGap >= 6 && c.leastEdge >= 12;
            Log.i("RingCheck", (ok ? "CLEAR " : "CLASH ") + family + " smallest gap " + c.leastGap + " at " + c.gapAt
                + ", nearest to ring " + c.leastEdge + " at " + c.edgeAt);
        }
        Ring.family = usual;
        Log.i("RingCheck", "DONE");
    }
}

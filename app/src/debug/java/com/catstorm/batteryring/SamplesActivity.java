package com.catstorm.batteryring;

import android.app.Activity;
import android.os.Bundle;
import android.widget.GridLayout;
import android.widget.ImageView;

/** Draws sample times with the app's real drawing code, for the test's screenshot. */
public class SamplesActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        grid.setPadding(0, 80, 0, 0);
        grid.setBackgroundColor(0xFF2C2B30);
        int size = getResources().getDisplayMetrics().widthPixels / 2;
        int[][] samples = {{76, 860, 0, 0}, {28, 245, 0, 0}, {60, 70, 1, 0}, {76, 45, 1, 0},
            {12, 5, 0, 0}, {50, -1, 0, 0}, {100, 0, 1, 1}, {88, 1268, 0, 0}};
        for (int[] s : samples) {
            ImageView view = new ImageView(this);
            view.setPadding(20, 20, 20, 20);
            view.setImageBitmap(Ring.drawTime(s[0], 480, s[1], s[2] == 1, s[3] == 1));
            grid.addView(view, size, size);
        }
        setContentView(grid);
    }
}

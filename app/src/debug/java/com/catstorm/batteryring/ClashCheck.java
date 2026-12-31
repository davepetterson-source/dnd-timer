package com.catstorm.batteryring;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;

/** Stands in for the real canvas and measures the gaps between everything written on it. 900 units = the whole ring. */
class ClashCheck extends Canvas {
    private final List<RectF> boxes = new ArrayList<>();
    float leastGap = 999, leastEdge = 999;
    String gapAt = "", edgeAt = "";

    ClashCheck() {
        super(Bitmap.createBitmap(900, 900, Bitmap.Config.ALPHA_8));
    }

    @Override
    public void drawText(String text, float x, float y, Paint paint) {
        Path shape = new Path();
        paint.getTextPath(text, 0, text.length(), x, y, shape);
        shape.transform(getMatrix());
        RectF box = new RectF();
        shape.computeBounds(box, true);
        boxes.add(box);
        float[] pts = shape.approximate(1f);
        for (int i = 0; i < pts.length; i += 3) {
            float edge = Ring.INNER - (float) Math.hypot(pts[i + 1] - 450, pts[i + 2] - 450);
            if (edge < leastEdge) {
                leastEdge = edge;
                edgeAt = now;
            }
        }
    }

    private String now;

    /** The charging layout: the number above and the bolt below are drawn shapes at fixed places. */
    void checkCharging(int minutes) {
        now = Ring.family + " charging " + minutes / 60 + "h" + minutes % 60 + "m";
        boxes.clear();
        boxes.add(new RectF(315, 158, 585, 369));
        boxes.add(new RectF(390, 588, 510, 778));
        Ring.writeCharging(this, minutes);
        measure();
    }

    void check(int minutes, boolean toFull, boolean full) {
        now = Ring.family + " " + minutes / 60 + "h" + minutes % 60 + "m" + (toFull ? " to full" : " left");
        boxes.clear();
        Ring.writeTime(this, 0xFFFFFFFF, minutes, toFull, full);
        measure();
    }

    private void measure() {
        for (int a = 0; a < boxes.size(); a++) {
            for (int b = a + 1; b < boxes.size(); b++) {
                RectF p = boxes.get(a), q = boxes.get(b);
                float across = Math.max(p.left, q.left) - Math.min(p.right, q.right);
                float down = Math.max(p.top, q.top) - Math.min(p.bottom, q.bottom);
                float gap = Math.max(across, down);
                if (gap < leastGap) {
                    leastGap = gap;
                    gapAt = now;
                }
            }
        }
    }
}

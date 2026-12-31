package com.catstorm.batteryring;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** Draws the ring. Everything is laid out on a 900 x 900 grid and scaled to the size asked for. */
final class Ring {
    static final int ORANGE_AT = 30;
    static final int RED_AT = 15;

    private static final float C = 450, OUTER = 440, INNER = 354;
    /** Which segments (a to g) are lit for 0 to 9. */
    private static final String[] DIGITS = {
        "abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abcf", "abcdefg", "abcdfg"};

    private Ring() {}

    static Bitmap draw(int level, int px) {
        Bitmap bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.scale(px / 900f, px / 900f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        int lit = litColor(level);
        int unlit = level > ORANGE_AT ? 0xFF254606 : level > RED_AT ? 0xFF502E00 : 0xFF520C08;

        p.setColor(Color.BLACK);
        c.drawCircle(C, C, 449, p);
        p.setColor(unlit);
        c.drawCircle(C, C, OUTER, p);
        p.setColor(lit);
        RectF box = new RectF(C - OUTER, C - OUTER, C + OUTER, C + OUTER);
        if (level >= 100) c.drawCircle(C, C, OUTER, p);
        else if (level > 0) c.drawArc(box, -90, 3.6f * level, true, p);

        // 20 blocks of 5%, with heavier marks at 12, 3, 6 and 9 o'clock.
        for (int i = 0; i < 20; i++) {
            double a = Math.toRadians(i * 18 - 90);
            boolean quarter = i % 5 == 0;
            p.setColor(quarter ? Color.BLACK : i * 5 < level ? shade(lit) : shade(unlit));
            p.setStrokeWidth(quarter ? 18 : 11);
            float x = (float) Math.cos(a), y = (float) Math.sin(a);
            c.drawLine(C + 340 * x, C + 340 * y, C + OUTER * x, C + OUTER * y, p);
        }
        p.setColor(Color.BLACK);
        c.drawCircle(C, C, INNER, p);

        p.setColor(Color.WHITE);
        drawNumber(c, p, String.valueOf(level));
        return bmp;
    }

    /** The same ring with a time in the middle: two digits always, so the columns never move. */
    static Bitmap drawTime(int level, int px, int minutes, boolean toFull, boolean full) {
        Bitmap bmp = draw(level, px);
        Canvas c = new Canvas(bmp);
        c.scale(px / 900f, px / 900f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        c.drawCircle(C, C, INNER, p);

        Paint big = text(210, true), small = text(92, false), label = text(72, true);
        big.setColor(Color.WHITE);
        small.setColor(Color.WHITE);
        label.setColor(litColor(level));
        big.setTextAlign(Paint.Align.CENTER);
        label.setTextAlign(Paint.Align.CENTER);
        if (full) {
            c.drawText("FULL", C, C + 74, big);
            return bmp;
        }
        c.drawText(toFull ? "TO FULL" : "LEFT", C, 264, label);
        if (minutes < 0) {
            c.drawText("--", C, 560, big);
            return bmp;
        }
        float digit = 0;
        for (char n = '0'; n <= '9'; n++) digit = Math.max(digit, big.measureText(String.valueOf(n)));
        float gap = 20, wide = 2 * digit + gap + small.measureText("min");
        // Some phones have a wider font: shrink the block evenly rather than touch the ring.
        float fit = Math.min(1, 540 / wide);
        c.scale(fit, fit, C, 520);
        float x = C - wide / 2;
        if (minutes < 60) {
            row(c, big, small, x, 560, digit, gap, minutes, "min");
        } else {
            row(c, big, small, x, 470, digit, gap, minutes / 60, "hr");
            row(c, big, small, x, 678, digit, gap, minutes % 60, "min");
        }
        return bmp;
    }

    private static void row(Canvas c, Paint big, Paint small, float x, float y, float digit, float gap, int n, String unit) {
        c.drawText(String.valueOf(n / 10), x + digit / 2, y, big);
        c.drawText(String.valueOf(n % 10), x + digit * 1.5f, y, big);
        c.drawText(unit, x + 2 * digit + gap, y, small);
    }

    private static Paint text(float size, boolean bold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(bold ? Typeface.create("sans-serif", Typeface.BOLD) : Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setTextSize(size);
        return p;
    }

    private static int litColor(int level) {
        return level > ORANGE_AT ? 0xFF7EEC16 : level > RED_AT ? 0xFFFF9600 : 0xFFFF2D23;
    }

    private static int shade(int color) {
        return Color.rgb((int) (Color.red(color) * .37f), (int) (Color.green(color) * .37f), (int) (Color.blue(color) * .37f));
    }

    private static void drawNumber(Canvas c, Paint p, String s) {
        boolean three = s.length() > 2;
        float w = three ? 158 : 214, h = three ? 300 : 376, t = three ? 36 : 44, gap = three ? 30 : 52;
        float x = C - (s.length() * w + (s.length() - 1) * gap) / 2;
        // A leading 1 only lights the right-hand side of its digit, so shift to keep the number centred.
        if (s.charAt(0) == '1') x -= (w - t) / 2;
        float y = C - h / 2, half = t / 2, mid = y + h / 2;
        for (char ch : s.toCharArray()) {
            float l = x + half, r = x + w - half, top = y + half, bottom = y + h - half;
            for (char seg : DIGITS[ch - '0'].toCharArray()) {
                switch (seg) {
                    case 'a': bar(c, p, l, r, top, half, false); break;
                    case 'g': bar(c, p, l, r, mid, half, false); break;
                    case 'd': bar(c, p, l, r, bottom, half, false); break;
                    case 'f': bar(c, p, top, mid, l, half, true); break;
                    case 'b': bar(c, p, top, mid, r, half, true); break;
                    case 'e': bar(c, p, mid, bottom, l, half, true); break;
                    case 'c': bar(c, p, mid, bottom, r, half, true); break;
                }
            }
            x += w + gap;
        }
    }

    /** One pointed segment running from 'from' to 'to', centred on 'at'. */
    private static void bar(Canvas c, Paint p, float from, float to, float at, float half, boolean upright) {
        from += 4;
        to -= 4;
        float[][] pts = {{from, at}, {from + half, at - half}, {to - half, at - half}, {to, at}, {to - half, at + half}, {from + half, at + half}};
        Path path = new Path();
        for (int i = 0; i < pts.length; i++) {
            float px = upright ? pts[i][1] : pts[i][0], py = upright ? pts[i][0] : pts[i][1];
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        c.drawPath(path, p);
    }
}

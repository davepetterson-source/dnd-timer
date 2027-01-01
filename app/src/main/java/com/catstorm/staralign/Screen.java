package com.catstorm.staralign;

import android.content.Context;
import android.graphics.*;
import android.text.*;
import android.view.MotionEvent;
import android.view.View;
import java.util.Locale;

/** The whole display, drawn to fit any phone without scrolling. */
final class Screen extends View {
    static final int CYAN = 0xFF5CDFFF, GREEN = 0xFF6BF178, RED = 0xFFFF5A52, AMBER = 0xFFFFB84D;
    static final int SOFT = 0xFFB4C2CE, WHITE = 0xFFF2F7FA, NIGHT = 0xFF08101A, LINE = 0xFF3A4C5C;

    interface Taps { void headerTap(); void headingTap(); void calibrate(); void zero(); void lock(); void panel(int button); }

    // What to show. The activity fills these in.
    double heading, altitude, sideTilt, field, fieldExpected, latitude, longitude, declination;
    boolean hasHeading, hasPlace, hasField, locked, compassPoor, zeroed, showMagnetic;
    String header = "";
    String panelTitle, panelText, panelA, panelB;
    int panelColour = WHITE;

    private final Taps taps;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Bitmap arch, round, tube, bRound, bTube;
    private final RectF rHeader = new RectF(), rHeading = new RectF(), rCal = new RectF(), rZero = new RectF(), rLock = new RectF(),
            rA = new RectF(), rB = new RectF(), box = new RectF();
    private Path opening, rim;
    private float openR, openY;
    private float scale = 1, offX, offY;

    Screen(Context c, Taps t) {
        super(c);
        taps = t;
        arch = load(R.drawable.level_arc); round = load(R.drawable.level_round); tube = load(R.drawable.level_tube);
        bRound = load(R.drawable.bubble_round); bTube = load(R.drawable.bubble_tube);
        setBackgroundColor(NIGHT);
    }

    private Bitmap load(int id) { return BitmapFactory.decodeResource(getResources(), id); }

    private void text(Canvas c, String s, float x, float y, float size, int colour, Typeface f, float spacing, float glow) {
        tp.setTypeface(f); tp.setTextSize(size); tp.setColor(colour); tp.setLetterSpacing(spacing);
        tp.setTextAlign(Paint.Align.CENTER);
        float w = tp.measureText(s);
        if (w > 1020) tp.setTextSize(size * 1020 / w);
        if (glow > 0) tp.setShadowLayer(glow, 0, 0, (colour & 0xFFFFFF) | 0x99000000); else tp.clearShadowLayer();
        c.drawText(s, x, y, tp);
        tp.clearShadowLayer();
    }

    private void picture(Canvas c, Bitmap b, float cx, float cy, float w) {
        float h = w * b.getHeight() / b.getWidth();
        box.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF);
        c.drawBitmap(b, null, box, p);
    }

    private static String one(double d) {
        String s = String.format(Locale.UK, "%.1f", d);
        return s.equals("-0.0") ? "0.0" : s;
    }

    @Override protected void onDraw(Canvas c) {
        scale = Math.min(getWidth() / 1080f, getHeight() / 1740f);
        float h = getHeight() / scale;
        offX = (getWidth() - 1080 * scale) / 2; offY = 0;
        c.save();
        c.translate(offX, offY); c.scale(scale, scale);

        float extra = Math.min(h - 1740, 460);
        float top = (h - 1740 - extra) / 2;           // very tall screens: keep it together in the middle
        float R = 345 + Math.min(extra, 240) / 2;     // the dial takes the spare room first
        float gap = (extra - 2 * (R - 345)) / 6;
        float cx = 540, y = top;

        // Top line
        text(c, header, cx, y + 52, 34, hasPlace ? SOFT : AMBER, medium, .02f, 0);
        rHeader.set(0, y, 1080, y + 84);
        p.setColor(LINE); p.setStyle(Paint.Style.FILL);
        c.drawRect(60, y + 84, 1020, y + 86, p);
        y += 86 + gap;

        // Heading
        boolean trueNorth = hasPlace && !showMagnetic;
        double shown = shown();
        rHeading.set(0, y, 1080, y + 262);
        double pole = Aim.poleBearing(latitude), turn = Aim.turn(shown, pole);
        boolean onPole = hasPlace && hasHeading && Math.abs(turn) < 1;
        text(c, !hasPlace ? "MAGNETIC HEADING" : trueNorth ? "TRUE HEADING  \u2022  TAP FOR MAGNETIC" : "MAGNETIC HEADING  \u2022  TAP FOR TRUE", cx, y + 62, 36, trueNorth ? SOFT : AMBER, medium, .08f, 0);
        text(c, hasHeading ? Aim.whole(shown) + "\u00B0 " + Aim.compassPoint(shown) : "\u2013", cx, y + 180, 124,
                onPole ? GREEN : trueNorth ? CYAN : AMBER, medium, 0, 16);
        String hint = !hasHeading ? "No compass reading" : !hasPlace ? "Needs your position for true north"
                : !trueNorth && onPole ? "On magnetic " + (pole == 0 ? "north" : "south")
                : !trueNorth ? "True " + (pole == 0 ? "north" : "south") + " is at " + Aim.whole(pole - declination) + "\u00B0 magnetic"
                : onPole ? "On " + (pole == 0 ? "true north" : "true south")
                : "Turn " + (turn < 0 ? "left " : "right ") + Math.max(1, Math.round(Math.abs(turn))) + "\u00B0";
        text(c, hint, cx, y + 236, 38, onPole ? GREEN : WHITE, medium, 0, 0);
        y += 262 + gap;
        p.setColor(LINE); p.setStyle(Paint.Style.FILL);
        c.drawRect(290, y, 790, y + 2, p);
        y += gap;

        // Altitude
        double target = Math.abs(latitude), lift = target - altitude;
        boolean onAlt = hasPlace && Math.abs(lift) < .25;
        text(c, hasPlace ? "ALTITUDE  \u2022  AIM FOR " + one(target) + "\u00B0" : "ALTITUDE", cx, y + 60, 36, SOFT, medium, .08f, 0);
        text(c, (altitude >= .05 ? "+" : "") + one(altitude) + "\u00B0", cx, y + 178, 124, onAlt ? GREEN : CYAN, medium, 0, 16);
        if (hasPlace) text(c, onAlt ? "On your latitude" : (lift > 0 ? "Raise " : "Lower ") + one(Math.abs(lift)) + "\u00B0",
                cx, y + 234, 38, onAlt ? GREEN : WHITE, medium, 0, 0);
        y += 258 + gap + 34;

        dial(c, cx, y + R, R, onPole, pole, onAlt, target);
        y += 2 * R + 24 + gap;

        // Long level: side to side
        float tw = 620, th = tw * tube.getHeight() / tube.getWidth();
        picture(c, tube, cx, y + th / 2, tw);
        float k = tw / 1152f, dx = (float) Math.max(-371, Math.min(371, sideTilt * 57)) * k;
        float bw = 238 * k, bh = bw * bTube.getHeight() / bTube.getWidth();
        picture(c, bTube, cx + dx, y + 33 * k + bh / 2, bw);
        boolean flat = Math.abs(sideTilt) < .25;
        text(c, "SIDE TO SIDE  " + one(Math.abs(sideTilt)) + "\u00B0", cx, y + th + 42, 32, flat ? GREEN : SOFT, medium, .04f, 0);
        y += th + 66 + gap;

        button(c, rCal, 60, y, 310, "CALIBRATE", compassPoor ? AMBER : WHITE, false);
        button(c, rZero, 390, y, 300, zeroed ? "ZERO \u2713" : "ZERO", WHITE, false);
        button(c, rLock, 710, y, 310, locked ? "LOCKED" : "LOCK", locked ? NIGHT : WHITE, locked);

        // Bottom line: is anything magnetic upsetting the compass?
        boolean metal = metalNear();
        String foot = !hasField ? "" : Math.round(field) + " \u00B5T"
                + (!hasPlace ? " magnetic field" : metal ? " \u2022 METAL OR MAGNET NEAR (should be " + Math.round(fieldExpected) + ")"
                : " \u2022 magnetic field normal");
        text(c, foot, cx, y + 104 + 50, 32, metal ? RED : SOFT, medium, 0, 0);

        if (panelTitle != null) panel(c, h);
        c.restore();
    }

    /** The heading on show: true, or magnetic when he has tapped to switch (or there is no position yet). */
    double shown() { return Aim.norm360(hasPlace && showMagnetic ? heading - declination : heading); }

    boolean metalNear() { return hasField && hasPlace && Math.abs(field - fieldExpected) > 10; }

    private void dial(Canvas c, float cx, float cy, float R, boolean onPole, double pole, boolean onAlt, double target) {
        // Pointer fixed at the top: the way the top of the phone is facing
        Path t = new Path();
        t.moveTo(cx, cy - R + 2); t.lineTo(cx - 20, cy - R - 30); t.lineTo(cx + 20, cy - R - 30); t.close();
        p.setStyle(Paint.Style.FILL); p.setColor(onPole ? GREEN : WHITE);
        c.drawPath(t, p);

        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6); p.setColor(onPole ? GREEN : hasPlace && showMagnetic ? AMBER : CYAN);
        p.setShadowLayer(14, 0, 0, onPole ? 0x996BF178 : hasPlace && showMagnetic ? 0x99FFB84D : 0x995CDFFF);
        c.drawCircle(cx, cy, R, p);
        p.clearShadowLayer();

        // The card turns so that N always lies towards north
        c.save();
        c.rotate((float) -(hasHeading ? shown() : 0), cx, cy);
        for (int d = 0; d < 360; d += 5) {
            boolean big = d % 30 == 0;
            p.setColor(big ? WHITE : 0xFF6C7E8C); p.setStrokeWidth(big ? 5 : 3);
            c.drawLine(cx, cy - R * .965f, cx, cy - R * (big ? .895f : .925f), p);
            if (d % 90 == 0) text(c, "NESW".substring(d / 90, d / 90 + 1), cx, cy - R * .77f, R * .125f,
                    d == (int) pole && hasPlace && (onPole || !showMagnetic) ? GREEN : WHITE, medium, 0, 0);
            c.rotate(5, cx, cy);
        }
        c.restore();

        // Arch: a fixed window. The numbered dial turns behind it.
        float u = R / 900;
        box.set(cx - 630 * u, cy - 630 * u, cx + 630 * u, cy - 108 * u);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF);
        c.drawBitmap(arch, null, box, p);
        window(cx, cy, R);
        if (onAlt) {  // on your latitude: the rim lights up like the compass ring
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6); p.setColor(GREEN);
            p.setShadowLayer(14, 0, 0, 0x996BF178);
            c.drawPath(rim, p);
            p.clearShadowLayer();
        }
        c.save();
        c.clipPath(window(cx, cy, R));
        for (int d = -90; d <= 90; d++) {
            float a = (float) Aim.dialAngle(d, altitude);
            if (Math.abs(a) > 82) continue;
            c.save();
            c.rotate(a, cx, cy);
            p.setStyle(Paint.Style.STROKE); p.setColor(0xFF12222E);
            p.setStrokeWidth(d % 10 == 0 ? 4f : 2.2f);
            c.drawLine(cx, cy - R * .48f, cx, cy - R * (d % 10 == 0 ? .545f : d % 5 == 0 ? .531f : .512f), p);
            if (d % 10 == 0) text(c, (d < 0 ? "\u2212" : "") + Math.abs(d), cx, cy - R * .562f, R * .088f, 0xFF12222E, medium, 0, 0);
            c.restore();
        }
        c.restore();
        // Fixed red arrow: read the angle here
        p.setStyle(Paint.Style.STROKE); p.setColor(0xFFE0202C); p.setStrokeWidth(R * .013f);
        c.drawLine(cx, cy - R * .465f, cx, cy - R * .55f, p);
        Path a = new Path();
        a.moveTo(cx, cy - R * .468f); a.lineTo(cx - R * .062f, cy - R * .375f); a.lineTo(cx + R * .062f, cy - R * .375f); a.close();
        p.setStyle(Paint.Style.FILL); p.setColor(0xFFFF4646);
        c.drawPath(a, p);
        float at = (float) Aim.dialAngle(target, altitude);
        if (hasPlace && Math.abs(at) <= 64.8f) {  // green arrow at your latitude, turning with the dial
            c.save();
            c.rotate(at, cx, cy);
            Path m = new Path();
            float q = R * .698f;
            m.moveTo(cx, cy - q); m.lineTo(cx - 11, cy - q - 17); m.lineTo(cx + 11, cy - q - 17); m.close();
            p.setStyle(Paint.Style.FILL); p.setColor(GREEN);
            c.drawPath(m, p);
            c.restore();
        }

        // Round level, for the tripod: inner ring 2 degrees, outer ring 4
        float rr = R * .35f, ry = cy + R * .14f;
        picture(c, round, cx, ry, 2 * rr);
        double f = rr / 512, px = sideTilt * 71 * f, py = -altitude * 71 * f, far = Math.hypot(px, py), lim = 328 * f;
        if (far > lim) { px *= lim / far; py *= lim / far; }
        picture(c, bRound, cx + (float) px, ry + (float) py, (float) (236 * f));
        boolean level = Math.hypot(sideTilt, altitude) < .35;
        text(c, "FLAT LEVEL", cx, ry + rr + R * .085f, R * .068f, level ? GREEN : SOFT, medium, .04f, 0);
    }

    /** The see-through part of the arch, inside its rim. Worked out once per size. */
    private Path window(float cx, float cy, float R) {
        if (opening == null || openR != R || openY != cy) {
            Path line = new Path();
            line.addArc(new RectF(cx - .575f * R, cy - .575f * R, cx + .575f * R, cy + .575f * R), -90 - 64.8f, 129.6f);
            Paint w = new Paint(Paint.ANTI_ALIAS_FLAG);
            w.setStyle(Paint.Style.STROKE); w.setStrokeCap(Paint.Cap.ROUND); w.setStrokeWidth(.184f * R);
            opening = new Path(); w.getFillPath(line, opening);
            w.setStrokeWidth(.226f * R);
            rim = new Path(); w.getFillPath(line, rim);
            openR = R; openY = cy;
        }
        return opening;
    }

    private void button(Canvas c, RectF r, float x, float y, float w, String s, int colour, boolean filled) {
        r.set(x, y, x + w, y + 104);
        p.setStyle(Paint.Style.FILL); p.setColor(filled ? GREEN : 0xFF13212E);
        c.drawRoundRect(r, 52, 52, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3);
        p.setColor(filled ? GREEN : colour == AMBER ? AMBER : 0xFF4A6072);
        c.drawRoundRect(r, 52, 52, p);
        text(c, s, r.centerX(), y + 65, 36, colour, medium, .04f, 0);
    }

    private void panel(Canvas c, float h) {
        p.setStyle(Paint.Style.FILL); p.setColor(0xD9000000);
        c.drawRect(-2000, 0, 3000, h + 10, p);
        tp.setTypeface(regular); tp.setTextSize(44); tp.setColor(WHITE); tp.setLetterSpacing(0); tp.setTextAlign(Paint.Align.LEFT);
        StaticLayout l = StaticLayout.Builder.obtain(panelText, 0, panelText.length(), tp, 820).setLineSpacing(8, 1).build();
        float ph = 150 + l.getHeight() + 200, y = (h - ph) / 2;
        box.set(60, y, 1020, y + ph);
        p.setColor(0xFF13212E); c.drawRoundRect(box, 48, 48, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(LINE); c.drawRoundRect(box, 48, 48, p);
        text(c, panelTitle, 540, y + 92, 52, panelColour, medium, 0, 0);
        tp.setTypeface(regular); tp.setTextSize(44); tp.setColor(WHITE); tp.setLetterSpacing(0); tp.setTextAlign(Paint.Align.LEFT);
        c.save(); c.translate(130, y + 136); l.draw(c); c.restore();
        float by = y + ph - 144;
        rA.setEmpty(); rB.setEmpty();
        if (panelB == null) { if (panelA != null) button(c, rA, 300, by, 480, panelA, WHITE, false); }
        else { button(c, rB, 110, by, 410, panelB, WHITE, false); button(c, rA, 560, by, 410, panelA, NIGHT, true); }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) return true;
        if (e.getAction() != MotionEvent.ACTION_UP) return super.onTouchEvent(e);
        float x = (e.getX() - offX) / scale, y = (e.getY() - offY) / scale;
        if (panelTitle != null) {
            if (rA.contains(x, y)) { performClick(); taps.panel(0); }
            else if (rB.contains(x, y)) { performClick(); taps.panel(1); }
        } else if (rCal.contains(x, y)) { performClick(); taps.calibrate(); }
        else if (rZero.contains(x, y)) { performClick(); taps.zero(); }
        else if (rLock.contains(x, y)) { performClick(); taps.lock(); }
        else if (rHeading.contains(x, y)) { performClick(); taps.headingTap(); }
        else if (rHeader.contains(x, y)) { performClick(); taps.headerTap(); }
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }

    String where(String b) {  // for the automatic test: where to tap
        RectF r = b.equals("cal") ? rCal : b.equals("zero") ? rZero : b.equals("lock") ? rLock : b.equals("a") ? rA : b.equals("head") ? rHeading : rB;
        int[] o = new int[2]; getLocationOnScreen(o);
        return Math.round(o[0] + offX + r.centerX() * scale) + "," + Math.round(o[1] + offY + r.centerY() * scale);
    }
}

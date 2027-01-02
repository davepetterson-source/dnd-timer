package com.catstorm.northernwatch;

public class RulesTest {
    static int n;
    static void eq(Object a, Object b) { n++; if (!a.equals(b)) throw new AssertionError("check " + n + ": " + a + " != " + b); }
    public static void main(String[] x) {
        boolean[] w = {false, false, true, true};
        eq(Rules.level("<site_status status_id=\"amber\"/>"), 2);
        eq(Rules.level("nonsense"), -1);
        eq(Rules.notify(1, w, true, 10, 0, 0), false);            // yellow switched off
        eq(Rules.notify(2, w, true, 10, 0, 0), true);             // amber, clear sky
        eq(Rules.notify(2, w, true, 80, 0, 0), false);            // cloudy
        eq(Rules.notify(2, w, false, 80, 0, 0), true);            // cloud filter off
        eq(Rules.notify(2, w, true, -1, 0, 0), true);             // cloud unknown
        eq(Rules.notify(2, w, true, 10, 2, 60_000L), false);      // already told
        eq(Rules.notify(3, w, true, 10, 2, 60_000L), true);       // gone up to red
        eq(Rules.notify(2, w, true, 10, 2, 7 * 3600_000L), true); // hours later
        double la = 54.28, lo = -.4;
        long day = 1798848000000L, hr = 3600_000L;                 // 2 January 2027, midnight
        eq(Rules.dark(la, lo, day + 12 * hr), false);              // midday
        eq(Rules.dark(la, lo, day + 16 * hr + hr / 2), false);     // dusk, not dark yet
        eq(Rules.dark(la, lo, day + 18 * hr), true);               // winter evening
        eq(Rules.dark(la, lo, 1813622400000L - 2 * hr), false);    // 10pm GMT at midsummer
        double noon = Rules.sunHeight(la, lo, day + 12 * hr);
        eq(noon > 12 && noon < 13.5, true);                        // about 12.8 degrees at noon in early January
        long now = day + 19 * hr + hr / 6;                         // 19:10
        long[] t = new long[14]; int[] c = new int[14];
        for (int i = 0; i < 14; i++) { t[i] = day + (19 + i) * hr; c[i] = 10; }
        eq(Rules.clearUntil(now, 10, t, c, 20, la, lo), day + 30 * hr); // clear all night: stops at dawn, 06:00
        c[5] = 21;
        eq(Rules.clearUntil(now, 10, t, c, 20, la, lo), day + 23 * hr); // clouds over at midnight
        eq(Rules.clearUntil(now, 20, t, c, 20, la, lo), day + 23 * hr); // exactly on the limit counts
        eq(Rules.clearUntil(now, 21, t, c, 20, la, lo), 0L);       // too cloudy now
        eq(Rules.clearUntil(now, -1, t, c, 20, la, lo), 0L);       // cloud unknown
        eq(Rules.clearUntil(now, 10, t, c, 25, la, lo), day + 30 * hr); // a looser limit
        c[2] = 60;
        eq(Rules.clearUntil(now, 10, t, c, 20, la, lo), 0L);       // only a short gap
        eq(Rules.clearUntil(day + 13 * hr, 0, t, c, 50, la, lo), 0L); // daytime
        System.out.println(n + " rule checks passed");
    }
}

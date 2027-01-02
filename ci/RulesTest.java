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
        System.out.println(n + " rule checks passed");
    }
}

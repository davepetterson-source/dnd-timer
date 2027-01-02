package com.catstorm.northernwatch;

/** When to notify. Levels: 0 green, 1 yellow, 2 amber, 3 red. */
final class Rules {
    static final long REPEAT = 6 * 3600_000L, REARM = 2 * 3600_000L;

    /** cloud is a percentage, or -1 if unknown (then it never holds an alert back). */
    static boolean notify(int level, boolean[] wanted, boolean cloudFilter, int cloud,
                          int lastLevel, long sinceLast) {
        if (level < 1 || !wanted[level]) return false;
        if (cloudFilter && cloud >= 50) return false;
        return level > lastLevel || sinceLast > REPEAT;
    }

    static int level(String xml) {
        String[] names = {"green", "yellow", "amber", "red"};
        for (int i = 0; i < 4; i++) if (xml.contains("status_id=\"" + names[i] + "\"")) return i;
        return -1;
    }
}

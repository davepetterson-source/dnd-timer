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

    /** Dark enough for a telescope: the Sun at least 12 degrees down. */
    static boolean dark(double lat, double lon, long ms) { return sunHeight(lat, lon, ms) < -12; }

    /** Height of the Sun in degrees (same sums as sunAlt in index.html). */
    static double sunHeight(double lat, double lon, long ms) {
        double r = Math.PI / 180, d = ms / 86400000.0 - 10957.5;
        double g = (357.529 + .98560028 * d) * r, q = 280.459 + .98564736 * d;
        double l = (q + 1.915 * Math.sin(g) + .02 * Math.sin(2 * g)) * r, e = (23.439 - .00000036 * d) * r;
        double ra = Math.atan2(Math.cos(e) * Math.sin(l), Math.cos(l)), dec = Math.asin(Math.sin(e) * Math.sin(l));
        double h = ((18.697374558 + 24.06570982441908 * d) % 24 * 15 + lon) * r - ra;
        return Math.asin(Math.sin(lat * r) * Math.sin(dec) + Math.cos(lat * r) * Math.cos(dec) * Math.cos(h)) / r;
    }

    /** How long the sky stays dark and within the cloud limit. 0 unless that is at least two hours from now.
     *  times are the forecast hours in milliseconds, clouds the percentage for each. */
    static long clearUntil(long now, int cloudNow, long[] times, int[] clouds, int limit, double lat, double lon) {
        if (cloudNow < 0 || cloudNow > limit || !dark(lat, lon, now)) return 0;
        long end = 0;
        for (int i = 0; i < times.length; i++) {
            if (times[i] <= now) continue;
            if (clouds[i] > limit || !dark(lat, lon, times[i])) break;
            end = times[i];
        }
        return end - now >= 2 * 3600_000L ? end : 0;
    }

    static int level(String xml) {
        String[] names = {"green", "yellow", "amber", "red"};
        for (int i = 0; i < 4; i++) if (xml.contains("status_id=\"" + names[i] + "\"")) return i;
        return -1;
    }
}

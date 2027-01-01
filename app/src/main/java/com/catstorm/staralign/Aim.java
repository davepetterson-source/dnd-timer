package com.catstorm.staralign;

/** The sums, with nothing from Android in them so they can be tested on their own. */
final class Aim {
    private Aim() {}

    static double norm360(double d) { d %= 360; return d < 0 ? d + 360 : d; }

    /** Signed shortest turn from one bearing to another: + is clockwise (right). */
    static double turn(double from, double to) { return norm360(to - from + 180) - 180; }

    /** Bearing of the top of the phone, from Android's 3x3 phone-to-world matrix. */
    static double bearing(float[] r) { return norm360(Math.toDegrees(Math.atan2(r[1], r[4]))); }

    /** Angle of one phone axis above horizontal, from the resting accelerometer. */
    static double tilt(double axis, double x, double y, double z) {
        double g = Math.sqrt(x * x + y * y + z * z);
        return g < 1e-6 ? 0 : Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, axis / g))));
    }

    /** Bearing of the pole you align to: north above the equator, south below it. */
    static double poleBearing(double latitude) { return latitude < 0 ? 180 : 0; }

    /** Measured twice, turned half way round between: the table cancels out, leaving the phone's own error. */
    static double ownError(double first, double second) { return (first + second) / 2; }

    /** How far round the window a mark sits, in degrees clockwise from the red arrow. The dial turns 2.4 degrees per degree of tilt. */
    static double dialAngle(double mark, double altitude) { return (mark - altitude) * 2.4; }

    static String compassPoint(double b) {
        String[] p = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return p[(int) Math.round(norm360(b) / 45) % 8];
    }

    static int whole(double b) { return (int) Math.round(norm360(b)) % 360; }
}

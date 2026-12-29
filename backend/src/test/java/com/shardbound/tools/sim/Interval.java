package com.shardbound.tools.sim;

import java.util.Locale;

/** A measured value and the range the true one lies in with 95 % confidence. */
record Interval(double value, double low, double high) {

    private static final double Z = 1.96;

    /** The share of {@code hits} in {@code runs}, in percent, with Wilson's interval: it also holds near 0 and 100 %. */
    static Interval share(long hits, long runs) {
        double p = hits / (double) runs;
        double z2 = Z * Z;
        double centre = (p + z2 / (2 * runs)) / (1 + z2 / runs);
        double half = Z / (1 + z2 / runs) * Math.sqrt(p * (1 - p) / runs + z2 / (4.0 * runs * runs));
        return new Interval(100 * p, 100 * Math.max(0, centre - half), 100 * Math.min(1, centre + half));
    }

    /** The mean of the values, with the normal interval of a mean. */
    static Interval mean(double[] values) {
        double mean = 0;
        for (double v : values) {
            mean += v / values.length;
        }
        double squares = 0;
        for (double v : values) {
            squares += (v - mean) * (v - mean);
        }
        double half = values.length < 2 ? 0 : Z * Math.sqrt(squares / (values.length - 1) / values.length);
        return new Interval(mean, mean - half, mean + half);
    }

    /** Whether the range reaches over a border, so that these runs cannot say on which side the truth lies. */
    boolean straddles(double border) {
        return low < border && border < high;
    }

    /** For example "78.4 % (75.8–80.8)". */
    String percent() {
        return String.format(Locale.ROOT, "%.1f %% (%.1f–%.1f)", value, low, high);
    }

    /** For example "1.28 (1.24–1.32)". */
    String number() {
        return String.format(Locale.ROOT, "%.2f (%.2f–%.2f)", value, low, high);
    }
}

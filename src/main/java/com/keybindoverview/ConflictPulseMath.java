package com.keybindoverview;

/** Pure time-driven envelope for the keyboard-view conflict light wave (no MC dependency). */
public final class ConflictPulseMath {
    public static final long PERIOD_MS = 5000L;
    public static final long ACTIVE_MS = 1200L;
    public static final long PEAK_MS = 420L;
    public static final long MAX_PHASE_DELAY_MS = 320L;
    public static final long SHEEN_START_MS = 150L;
    public static final long SHEEN_END_MS = 1110L;
    public static final double BAND_HALF_WIDTH = 0.10;

    private ConflictPulseMath() {}

    public static double clampX(double normalizedX) {
        if (Double.isNaN(normalizedX)) return 0.0;
        return Math.max(0.0, Math.min(1.0, normalizedX));
    }

    public static long delayMs(double normalizedX) {
        return Math.round(clampX(normalizedX) * MAX_PHASE_DELAY_MS);
    }

    public static long phaseMs(long nowMs, double normalizedX) {
        return Math.floorMod(nowMs - delayMs(normalizedX), PERIOD_MS);
    }

    public static float intensity(long nowMs, double normalizedX) {
        long phase = phaseMs(nowMs, normalizedX);
        if (phase >= ACTIVE_MS) return 0f;
        double value;
        if (phase < PEAK_MS) {
            value = smootherstep(phase / (double) PEAK_MS);
        } else {
            value = 1.0 - smootherstep((phase - PEAK_MS) / (double) (ACTIVE_MS - PEAK_MS));
        }
        return (float) Math.max(0.0, Math.min(1.0, value));
    }

    public static float sheenProgress(long nowMs, double normalizedX) {
        long phase = phaseMs(nowMs, normalizedX);
        if (phase < SHEEN_START_MS || phase >= SHEEN_END_MS) return -1f;
        return (float) ((phase - SHEEN_START_MS) / (double) (SHEEN_END_MS - SHEEN_START_MS));
    }

    public static float sheenAlpha(long nowMs, double normalizedX) {
        float p = sheenProgress(nowMs, normalizedX);
        if (p < 0f) return 0f;
        double window = Math.sin(Math.PI * p);
        return (float) (window * window * intensity(nowMs, normalizedX));
    }

    public static double bandCenterFraction(double progress) {
        return -0.25 + 1.5 * progress;
    }

    public static double smootherstep(double t) {
        double u = Math.max(0.0, Math.min(1.0, t));
        return u * u * u * (u * (u * 6.0 - 15.0) + 10.0);
    }
}
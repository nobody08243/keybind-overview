package com.keybindoverview;

/** Frame-rate-independent, single-pass text marquee with readable pauses at both ends. */
public final class IndexMarquee {
    public static final long START_DWELL_MS = 900L;
    public static final long END_DWELL_MS = 1100L;
    public static final float PIXELS_PER_SECOND = 28f;

    private IndexMarquee() {}

    /** Short text never moves. Long text starts at its left edge and reveals the rest. */
    public static int offset(int textWidth, int viewportWidth, long elapsedMs) {
        int overflow = textWidth - viewportWidth;
        if (overflow <= 0 || viewportWidth <= 0) return 0;
        long travelMs = Math.max(1L, Math.round(overflow * 1000.0 / PIXELS_PER_SECOND));
        long cycleMs = START_DWELL_MS + travelMs + END_DWELL_MS;
        long t = Math.floorMod(Math.max(0L, elapsedMs), cycleMs);
        if (t <= START_DWELL_MS) return 0;
        if (t >= START_DWELL_MS + travelMs) return overflow;
        return Math.min(overflow, Math.round((t - START_DWELL_MS) * PIXELS_PER_SECOND / 1000f));
    }
}

package com.keybindoverview;

/**
 * Pure-Java continuous smooth-scroll state (no Minecraft classes, unit-test friendly).
 * Wheel input only advances target; rendering reads current, which glides exponentially
 * toward target using real frame delta time (clamped) and never overshoots.
 */
public final class SmoothScroll {
    /** Time constant tau in ms: ~90% of a step completes at tau*ln(10) ~= 92 ms. */
    public static final double TAU_MILLIS = 40.0;
    public static final double SNAP_EPSILON = 0.05;
    public static final long MAX_DT_MILLIS = 100L;
    public static final double DEFAULT_STEP_LINES = 1.5;

    private double target;
    private double current;
    private double maxScroll;
    private long lastUpdateMillis = Long.MIN_VALUE;

    public SmoothScroll() {}

    public void setMaxScroll(double max) {
        maxScroll = Math.max(0.0, max);
        target = clamp(target, 0.0, maxScroll);
        current = clamp(current, 0.0, maxScroll);
    }

    public void setBounds(int contentHeight, int viewportHeight) {
        setMaxScroll((double) Math.max(0, contentHeight - viewportHeight));
    }

    /** wheelDelta uses Minecraft wheel sign convention: positive wheelDelta scrolls up. */
    public void onWheel(double wheelDelta, double stepPixels) {
        target = clamp(target - wheelDelta * stepPixels, 0.0, maxScroll);
    }

    public void scrollByPixels(double deltaPixels) {
        target = clamp(target + deltaPixels, 0.0, maxScroll);
    }

    public void ensureIndexVisible(int index, int rowHeight, int viewportHeight) {
        if (index < 0 || rowHeight <= 0) return;
        double rowTop = index * (double) rowHeight;
        double rowBottom = rowTop + rowHeight;
        double t = target;
        if (rowTop < t) t = rowTop;
        else if (rowBottom > t + viewportHeight) t = rowBottom - viewportHeight;
        target = clamp(t, 0.0, maxScroll);
    }

    public double update(long nowMillis) {
        if (lastUpdateMillis == Long.MIN_VALUE) {
            lastUpdateMillis = nowMillis;
            return current;
        }
        long dtMs = Math.max(0L, Math.min(MAX_DT_MILLIS, nowMillis - lastUpdateMillis));
        lastUpdateMillis = nowMillis;
        double factor = 1.0 - Math.exp(-dtMs / TAU_MILLIS);
        current += (target - current) * factor;
        if (Math.abs(target - current) < SNAP_EPSILON) current = target;
        current = clamp(current, 0.0, maxScroll);
        return current;
    }

    /** Immediate jump without rubber-banding (scrollbar thumb drag, hard reset). */
    public void setImmediate(double pos) {
        double v = clamp(pos, 0.0, maxScroll);
        target = v;
        current = v;
    }

    public double current() { return current; }
    public double target() { return target; }
    public double maxScroll() { return maxScroll; }
    public long lastUpdateMillis() { return lastUpdateMillis; }

    /** Logical Y of row start; Math.round keeps spacing exactly rowHeight apart and text crisp. */
    public static int rowScreenY(int viewportTop, int rowHeight, int rowIndex, double scrollPos) {
        return viewportTop + (int) Math.round(rowIndex * (double) rowHeight - scrollPos);
    }

    /** Exact inverse of rowScreenY for any pixel position. */
    public static int rowIndexAt(double mouseY, int viewportTop, int rowHeight, double scrollPos) {
        if (rowHeight <= 0) return -1;
        int row = (int) Math.floor((mouseY - viewportTop + scrollPos) / rowHeight);
        while (rowScreenY(viewportTop, rowHeight, row + 1, scrollPos) <= mouseY) row++;
        while (rowScreenY(viewportTop, rowHeight, row, scrollPos) > mouseY) row--;
        return row;
    }

    public static int firstDrawnIndex(double scrollPos, int rowHeight, int totalRows) {
        if (totalRows <= 0 || rowHeight <= 0) return 0;
        return Math.max(0, Math.min(totalRows - 1, (int) Math.floor(scrollPos / rowHeight) - 1));
    }

    public static int lastDrawnExclusive(double scrollPos, int rowHeight, int viewportHeight, int totalRows) {
        if (totalRows <= 0 || rowHeight <= 0) return 0;
        int end = (int) Math.ceil((scrollPos + Math.max(0, viewportHeight)) / rowHeight) + 1;
        return Math.max(0, Math.min(totalRows, end));
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
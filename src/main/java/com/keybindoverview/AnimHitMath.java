package com.keybindoverview;

/** Pure shared slide/scale offset and inverse mapping so drawing and hit tests agree. */
public final class AnimHitMath {
    private AnimHitMath() {}

    public static float clamp01(float t) {
        return t < 0f ? 0f : (t > 1f ? 1f : t);
    }

    /** Slide offset for an eased entrance progress value: starts at startOffsetPx and settles to 0. */
    public static float slideOffset(float easedProgress, float startOffsetPx) {
        return (1f - clamp01(easedProgress)) * startOffsetPx;
    }

    /** Position after applying the shared offset (render space). */
    public static double toDrawnX(double baseX, double offsetX) {
        return baseX + offsetX;
    }

    /** Inverse of toDrawnX: converts a screen-space cursor coordinate back to base space. */
    public static double toLocalX(double screenX, double offsetX) {
        return screenX - offsetX;
    }
}

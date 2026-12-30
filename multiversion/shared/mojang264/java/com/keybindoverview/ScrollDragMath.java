package com.keybindoverview;

/** Pixel-accurate scrollbar thumb hit testing and offset-preserving drag calculations. */
final class ScrollDragMath {
    private ScrollDragMath() {}

    static boolean inside(double value, double start, double length) {
        return value >= start && value <= start + length;
    }

    static double grabOffset(double mouseY, double thumbY, double thumbHeight) {
        return clamp(mouseY - thumbY, 0.0, Math.max(0.0, thumbHeight));
    }

    static double scrollForDrag(double mouseY, double trackY, int trackHeight, int thumbHeight,
                                int maxScroll, double grabOffset) {
        int travel = Math.max(0, trackHeight - thumbHeight);
        if (maxScroll <= 0 || travel == 0) return 0.0;
        double thumbY = mouseY - grabOffset;
        double fraction = clamp((thumbY - trackY) / travel, 0.0, 1.0);
        return fraction * maxScroll;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}

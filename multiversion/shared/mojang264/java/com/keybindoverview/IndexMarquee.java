package com.keybindoverview;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Frame-rate-independent, seamless clipped marquee with hover locking. */
public final class IndexMarquee {
    static final long START_DWELL_MS = 700L;
    static final int GAP_PX = 18;
    static final float PIXELS_PER_SECOND = 18f;

    private IndexMarquee() {}

    /** Offset within a repeated [text + fixed gap] cycle, with one initial reading pause. */
    public static int offset(int textWidth, int viewportWidth, long elapsedMs) {
        if (textWidth <= viewportWidth || viewportWidth <= 0) return 0;
        int period = period(textWidth);
        long movingMs = Math.max(0L, elapsedMs - START_DWELL_MS);
        long travelled = (long) (movingMs * PIXELS_PER_SECOND / 1000.0);
        return (int) Math.floorMod(travelled, (long) period);
    }

    /** The next copy starts only after the full text and this fixed blank gap have passed. */
    public static int period(int textWidth) {
        return Math.max(1, textWidth + GAP_PX);
    }

    /**
     * Keeps absolute time out of the widgets. Hovering freezes the current window; leaving hover
     * resumes from that exact window instead of jumping or depending on rendered frame count.
     */
    public static final class Clock {
        private boolean initialized;
        private boolean hovering;
        private long startMs;
        private long lastElapsedMs;
        private long frozenElapsedMs;

        public int offset(int textWidth, int viewportWidth, long nowMs, boolean hovered) {
            if (textWidth <= viewportWidth || viewportWidth <= 0) {
                reset();
                return 0;
            }
            if (!initialized) {
                initialized = true;
                startMs = nowMs;
                lastElapsedMs = 0L;
            }
            if (hovered) {
                if (!hovering) {
                    // Freeze the last frame actually shown, not a later, never-rendered offset.
                    frozenElapsedMs = lastElapsedMs;
                    hovering = true;
                }
                return IndexMarquee.offset(textWidth, viewportWidth, frozenElapsedMs);
            }
            if (hovering) {
                startMs = nowMs - frozenElapsedMs;
                hovering = false;
            }
            lastElapsedMs = Math.max(0L, nowMs - startMs);
            return IndexMarquee.offset(textWidth, viewportWidth, lastElapsedMs);
        }

        public void reset() {
            initialized = false;
            hovering = false;
            startMs = 0L;
            lastElapsedMs = 0L;
            frozenElapsedMs = 0L;
        }
    }

    /** Draw the complete source string, clipping only its fixed visible viewport. */
    public static void draw(GuiGraphics g, Font font, String text, int left, int top, int width,
                            int color, boolean shadow, long nowMs, boolean hovered, Clock clock) {
        int viewportWidth = Math.max(0, width);
        int textWidth = font.width(text);
        int offset = clock.offset(textWidth, viewportWidth, nowMs, hovered);
        if (textWidth <= viewportWidth || viewportWidth <= 0) {
            if (viewportWidth > 0) g.drawString(font, text, left, top, color, shadow);
            return;
        }
        g.enableScissor(left, top - 1, left + viewportWidth, top + font.lineHeight + 1);
        int period = period(textWidth);
        g.drawString(font, text, left - offset, top, color, shadow);
        g.drawString(font, text, left - offset + period, top, color, shadow);
        g.disableScissor();
    }
}

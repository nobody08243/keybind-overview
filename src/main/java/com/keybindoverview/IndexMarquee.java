package com.keybindoverview;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Frame-rate-independent, clipped marquee with readable pauses and hover locking. */
public final class IndexMarquee {
    static final long START_DWELL_MS = 700L;
    static final long END_DWELL_MS = 900L;
    static final float PIXELS_PER_SECOND = 48f;

    private IndexMarquee() {}

    /** Distance of the full string's left edge to the left of its fixed viewport. */
    public static int offset(int textWidth, int viewportWidth, long elapsedMs) {
        int overflow = textWidth - viewportWidth;
        if (overflow <= 0 || viewportWidth <= 0) return 0;
        long travelMs = Math.max(1L, Math.round(overflow * 1000.0 / PIXELS_PER_SECOND));
        long cycleMs = START_DWELL_MS + travelMs + END_DWELL_MS;
        long t = Math.floorMod(Math.max(0L, elapsedMs), cycleMs);
        if (t <= START_DWELL_MS) return 0;
        if (t >= START_DWELL_MS + travelMs) return overflow;
        long travelled = Math.round((t - START_DWELL_MS) * PIXELS_PER_SECOND / 1000.0);
        return (int) Math.min(overflow, Math.max(0L, travelled));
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
        g.drawString(font, text, left - offset, top, color, shadow);
        g.disableScissor();
    }
}

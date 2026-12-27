package com.keybindoverview;

import net.minecraft.class_156;

/**
 * Tiny animation helpers.
 *
 * <p>Compatibility rules followed by every screen in this mod (so GUI/optimisation mods
 * such as Sodium, Iris, ImmediatelyFast, SmoothGUI, Blur, Zoomify or FerriteCore cannot be
 * broken by them):
 * <ul>
 *   <li>{@code renderBackground()} is never called by hand - {@code Screen.render()} already
 *       does it once, and a second blur pass crashes with SmoothGUI/Blur installed;</li>
 *   <li>only {@link net.minecraft.class_332} drawing calls are used - no
 *       {@code RenderSystem} shader/state changes and no direct GL calls, which is what
 *       Iris/Sodium/ImmediatelyFast hook into;</li>
 *   <li>every {@code pose().pushMatrix()} is paired with {@code popMatrix()} in the same
 *       method, and scales are clamped away from 0 so no degenerate matrix reaches the
 *       renderer;</li>
 *   <li>scissor is never enabled/disabled by these screens, so no other mod's scissor stack
 *       can be left unbalanced;</li>
 *   <li>once an animation has finished the per-frame cost is a single long comparison.</li>
 * </ul>
 */
public final class Anim {

    private static long lastFrameMs = 0;

    private Anim() {}

    /** 0 = off, 1 = fast, 2 = normal. */
    public static int mode() {
        return KeybindColors.animMode();
    }

    public static boolean enabled() {
        return KeybindColors.animMode() != 0;
    }

    /** Scales a duration by the animation mode (0 when animations are off). */
    public static long dur(long ms) {
        int m = KeybindColors.animMode();
        if (m == 0) return 0;
        return m == 1 ? Math.max(1, ms / 2) : ms;
    }

    /**
     * Call once per frame. Returns true when the last frame was so slow that an entrance
     * animation would look like a blank screen - callers then jump straight to the end state.
     */
    public static boolean lowFrameRate() {
        long now = class_156.method_658();
        long prev = lastFrameMs;
        lastFrameMs = now;
        if (prev == 0) return false; // first sample has no previous frame to compare against
        return now - prev > 90;
    }

    public static float clamp01(float t) {
        return t < 0f ? 0f : (t > 1f ? 1f : t);
    }

    /** 0..1 progress of a timer that started at {@code startMs} and lasts {@code durMs}. */
    public static float progress(long startMs, long nowMs, long durMs) {
        if (durMs <= 0) return 1f;
        return clamp01((nowMs - startMs) / (float) durMs);
    }

    public static float easeOutCubic(float t) {
        t = clamp01(t);
        float i = 1f - t;
        return 1f - i * i * i;
    }

    public static float easeOutQuint(float t) {
        t = clamp01(t);
        float i = 1f - t;
        return 1f - i * i * i * i * i;
    }

    public static float easeInOutCubic(float t) {
        t = clamp01(t);
        return t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    /** Slight overshoot - used for the keycap pop-in. */
    public static float easeOutBack(float t) {
        t = clamp01(t);
        float c1 = 1.70158f;
        float c3 = c1 + 1f;
        float i = t - 1f;
        return 1f + c3 * i * i * i + c1 * i * i;
    }

    /** Multiplies the alpha channel of an ARGB colour. */
    public static int alpha(int argb, float a) {
        int al = (int) (((argb >>> 24) & 0xFF) * clamp01(a));
        return (al << 24) | (argb & 0x00FFFFFF);
    }

    /** Never returns a scale below 0.01 - a zero scale produces a degenerate matrix. */
    public static float safeScale(float s) {
        return s < 0.01f ? 0.01f : s;
    }

    /** In/out transition shared by every screen: fade on entry, fade on exit, then switch. */
    public static final class Transition {
        private final long inMs;
        private final long outMs;
        private final long inStart = class_156.method_658();
        private boolean closing = false;
        private long outStart = 0;
        private Runnable onDone = null;

        public Transition(long inMs, long outMs) {
            this.inMs = inMs;
            this.outMs = outMs;
        }

        private boolean disabled() {
            return KeybindColors.animMode() == 0;
        }

        public boolean closing() {
            return closing;
        }

        public void startClose(Runnable done) {
            if (closing) return;
            closing = true;
            outStart = class_156.method_658();
            onDone = done;
            if (disabled()) {
                // no exit animation: swap on the next tick
                outStart = class_156.method_658() - outMs - 1;
            }
        }

        /**
         * Call at the top of render() and from the input handlers.
         *
         * @return true when the pending screen switch just happened (stop drawing)
         */
        public boolean tick() {
            if (!closing) return false;
            if (class_156.method_658() - outStart < outMs) return false;
            closing = false;
            Runnable r = onDone;
            onDone = null;
            if (r != null) r.run();
            return true;
        }

        public float in() {
            if (disabled()) return 1f;
            return easeOutCubic(progress(inStart, class_156.method_658(), dur(inMs)));
        }

        public float out() {
            if (!closing) return 0f;
            if (disabled()) return 1f;
            return clamp01((class_156.method_658() - outStart) / (float) dur(outMs));
        }

        /** 1 = fully visible, 0 = fully gone. */
        public float visibility() {
            return in() * (1f - out());
        }

        /** Screen-space dark overlay used to fade widgets that cannot be animated directly. */
        public int overlayArgb() {
            float v = visibility();
            if (v >= 0.999f) return 0;
            return ((int) ((1f - v) * 150)) << 24 | 0x0A0C14;
        }
    }
}

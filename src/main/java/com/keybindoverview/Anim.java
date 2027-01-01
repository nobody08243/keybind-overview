package com.keybindoverview;

import net.minecraft.util.Util;

/**
 * Tiny animation helpers.
 *
 * <p>Compatibility rules followed by every screen in this mod (so GUI/optimisation mods
 * such as Sodium, Iris, ImmediatelyFast, SmoothGUI, Blur, Zoomify or FerriteCore cannot be
 * broken by them):
 * <ul>
 *   <li>{@code renderBackground()} is never called by hand. The framework calls it exactly
 *       once per frame (renderWithTooltipAndSubtitles), so overriding it and delegating to
 *       super keeps a single blur pass - a second one breaks SmoothGUI/Blur;</li>
 *   <li>only {@link net.minecraft.client.gui.GuiGraphics} drawing calls are used - no
 *       {@code RenderSystem} shader/state changes and no direct GL calls, which is what
 *       Iris/Sodium/ImmediatelyFast hook into;</li>
 *   <li>every {@code pose().pushMatrix()} is paired with {@code popMatrix()} in the same
 *       method, and scales are clamped away from 0 so no degenerate matrix reaches the
 *       renderer;</li>
 *   <li>scissor is never enabled/disabled by these screens, so no other mod's scissor stack
 *       can be left unbalanced;</li>
 *   <li>settled channels do no exponential or colour work, and entrance timers reduce to
 *       a single long comparison once they have finished.</li>
 * </ul>
 */
public final class Anim {

    private Anim() {}

    /**
     * Animations are mandatory: there is no on/off switch, no speed setting and no
     * low-frame-rate escape hatch. These helpers stay only so call sites read the same.
     */
    public static boolean enabled() {
        return true;
    }

    /** Identity - kept so every duration call site goes through one place. */
    public static long dur(long ms) {
        return ms;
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

    /** Frame-rate-independent exponential approach. The target may change at any time. */
    public static float damp(float current, float target, float response, float dtSeconds) {
        if (current == target) return target;
        if (response <= 0f) return target;
        if (dtSeconds <= 0f) return current;
        float next = target + (current - target) * (float) Math.exp(-response * dtSeconds);
        return Math.abs(target - next) < 0.0001f ? target : next;
    }

    /** Gentle 0..1 cosine pulse; period is in real milliseconds, not frames. */
    public static float pulse(long nowMs, long periodMs) {
        if (periodMs <= 0) return 0.5f;
        double phase = (nowMs % periodMs) * (Math.PI * 2.0 / periodMs);
        return (float) (0.5 - 0.5 * Math.cos(phase));
    }

    /** Shared enter/exit envelope for transient messages. */
    public static float window(long nowMs, long startMs, long endMs, long inMs, long outMs) {
        if (endMs <= startMs || nowMs < startMs || nowMs >= endMs) return 0f;
        float enter = inMs <= 0L ? 1f : easeOutCubic(progress(startMs, nowMs, inMs));
        float exit = outMs <= 0L ? 1f : 1f - easeInOutCubic(progress(endMs - outMs, nowMs, outMs));
        return clamp01(Math.min(enter, exit));
    }

    /** Small reusable animation channel; no allocations after construction. */
    public static final class Channel {
        private float value;
        private long lastMs;

        public Channel(float initial) {
            this(initial, Util.getMillis());
        }

        /** Deterministic constructor for tests and injected clocks. */
        public Channel(float initial, long nowMs) {
            this.value = initial;
            this.lastMs = nowMs;
        }

        public float update(float target, long nowMs, float response) {
            long elapsed = nowMs - lastMs;
            lastMs = nowMs;
            if (value == target || elapsed <= 0L) return value;
            value = damp(value, target, response, elapsed / 1000f);
            return value;
        }

        public float value() {
            return value;
        }

        public void snap(float value, long nowMs) {
            this.value = value;
            this.lastMs = nowMs;
        }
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
        private final long inStart = Util.getMillis();
        private boolean closing = false;
        private long outStart = 0;
        private Runnable onDone = null;

        public Transition(long inMs, long outMs) {
            this.inMs = inMs;
            this.outMs = outMs;
        }

        public boolean closing() {
            return closing;
        }

        public void startClose(Runnable done) {
            if (closing) return;
            closing = true;
            outStart = Util.getMillis();
            onDone = done;
        }

        /**
         * Call at the top of render() and from the input handlers.
         *
         * @return true when the pending screen switch just happened (stop drawing)
         */
        public boolean tick() {
            if (!closing) return false;
            if (Util.getMillis() - outStart < outMs) return false;
            closing = false;
            Runnable r = onDone;
            onDone = null;
            if (r != null) { try { r.run(); } catch (RuntimeException e) { LogSanitizer.warn(com.mojang.logging.LogUtils.getLogger(), "Transition callback failed", e); } }
            return true;
        }

        public float in() {
            return easeOutCubic(progress(inStart, Util.getMillis(), inMs));
        }

        public float out() {
            if (!closing) return 0f;
            return clamp01((Util.getMillis() - outStart) / (float) outMs);
        }

        /** 1 = fully visible, 0 = fully gone. */
        public float visibility() {
            return in() * (1f - easeInOutCubic(out()));
        }

        /** Pointer input is accepted only once the animated layout has reached its final pose. */
        public boolean inputReady() {
            return !closing() && visibility() >= 0.9999f;
        }

        /** Screen-space dark overlay used to fade widgets that cannot be animated directly. */
        public int overlayArgb() {
            float v = visibility();
            if (v >= 0.999f) return 0;
            return ((int) ((1f - v) * 150)) << 24 | 0x0A0C14;
        }
    }
}

package com.keybindoverview;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure math for the 1.7.13 narrow, closed, four-side breathing rainbow ring:
 * - total band thickness BAND_PX = 3px (3 layers of 1px, outer to inner), interior >= 3px never drawn;
 * - each layer is a closed ring partitioned into exact non-overlapping 1px edge strips (no full-width cross bars);
 * - breath period PERIOD_MS = 2000ms (cosine smooth), outer alpha breathes in [0.42, 0.92];
 * - slow hue drift HUE_PERIOD_MS = 3600ms, neighbour stagger STAGGER_STEP_MS = 120ms.
 */
public final class ConflictHaloMath {
    public static final long HUE_PERIOD_MS = 3600L;
    public static final long PERIOD_MS = 2000L;
    public static final int STAGGER_STEP_MS = 120;
    public static final int BAND_PX = 3;
    public static final float OUTER_ALPHA_MIN = 0.42f;
    public static final float OUTER_ALPHA_MAX = 0.92f;
    public static final int SEGMENTS_PER_SIDE = 16;

    public static final float[] LAYER_WEIGHTS = {1.0f, 0.62f, 0.30f};

    private ConflictHaloMath() {}

    public record Strip(int x, int y, int width, int height, int argb, int layer) {
        public int right() { return x + width; }
        public int bottom() { return y + height; }
        public boolean contains(int px, int py) { return px >= x && px < right() && py >= y && py < bottom(); }
    }

    public static long staggerMs(int keyIndex) {
        return Math.floorMod((long) keyIndex * STAGGER_STEP_MS, PERIOD_MS);
    }

    public static int staggerIndex(String saveKey) {
        return Math.floorMod(saveKey == null ? 0 : saveKey.hashCode(), 16);
    }

    public static long phaseMs(long nowMs, int keyIndex) {
        return Math.floorMod(nowMs + (long) Math.floorMod(keyIndex, 16) * STAGGER_STEP_MS, PERIOD_MS);
    }

    /** Smooth cosine breath envelope in [0, 1]: 0 at period start, 1 at half period. */
    public static float intensity(long nowMs, int keyIndex) {
        double p = phaseMs(nowMs, keyIndex) / (double) PERIOD_MS;
        double b = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * p);
        float out = (float) b;
        return Float.isNaN(out) ? 0f : Math.max(0f, Math.min(1f, out));
    }

    /** Outermost ring alpha in [0.42, 0.92]. */
    public static float outerAlpha(long nowMs, int keyIndex) {
        return OUTER_ALPHA_MIN + (OUTER_ALPHA_MAX - OUTER_ALPHA_MIN) * intensity(nowMs, keyIndex);
    }

    public static float layerAlpha(int layer, float outerAlpha) {
        if (layer < 0 || layer >= BAND_PX) return 0f;
        float w = LAYER_WEIGHTS[layer] * Math.max(0f, Math.min(1f, outerAlpha));
        return Math.max(0f, Math.min(1f, w));
    }

    public static float hueDeg(long nowMs, double perimeterT) {
        double hue = (nowMs * 360.0 / HUE_PERIOD_MS) + perimeterT * 360.0;
        hue = ((hue % 360.0) + 360.0) % 360.0;
        return (float) hue;
    }

    public static double perimeterT(int side, double fractionAlongSide) {
        double f = fractionAlongSide < 0 ? 0 : Math.min(1.0, fractionAlongSide);
        double base = switch (side) {
            case 0 -> 0.0;
            case 1 -> 0.25;
            case 2 -> 0.5;
            default -> 0.75;
        };
        return (base + f * 0.25) % 1.0;
    }
    public static int hueToRgb(float hueDeg) {
        float h = ((hueDeg % 360f) + 360f) % 360f;
        float sector = h / 60f;
        int i = (int) Math.floor(sector) % 6;
        float f = sector - (float) Math.floor(sector);
        float p = 1f - 0.90f;
        float q = 1f - 0.90f * f;
        float t = 1f - 0.90f * (1f - f);
        float r, g, b;
        switch (i) {
            case 0 -> { r = 1f; g = t; b = p; }
            case 1 -> { r = q; g = 1f; b = p; }
            case 2 -> { r = p; g = 1f; b = t; }
            case 3 -> { r = p; g = q; b = 1f; }
            case 4 -> { r = t; g = p; b = 1f; }
            default -> { r = 1f; g = p; b = q; }
        }
        int ri = Math.round(r * 255f), gi = Math.round(g * 255f), bi = Math.round(b * 255f);
        return (ri << 16) | (gi << 8) | bi;
    }

    public static int layerColor(long nowMs, int keyIndex, double perimeterT, int layer, float strength) {
        float a = layerAlpha(layer, outerAlpha(nowMs, keyIndex)) * Math.max(0f, Math.min(1f, strength));
        int ai = Math.max(0, Math.min(255, Math.round(a * 255f)));
        return (ai << 24) | hueToRgb(hueDeg(nowMs, perimeterT));
    }

    public static boolean isInteriorPixel(int offsetFromEdgePx) {
        return offsetFromEdgePx >= BAND_PX;
    }

    private static int segCount(int len) {
        return Math.max(1, Math.min(SEGMENTS_PER_SIDE, len));
    }

    /**
     * Exact closed 3-layer ring of 1px strips. Corners belong exclusively to top/bottom segments;
     * left/right vertical strips occupy only y in [y0+1, y1-1), so zero overlap and zero gap.
     * No strip reaches inset >= BAND_PX, so key interior is 100% untouched.
     */
    public static List<Strip> renderStrips(int x, int y, int w, int h, long nowMs, String saveKey, float strength) {
        if (strength <= 0.001f || w < 4 || h < 4) return List.of();
        int keyIndex = staggerIndex(saveKey);
        List<Strip> out = new ArrayList<>();
        for (int layer = 0; layer < BAND_PX; layer++) {
            int rx0 = x + layer, ry0 = y + layer;
            int rw = w - 2 * layer, rh = h - 2 * layer;
            if (rw < 2 || rh < 2) break;
            int nx = segCount(rw);
            for (int i = 0; i < nx; i++) {
                int xa = rx0 + (rw * i) / nx;
                int xb = rx0 + (rw * (i + 1)) / nx;
                double uTop = perimeterT(0, ((xa + xb) * 0.5 - rx0) / rw);
                out.add(new Strip(xa, ry0, xb - xa, 1, layerColor(nowMs, keyIndex, uTop, layer, strength), layer));
                double uBot = perimeterT(2, 1.0 - ((xa + xb) * 0.5 - rx0) / rw);
                int by = ry0 + rh - 1;
                out.add(new Strip(xa, by, xb - xa, 1, layerColor(nowMs, keyIndex, uBot, layer, strength), layer));
            }
            int iy0 = ry0 + 1, iyLen = rh - 2;
            if (iyLen > 0) {
                int ny = segCount(iyLen);
                int rxRight = rx0 + rw - 1;
                for (int i = 0; i < ny; i++) {
                    int ya = iy0 + (iyLen * i) / ny;
                    int yb = iy0 + (iyLen * (i + 1)) / ny;
                    double fMid = ((ya + yb) * 0.5 - ry0) / rh;
                    double uR = perimeterT(1, fMid);
                    out.add(new Strip(rxRight, ya, 1, yb - ya, layerColor(nowMs, keyIndex, uR, layer, strength), layer));
                    double uL = perimeterT(3, 1.0 - fMid);
                    out.add(new Strip(rx0, ya, 1, yb - ya, layerColor(nowMs, keyIndex, uL, layer, strength), layer));
                }
            }
        }
        return List.copyOf(out);
    }

    /** Alpha (0..255) contributed by strips at pixel (px, py); 0 means pixel is uncoloured. */
    public static int alphaAt(int px, int py, List<Strip> strips) {
        for (Strip s : strips) if (s.contains(px, py)) return (s.argb() >>> 24) & 0xFF;
        return 0;
    }

    /** Compact 7x8 badge at key's own top-right corner, strictly inside [px, px+pw] x [py, py+ph]. */
    public static int[] badgeBox(int px, int py, int pw, int ph) {
        return new int[]{px + pw - 8, py + 1, 7, 8};
    }
}
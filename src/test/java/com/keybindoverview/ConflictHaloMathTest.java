package com.keybindoverview;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ConflictHaloMathTest {
    @Test
    void constantsMatchSpec() {
        assertEquals(3600L, ConflictHaloMath.HUE_PERIOD_MS);
        assertEquals(2000L, ConflictHaloMath.PERIOD_MS);
        assertEquals(3, ConflictHaloMath.BAND_PX);
        assertEquals(120, ConflictHaloMath.STAGGER_STEP_MS);
        assertEquals(0.42f, ConflictHaloMath.OUTER_ALPHA_MIN, 1e-5f);
        assertEquals(0.92f, ConflictHaloMath.OUTER_ALPHA_MAX, 1e-5f);
        assertEquals(3, ConflictHaloMath.LAYER_WEIGHTS.length);
        assertArrayEquals(new float[]{1.0f, 0.62f, 0.30f}, ConflictHaloMath.LAYER_WEIGHTS, 1e-6f);
    }

    @Test
    void huePeriodicityIsExact2400ms() {
        long base = 12_345L;
        for (double t = 0.0; t < 1.0; t += 0.07) {
            float h0 = ConflictHaloMath.hueDeg(base, t);
            float h1 = ConflictHaloMath.hueDeg(base + ConflictHaloMath.HUE_PERIOD_MS, t);
            assertEquals(h0, h1, 0.01f);
            float hHalf = ConflictHaloMath.hueDeg(base + 1200L, t);
            assertTrue(Math.abs(hHalf - h0) > 50f);
        }
    }

    @Test
    void allFourSidesFormOneContinuousColorLoop() {
        long now = 900L;
        float topStart = ConflictHaloMath.hueDeg(now, ConflictHaloMath.perimeterT(0, 0.0));
        float topEnd = ConflictHaloMath.hueDeg(now, ConflictHaloMath.perimeterT(0, 1.0));
        float rightStart = ConflictHaloMath.hueDeg(now, ConflictHaloMath.perimeterT(1, 0.0));
        float bottomStart = ConflictHaloMath.hueDeg(now, ConflictHaloMath.perimeterT(2, 0.0));
        float leftStart = ConflictHaloMath.hueDeg(now, ConflictHaloMath.perimeterT(3, 0.0));
        assertTrue(circularHueDiff(topStart, rightStart) > 60f, "top gradient spans distinct hues");
        assertEquals(topEnd, rightStart, 0.01f);
        assertTrue(circularHueDiff(rightStart, bottomStart) > 60f);
        assertTrue(circularHueDiff(bottomStart, leftStart) > 60f);
        float loopEnd = ConflictHaloMath.hueDeg(now, 0.99999);
        assertTrue(circularHueDiff(loopEnd, topStart) < 1.0f);
    }

    @Test
    void fourSidesOfOneKeyShareSimultaneousDistinctHues() {
        long now = 555L;
        float hTop = ConflictHaloMath.hueDeg(now, 0.125);
        float hRight = ConflictHaloMath.hueDeg(now, 0.375);
        float hBottom = ConflictHaloMath.hueDeg(now, 0.625);
        float hLeft = ConflictHaloMath.hueDeg(now, 0.875);
        assertTrue(circularHueDiff(hTop, hBottom) > 100f);
        assertTrue(circularHueDiff(hRight, hLeft) > 100f);
    }

    private static float circularHueDiff(float a, float b) {
        float d = Math.abs(a - b) % 360f;
        return d > 180f ? 360f - d : d;
    }

    @Test
    void radialAlphaDecreasesStrictlyFromOuterToInner() {
        for (float outer = 0.45f; outer <= 1.0f; outer += 0.05f) {
            float prev = 2f;
            for (int layer = 0; layer < ConflictHaloMath.BAND_PX; layer++) {
                float a = ConflictHaloMath.layerAlpha(layer, outer);
                assertTrue(a < prev, "layer " + layer + " alpha " + a + " must be < " + prev);
                prev = a;
            }
        }
    }

    @Test
    void outerRimAlphaNeverDropsBelowFloorOverFullCycle() {
        for (long t = 0; t <= ConflictHaloMath.PERIOD_MS * 3; t += 13) {
            float a = ConflictHaloMath.outerAlpha(t, 3);
            assertTrue(a >= ConflictHaloMath.OUTER_ALPHA_MIN - 1e-5f, "outer alpha dipped: " + a);
            assertTrue(a <= 1.0001f);
        }
    }

    @Test
    void layerAlphaOutOfRangeIsZeroAndBounded() {
        assertEquals(0f, ConflictHaloMath.layerAlpha(-1, 1f));
        assertEquals(0f, ConflictHaloMath.layerAlpha(ConflictHaloMath.BAND_PX, 1f));
        assertTrue(ConflictHaloMath.layerAlpha(0, 1f) <= 1f);
    }

    @Test
    void staggerOffsetsDifferBetweenAdjacentKeysAndStayIn110to150Mod() {
        for (int k0 = 0; k0 < 15; k0++) {
            long p0 = ConflictHaloMath.phaseMs(1000, k0);
            long p1 = ConflictHaloMath.phaseMs(1000, k0 + 1);
            long diff = Math.floorMod(p1 - p0, ConflictHaloMath.PERIOD_MS);
            assertEquals(ConflictHaloMath.STAGGER_STEP_MS, diff);
        }
        assertEquals(ConflictHaloMath.STAGGER_STEP_MS, ConflictHaloMath.staggerMs(1));
        assertTrue(ConflictHaloMath.STAGGER_STEP_MS >= 110 && ConflictHaloMath.STAGGER_STEP_MS <= 150);
    }

    @Test
    void neighborsAreAtDifferentPhasesAtSameInstant() {
        for (long now : new long[]{200L, 777L, 1500L, 3100L}) {
            float min = 2f, max = -1f;
            for (int i = 0; i < 16; i++) {
                float v = ConflictHaloMath.intensity(now, i);
                min = Math.min(min, v); max = Math.max(max, v);
            }
            assertTrue(max - min > 0.25f, "keys should be at staggered phases, spread=" + (max - min));
        }
    }

    @Test
    void intensityEnvelopePeaksAndReturnsToBaselineSmoothly() {
        float prev = ConflictHaloMath.intensity(0, 0);
        int peaks = 0;
        for (long t = 1; t <= ConflictHaloMath.PERIOD_MS * 2; t += 5) {
            float v = ConflictHaloMath.intensity(t, 0);
            assertFalse(Float.isNaN(v) || Float.isInfinite(v));
            assertTrue(v >= 0f && v <= 1f);
            if (v < prev && prev > 0.95f) peaks++;
            prev = v;
        }
        assertTrue(peaks >= 2);
        assertEquals(0f, ConflictHaloMath.intensity(0, 0), 0.001f);
        assertEquals(1f, ConflictHaloMath.intensity(ConflictHaloMath.PERIOD_MS / 2, 0), 0.001f);
    }

    @Test
    void phaseWrapsByPeriodForEveryKey() {
        for (int k = 0; k < 16; k++) {
            assertEquals(ConflictHaloMath.phaseMs(777L, k), ConflictHaloMath.phaseMs(777L + ConflictHaloMath.PERIOD_MS, k));
        }
    }

    @Test
    void keyInteriorBeyondBandPxIsNeverColoured() {
        for (int px = 0; px < ConflictHaloMath.BAND_PX; px++) assertFalse(ConflictHaloMath.isInteriorPixel(px));
        for (int px = ConflictHaloMath.BAND_PX; px < 40; px++) assertTrue(ConflictHaloMath.isInteriorPixel(px));
    }

    @Test
    void layerColorsCarryValidAlphaAndFullSaturationRgb() {
        for (int layer = 0; layer < ConflictHaloMath.BAND_PX; layer++) {
            int c = ConflictHaloMath.layerColor(1234L, 2, 0.13 * layer, layer, 1f);
            int a = (c >>> 24) & 0xFF, r = (c >>> 16) & 0xFF, g = (c >>> 8) & 0xFF, b = c & 0xFF;
            assertTrue(a > 20);
            assertEquals(255, Math.max(r, Math.max(g, b)));
        }
    }

    @Test
    void strengthScalesAlphaCleanlyAndClamps() {
        int full = ConflictHaloMath.layerColor(10L, 0, 0.2, 0, 1f);
        int zero = ConflictHaloMath.layerColor(10L, 0, 0.2, 0, 0f);
        int over = ConflictHaloMath.layerColor(10L, 0, 0.2, 0, 5f);
        assertEquals(0, (zero >>> 24) & 0xFF);
        assertEquals((full >>> 24) & 0xFF, (over >>> 24) & 0xFF);
    }

    @Test
    void staggerIndexIsDeterministicAndNonNegative() {
        assertEquals(ConflictHaloMath.staggerIndex("key.keyboard.g"), ConflictHaloMath.staggerIndex("key.keyboard.g"));
        for (String s : new String[]{"", "key.mouse.left", "key.keyboard.f1", null}) {
            int idx = ConflictHaloMath.staggerIndex(s);
            assertTrue(idx >= 0 && idx < 16);
        }
    }

    @Test
    void keyboardScreenUsesFourSideHaloWithoutKeyCenterWashOrBrokenScissor() throws Exception {
        String src = Files.readString(Path.of("src/main/java/com/keybindoverview/KeybindKeyboardScreen.java"));
        assertTrue(src.contains("drawConflictHalo("));
        assertFalse(src.contains("ConflictPulseMath"));
        assertFalse(src.contains("RIM_BASE_COLOR"));
        assertFalse(src.contains("px + kw - 2"));
        int labelIdx = src.indexOf("int lw = this.font.width(label);");
        int badgeIdx = src.indexOf("ConflictHaloMath.badgeBox(px, y, kw, kh)", labelIdx);
        assertTrue(labelIdx > 0 && badgeIdx > labelIdx, "! badge must draw after label via compact badgeBox");
        assertTrue(src.contains("ConflictHaloMath.renderStrips("));
        assertFalse(src.contains("int bw = Math.max(5"));
    }
}

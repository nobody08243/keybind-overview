package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConflictPulseMathTest {
    @Test
    void strictlyPeriodicAndQuietOutsideWindow() {
        for (double x : new double[]{0.0, 0.25, 0.6, 1.0, -0.4, 1.7}) {
            for (long t = 0; t < ConflictPulseMath.PERIOD_MS; t += 37) {
                float a = ConflictPulseMath.intensity(t, x);
                float b = ConflictPulseMath.intensity(t + ConflictPulseMath.PERIOD_MS, x);
                float c = ConflictPulseMath.intensity(t - ConflictPulseMath.PERIOD_MS, x);
                assertEquals(a, b, 0f);
                assertEquals(a, c, 0f);
                if (ConflictPulseMath.phaseMs(t, x) >= ConflictPulseMath.ACTIVE_MS) {
                    assertEquals(0f, a);
                }
            }
        }
    }

    @Test
    void alwaysBoundedAndNeverNaN() {
        for (long t = -5000; t < 20000; t += 7) {
            for (double x : new double[]{0.0, 0.5, 1.0, Double.NaN, Double.NEGATIVE_INFINITY}) {
                float v = ConflictPulseMath.intensity(t, x);
                assertFalse(Float.isNaN(v));
                assertTrue(v >= 0f && v <= 1f);
            }
        }
        assertEquals(0f, ConflictPulseMath.intensity(0, 0.0));
        assertEquals(0f, ConflictPulseMath.intensity(ConflictPulseMath.ACTIVE_MS, 0.0));
    }

    @Test
    void asymmetricEnvelopePeaksAtThirtyFivePercent() {
        float peak = ConflictPulseMath.intensity(ConflictPulseMath.PEAK_MS, 0.0);
        assertEquals(1f, peak, 1e-5f);
        assertTrue(ConflictPulseMath.intensity(210, 0.0) > ConflictPulseMath.intensity(105, 0.0));
        float lateDecay = ConflictPulseMath.intensity(900, 0.0);
        assertTrue(lateDecay > 0f && lateDecay < 0.4f);
    }

    @Test
    void waveSweepsLeftToRightViaPhaseDelay() {
        assertEquals(0L, ConflictPulseMath.delayMs(0.0));
        assertEquals(ConflictPulseMath.MAX_PHASE_DELAY_MS, ConflictPulseMath.delayMs(1.0));
        assertTrue(ConflictPulseMath.delayMs(0.2) < ConflictPulseMath.delayMs(0.8));
        long now = 300L;
        assertTrue(ConflictPulseMath.intensity(now, 0.05) > ConflictPulseMath.intensity(now, 0.95));
        long later = 2200L;
        assertTrue(ConflictPulseMath.phaseMs(later, 0.1) > ConflictPulseMath.phaseMs(later, 0.9));
    }

    @Test
    void adjacentSixteenMsFramesAreSmooth() {
        float maxJump = 0f;
        float prev = ConflictPulseMath.intensity(0, 0.4);
        for (long t = 16; t <= 2 * ConflictPulseMath.PERIOD_MS; t += 16) {
            float cur = ConflictPulseMath.intensity(t, 0.4);
            maxJump = Math.max(maxJump, Math.abs(cur - prev));
            prev = cur;
        }
        assertTrue(maxJump < 0.08f, "maxJump=" + maxJump);
    }

    @Test
    void sheenOnlyActiveInWindowAndTravelsOffKeyAtEnds() {
        for (long phase = 0; phase < ConflictPulseMath.PERIOD_MS; phase++) {
            long now = phase + ConflictPulseMath.delayMs(0.3);
            float p = ConflictPulseMath.sheenProgress(now, 0.3);
            if (phase < ConflictPulseMath.SHEEN_START_MS || phase >= ConflictPulseMath.SHEEN_END_MS) {
                assertEquals(-1f, p);
                assertEquals(0f, ConflictPulseMath.sheenAlpha(now, 0.3));
            } else {
                assertTrue(p >= 0f && p < 1f);
                float a = ConflictPulseMath.sheenAlpha(now, 0.3);
                assertTrue(a >= 0f && a <= 1f);
            }
        }
        assertTrue(ConflictPulseMath.bandCenterFraction(0.0) + ConflictPulseMath.BAND_HALF_WIDTH < 0.0);
        assertTrue(ConflictPulseMath.bandCenterFraction(1.0) - ConflictPulseMath.BAND_HALF_WIDTH > 1.0);
    }

    @Test
    void sheenProgressAndAlphaAreContinuousFrameToFrame() {
        float prevP = ConflictPulseMath.sheenProgress(ConflictPulseMath.SHEEN_START_MS, 0.0);
        float prevA = ConflictPulseMath.sheenAlpha(ConflictPulseMath.SHEEN_START_MS, 0.0);
        assertEquals(0f, ConflictPulseMath.sheenAlpha(ConflictPulseMath.SHEEN_START_MS, 0.0));
        for (long t = ConflictPulseMath.SHEEN_START_MS + 16; t < ConflictPulseMath.SHEEN_END_MS - 16; t += 16) {
            float p = ConflictPulseMath.sheenProgress(t, 0.0);
            float a = ConflictPulseMath.sheenAlpha(t, 0.0);
            assertTrue(Math.abs(p - prevP) < 0.05f);
            assertTrue(Math.abs(a - prevA) < 0.08f);
            prevP = p;
            prevA = a;
        }
    }
}
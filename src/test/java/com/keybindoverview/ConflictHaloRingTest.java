package com.keybindoverview;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ConflictHaloRingTest {
    private static int edgeOffset(int px, int py, int x, int y, int w, int h) {
        return Math.min(Math.min(px - x, x + w - 1 - px), Math.min(py - y, y + h - 1 - py));
    }

    @Test
    void exactThreePixelClosedRingNoInteriorWash40x20() {
        List<ConflictHaloMath.Strip> strips = ConflictHaloMath.renderStrips(10, 20, 40, 20, 555L, "k", 1f);
        for (int px = 10; px < 50; px++) {
            for (int py = 20; py < 40; py++) {
                int off = edgeOffset(px, py, 10, 20, 40, 20);
                int alpha = ConflictHaloMath.alphaAt(px, py, strips);
                if (off < 3) assertTrue(alpha > 0, "edge uncovered");
                else assertEquals(0, alpha, "interior coloured");
            }
        }
    }

    @Test
    void sumOfStripAreasEqualsRingAreaSoZeroOverlapZeroGap() {
        for (int[] size : new int[][]{{40, 20}, {24, 16}, {18, 14}, {12, 12}, {6, 6}}) {
            int w = size[0], h = size[1];
            List<ConflictHaloMath.Strip> strips = ConflictHaloMath.renderStrips(0, 0, w, h, 900L, "m4", 1f);
            long sumArea = 0;
            for (ConflictHaloMath.Strip s : strips) {
                assertTrue((s.width() == 1 && s.height() >= 1) || (s.height() == 1 && s.width() >= 1));
                assertTrue(s.x() >= 0 && s.right() <= w && s.y() >= 0 && s.bottom() <= h);
                sumArea += s.width() * (long) s.height();
            }
            long ringArea = w * (long) h - (long) (w - 6) * (h - 6);
            assertEquals(ringArea, sumArea);
        }
    }
    @Test
    void cornersAndEverySideHaveUniformThreePxThickness() {
        List<ConflictHaloMath.Strip> strips = ConflictHaloMath.renderStrips(0, 0, 40, 20, 1234L, "a", 1f);
        for (int off = 0; off < 3; off++) {
            for (int x = 0; x < 40; x++) {
                assertTrue(ConflictHaloMath.alphaAt(x, off, strips) > 0);
                assertTrue(ConflictHaloMath.alphaAt(x, 19 - off, strips) > 0);
            }
            for (int y = 0; y < 20; y++) {
                assertTrue(ConflictHaloMath.alphaAt(off, y, strips) > 0);
                assertTrue(ConflictHaloMath.alphaAt(39 - off, y, strips) > 0);
            }
        }
        assertEquals(0, ConflictHaloMath.alphaAt(20, 10, strips));
    }

    @Test
    void outerAlphaBreathes042To092Every2000ms() {
        assertEquals(0.42f, ConflictHaloMath.outerAlpha(0L, 0), 1e-4f);
        assertEquals(0.92f, ConflictHaloMath.outerAlpha(1000L, 0), 1e-4f);
        for (long t = 0; t < 10000L; t += 37L) {
            float a = ConflictHaloMath.outerAlpha(t, 0);
            assertTrue(a >= 0.419f && a <= 0.921f);
            assertEquals(a, ConflictHaloMath.outerAlpha(t + 2000L, 0), 1e-5f);
        }
    }

    @Test
    void slowHueFlowPeriod3600msAndLayerWeights() {
        assertEquals(ConflictHaloMath.hueDeg(100L, 0.3), ConflictHaloMath.hueDeg(3700L, 0.3), 1e-3f);
        float o = ConflictHaloMath.outerAlpha(500L, 1);
        assertEquals(o * 1.0f, ConflictHaloMath.layerAlpha(0, o), 1e-5f);
        assertEquals(o * 0.62f, ConflictHaloMath.layerAlpha(1, o), 1e-5f);
        assertEquals(o * 0.30f, ConflictHaloMath.layerAlpha(2, o), 1e-5f);
    }

    @Test
    void badgeIsSlimTopRightAndInsideOwnKeyBounds() {
        for (int[] s : new int[][]{{40, 20}, {20, 16}, {18, 14}}) {
            int[] bb = ConflictHaloMath.badgeBox(5, 7, s[0], s[1]);
            assertTrue(bb[2] <= 8 && bb[3] <= 8);
            assertTrue(bb[0] >= 5 + s[0] / 2);
            assertTrue(bb[0] + bb[2] <= 5 + s[0] && bb[1] + bb[3] <= 7 + s[1]);
        }
    }

    @Test
    void zeroStrengthOrTinyRectProducesNoStrips() {
        assertTrue(ConflictHaloMath.renderStrips(0, 0, 40, 20, 0L, "a", 0f).isEmpty());
        assertTrue(ConflictHaloMath.renderStrips(0, 0, 2, 2, 0L, "a", 1f).isEmpty());
    }
}
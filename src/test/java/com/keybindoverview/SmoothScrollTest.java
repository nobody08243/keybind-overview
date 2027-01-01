package com.keybindoverview;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SmoothScrollTest {
    private static SmoothScroll bounded(double max) {
        SmoothScroll s = new SmoothScroll();
        s.setMaxScroll(max);
        return s;
    }

    @Test void wheelOnlyMovesTargetNotCurrent() {
        SmoothScroll s = bounded(200);
        s.update(1000);
        s.onWheel(-1, 30);
        assertEquals(30.0, s.target(), 1e-9);
        assertEquals(0.0, s.current(), 1e-9);
    }

    @Test void wheelClampsBothEnds() {
        SmoothScroll s = bounded(100);
        s.onWheel(5, 30);
        assertEquals(0.0, s.target(), 1e-9);
        s.onWheel(-20, 30);
        assertEquals(100.0, s.target(), 1e-9);
        s.update(1000);
        for (int i = 1; i <= 60; i++) {
            s.update(1000 + i * 16L);
            assertTrue(s.current() >= 0 && s.current() <= 100);
        }
        assertEquals(100.0, s.current(), 1e-9);
    }

    @Test void trackpadSmallDeltasAccumulate() {
        SmoothScroll s = bounded(500);
        for (int i = 0; i < 10; i++) s.onWheel(-0.1, 40);
        assertEquals(40.0, s.target(), 1e-6);
        assertEquals(0.0, s.current(), 1e-9);
    }

    @Test void defaultStepIsOneAndHalfRows() {
        assertTrue(SmoothScroll.DEFAULT_STEP_LINES >= 1.4 && SmoothScroll.DEFAULT_STEP_LINES <= 2.0);
    }

    @Test void exponentialNeverOvershootsMonotonic() {
        SmoothScroll s = bounded(1000);
        s.scrollByPixels(80);
        s.update(0);
        double prev = s.current();
        for (int i = 1; i <= 50; i++) {
            s.update(i * 16L);
            assertTrue(s.current() >= prev && s.current() <= 80.0);
            prev = s.current();
        }
        s.scrollByPixels(-120);
        double p2 = s.current();
        for (int i = 51; i <= 100; i++) {
            s.update(i * 16L);
            assertTrue(s.current() <= p2 && s.current() >= -40.0);
            p2 = s.current();
        }
        assertTrue(s.current() >= 0.0);
    }

    @Test void ninetyPercentDoneAroundNinetyMillis() {
        SmoothScroll a = bounded(500), b = bounded(500);
        a.scrollByPixels(100); b.scrollByPixels(100);
        a.update(0); b.update(0);
        a.update(40);
        assertTrue(a.current() > 58 && a.current() < 68);
        b.update(60); b.update(120);
        assertTrue(b.current() > 93 && b.current() < 96);
    }

    @Test void frameRateIndependentAt60Vs144Hz() {
        SmoothScroll a = bounded(500), b = bounded(500);
        a.scrollByPixels(200); b.scrollByPixels(200);
        a.update(0); b.update(0);
        int n60 = (int) Math.round(200.0 / (1000.0 / 60.0));
        int n144 = (int) Math.round(200.0 / (1000.0 / 144.0));
        for (int k = 1; k <= n60; k++) a.update((long) Math.round(k * 1000.0 / 60.0));
        for (int k = 1; k <= n144; k++) b.update((long) Math.round(k * 1000.0 / 144.0));
        assertEquals(a.current(), b.current(), 1.0);
        assertTrue(Math.abs(a.current() - 200.0) < 3.0);
    }

    @Test void hugeFrameGapClampsDeltaTo100ms() {
        SmoothScroll s = bounded(500);
        s.scrollByPixels(200);
        s.update(1000);
        s.update(6000);
        double expected = 200 * (1 - Math.exp(-100.0 / SmoothScroll.TAU_MILLIS));
        assertEquals(expected, s.current(), 1e-6);
        assertEquals(6000L, s.lastUpdateMillis());
    }

    @Test void backwardClockDoesNotRewind() {
        SmoothScroll s = bounded(500);
        s.scrollByPixels(100);
        s.update(1000);
        s.update(1050);
        double moved = s.current();
        s.update(900);
        assertEquals(moved, s.current(), 0.0);
        s.update(1050);
        assertTrue(s.current() > moved);
    }

    @Test void snapsToTargetWithoutResidualDrift() {
        SmoothScroll s = bounded(500);
        s.scrollByPixels(50);
        s.update(0);
        for (int i = 1; i < 20; i++) s.update(i * 16L);
        assertEquals(50.0, s.current(), 0.0);
        assertEquals(50.0, s.target(), 0.0);
    }
    @Test void setBoundsClampsOverscrollOnShrink() {
        SmoothScroll s = bounded(1000);
        s.setImmediate(1000);
        s.setBounds(150, 50);
        assertEquals(100.0, s.maxScroll(), 1e-9);
        assertEquals(100.0, s.target(), 1e-9);
        assertEquals(100.0, s.current(), 1e-9);
        s.update(1000);
        s.update(1016);
        assertEquals(100.0, s.current(), 1e-9);
    }

    @Test void emptyOrShortContentHasZeroScroll() {
        SmoothScroll s = new SmoothScroll();
        s.setBounds(0, 120);
        s.onWheel(-1, 30);
        s.update(10);
        assertEquals(0.0, s.maxScroll(), 1e-9);
        assertEquals(0.0, s.current(), 1e-9);
        s.setBounds(80, 120);
        assertEquals(0.0, s.maxScroll(), 1e-9);
    }

    @Test void setImmediateSyncsTargetAndCurrent() {
        SmoothScroll s = bounded(200);
        s.onWheel(-2, 30);
        assertEquals(60.0, s.target(), 1e-9);
        s.setImmediate(40.0);
        assertEquals(40.0, s.current(), 1e-9);
        assertEquals(40.0, s.target(), 1e-9);
        s.update(1000); s.update(1016);
        assertEquals(40.0, s.current(), 1e-9);
        s.setImmediate(999);
        assertEquals(200.0, s.current(), 1e-9);
    }

    @Test void ensureIndexVisibleAdjustsTargetSmoothly() {
        SmoothScroll s = bounded(1000);
        s.ensureIndexVisible(8, 20, 100);
        assertEquals(80.0, s.target(), 1e-9);
        assertEquals(0.0, s.current(), 1e-9);
        s.update(0);
        s.ensureIndexVisible(4, 20, 100);
        assertEquals(80.0, s.target(), 1e-9);
        s.ensureIndexVisible(2, 20, 100);
        assertEquals(40.0, s.target(), 1e-9);
    }

    @Test void rowYHasExactConstantPixelSpacing() {
        for (double scroll = 0.0; scroll < 50.0; scroll += 0.37) {
            for (int i = 0; i < 40; i++) {
                int a = SmoothScroll.rowScreenY(100, 24, i, scroll);
                int b = SmoothScroll.rowScreenY(100, 24, i + 1, scroll);
                assertEquals(24, b - a);
            }
        }
    }

    @Test void rowIndexAtIsExactInverseEveryPixel() {
        for (double scroll = 0.0; scroll < 30.0; scroll += 0.41) {
            for (int i = 0; i < 10; i++) {
                int top = SmoothScroll.rowScreenY(0, 20, i, scroll);
                int bottom = SmoothScroll.rowScreenY(0, 20, i + 1, scroll);
                for (int y = top; y < bottom; y++) {
                    assertEquals(i, SmoothScroll.rowIndexAt(y, 0, 20, scroll));
                }
            }
        }
    }

    @Test void onePixelSliversAtViewportEdges() {
        int vpTop = 100, rh = 20;
        double scrollTop = 119.4;
        assertEquals(81, SmoothScroll.rowScreenY(vpTop, rh, 5, scrollTop));
        assertEquals(101, SmoothScroll.rowScreenY(vpTop, rh, 6, scrollTop));
        assertEquals(5, SmoothScroll.rowIndexAt(100, vpTop, rh, scrollTop));
        double scrollBottom = 100.6;
        assertEquals(199, SsY(rh, 10, scrollBottom, vpTop));
        assertEquals(10, SmoothScroll.rowIndexAt(199, vpTop, rh, scrollBottom));
    }

    private static int SsY(int rh, int i, double s, int vp) {
        return SmoothScroll.rowScreenY(vp, rh, i, s);
    }

    @Test void pixelSweepVisitsEveryIntegerYWithoutRowJump() {
        java.util.Set<Integer> seen = new java.util.TreeSet<>();
        for (int k = 0; k <= 80; k++) {
            double s = k * 0.25;
            seen.add(SmoothScroll.rowScreenY(0, 20, 3, s));
        }
        for (int y = 40; y <= 60; y++) assertTrue(seen.contains(y), "missing y=" + y);
    }

    @Test void visibleRangeMatchesContinuousOffsetFormula() {
        double s = 37.6;
        int rh = 20, vh = 100, total = 40;
        int start = SmoothScroll.firstDrawnIndex(s, rh, total);
        int end = SmoothScroll.lastDrawnExclusive(s, rh, vh, total);
        assertEquals(Math.max(0, (int) Math.floor(s / rh) - 1), start);
        assertEquals(Math.min(total, (int) Math.ceil((s + vh) / rh) + 1), end);
        assertTrue(start >= 0 && end <= total);
    }
}
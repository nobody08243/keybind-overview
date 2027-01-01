package com.keybindoverview;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** 1.7.7 chip, exact-key badge, marquee, smooth-scroll and tooltip placement invariants. */
class CatalogGroupChip177Test {
    private static List<String> m(String... ms) { return List.of(ms); }

    @Test void leftCtrlPlusCAndLeftCtrlPlusMAreNotSameKey() {
        assertFalse(CatalogGroupLayout.isExactSameKey("key.keyboard.c", m("key.keyboard.left_control"), "key.keyboard.m", m("key.keyboard.left_control")));
    }

    @Test void middleMouseAndLeftCtrlPlusCAreNotSameKey() {
        assertFalse(CatalogGroupLayout.isExactSameKey("key.mouse.middle", m(), "key.keyboard.c", m("key.keyboard.left_control")));
    }

    @Test void plainCAndCtrlPlusCAreNotSameKey() {
        assertFalse(CatalogGroupLayout.isExactSameKey("key.keyboard.c", m(), "key.keyboard.c", m("key.keyboard.left_control")));
    }

    @Test void modifierOrderAndDuplicatesDoNotBreakExactMatch() {
        assertTrue(CatalogGroupLayout.isExactSameKey("key.keyboard.c", m("key.keyboard.left_shift", "key.keyboard.left_control"), "key.keyboard.c", m("key.keyboard.left_control", "key.keyboard.left_shift", "key.keyboard.left_shift")));
    }

    @Test void differentMouseButtonsAreNeverSameKey() {
        assertFalse(CatalogGroupLayout.isExactSameKey("key.mouse.left", m(), "key.mouse.right", m()));
        assertFalse(CatalogGroupLayout.isExactSameKey("key.mouse.middle", m(), "key.mouse.left", m()));
    }

    @Test void unboundSentinelsNeverMatchAnything() {
        for (String k : new String[]{"key.keyboard.unknown", "key.mouse.unknown", "none", "", "  "}) {
            assertTrue(CatalogGroupLayout.isUnboundKey(k));
            assertFalse(CatalogGroupLayout.isExactSameKey(k, m(), k, m()));
            assertFalse(CatalogGroupLayout.isExactSameKey(k, m(), "key.keyboard.c", m()));
        }
        assertFalse(CatalogGroupLayout.isUnboundKey("key.keyboard.c"));
    }

    @Test void extraModifierBeyondReferenceDisqualifiesBadge() {
        assertFalse(CatalogGroupLayout.isExactSameKey("key.keyboard.c", m("key.keyboard.left_control"), "key.keyboard.c", m("key.keyboard.left_control", "key.keyboard.left_alt")));
    }

    @Test void chipWidthReservesCloseGlyphAndCapsMaxWidth() {
        assertEquals(32, CatalogGroupLayout.chipWidth(0, 300));
        assertTrue(CatalogGroupLayout.chipWidth(500, 300) <= 200);
        assertTrue(CatalogGroupLayout.chipWidth(500, 150) <= 142);
    }

    @Test void chipAreaScrollRangeCoversOverflowingRows() {
        CatalogGroupLayout.Layout l = CatalogGroupLayout.compute(854, 480, 64, 56, 56, 56, 20);
        int visible = CatalogGroupLayout.visibleChipRows(l.chipArea(), l.chipRowH());
        int vpH = l.chipArea().height() - 4;
        SmoothScroll ss = new SmoothScroll();
        int contentH = visible * l.chipRowH() + 3 * l.chipRowH();
        ss.setBounds(contentH, vpH);
        assertTrue(ss.maxScroll() > 0);
        long t0 = System.currentTimeMillis(); ss.update(t0);
        ss.onWheel(-1, l.chipRowH() * SmoothScroll.DEFAULT_STEP_LINES);
        double p1 = ss.update(t0 + 500L);
        assertTrue(p1 > 0, "wheel inside chip area advances chip scroll");
        ss.setImmediate(ss.maxScroll());
        assertEquals(ss.maxScroll(), ss.current(), 0.001);
    }

    @Test void marqueeOffsetCyclesAndKeepsFullTextPeriod() {
        int textW = 260, viewW = 120;
        int period = IndexMarquee.period(textW);
        assertTrue(period >= textW + 18);
        for (long t = 0; t < 20000L; t += 137L) {
            int off = IndexMarquee.offset(textW, viewW, t);
            assertTrue(off >= 0 && off <= period, "offset in period: " + off);
        }
        int a = IndexMarquee.offset(textW, viewW, 5000L);
        int b = IndexMarquee.offset(textW, viewW, 5000L + period * 10000L);
        assertEquals(a, b, "marquee position periodic in distance");
    }

    @Test void tooltipClampKeepsInsideScreenEvenForHugeText() {
        CatalogGroupLayout.Layout l = CatalogGroupLayout.compute(427, 240, 64, 56, 56, 56, 20);
        CatalogGroupLayout.Rect chip = new CatalogGroupLayout.Rect(l.chipArea().x() + 5, l.chipArea().y() + 2, 100, 13);
        CatalogGroupLayout.Rect tip = CatalogGroupLayout.hoverChipTipRect(427, 240, 2000, 2000, chip.x() + 10, chip.y() + 5, chip, l.statusRow());
        assertTrue(tip.x() >= 0 && tip.right() <= 427 && tip.y() >= 0 && tip.bottom() <= 240);
    }
}
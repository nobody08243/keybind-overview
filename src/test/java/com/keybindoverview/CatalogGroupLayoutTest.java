package com.keybindoverview;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CatalogGroupLayoutTest {
    @Test void compactLayoutGeometryStaysNonOverlapping() {
        for (int[] s : new int[][]{{360,220},{427,240},{640,360},{854,480},{1200,700}}) {
            CatalogGroupLayout.Layout l = CatalogGroupLayout.compute(s[0], s[1], 64, 56, 56, 56, 20);
            assertTrue(l.nameBox().bottom() <= l.searchBox().y());
            assertTrue(l.descBox().bottom() <= l.searchBox().y());
            assertTrue(l.searchBox().right() <= l.filterButton().x());
            assertTrue(l.leftPane().height() > 0);
            assertTrue(l.leftPane().bottom() <= l.statusRow().y());
            assertTrue(l.statusRow().bottom() <= l.chipArea().y());
            assertTrue(l.chipArea().bottom() <= s[1]);
        }
    }

    @Test void tipOverlayAndCountdownBehavior() {
        CatalogGroupLayout.Rect b = CatalogGroupLayout.tipRect(427, 240, 300, 300);
        assertTrue(b.width() <= (int)(427 * 0.86) && b.height() <= (int)(240 * 0.85));
        assertEquals(340, CatalogGroupLayout.tipRect(1200, 700, 900, 100).width());
        CatalogGroupLayout.Rect cb = CatalogGroupLayout.tipCloseRect(b);
        assertEquals(22, cb.width()); assertEquals(20, cb.height());
        assertTrue(cb.right() <= b.right() && cb.bottom() <= b.bottom());
        assertTrue(CatalogGroupLayout.initialTipVisible(false));
        assertFalse(CatalogGroupLayout.initialTipVisible(true));
        assertTrue(CatalogGroupLayout.tipActive(1000L, 1500L, false));
        assertFalse(CatalogGroupLayout.tipActive(1000L, 9500L, false));
        assertFalse(CatalogGroupLayout.tipActive(1000L, 1500L, true));
        assertEquals(8L, CatalogGroupLayout.tipRemainingSeconds(1000L, 1000L));
        assertEquals("", CatalogGroupLayout.formatFilterLabel(null));
    }

    @Test void secondRowToolbarFollowsPlayerFlow() {
        for (int[] s : new int[][]{{360,220},{427,240},{640,360},{854,480},{1200,700}}) {
            CatalogGroupLayout.Layout l = CatalogGroupLayout.compute(s[0], s[1], 64, 56, 56, 56, 20);
            assertTrue(l.searchBox().right() <= l.filterButton().x());
            assertTrue(l.filterButton().right() < l.clearButton().x());
            assertTrue(l.clearButton().right() <= l.cancelButton().x());
            assertTrue(l.cancelButton().right() <= l.saveButton().x());
            assertTrue(l.clearButton().x() - l.filterButton().right() >= l.cancelButton().x() - l.clearButton().right());
            assertTrue(l.saveButton().right() <= s[0] - 8);
            assertTrue(l.searchBox().width() >= 30);
        }
    }

    @Test void chipAreaVisibleRowsIncreaseAndLeaveMainListRoom() {
        for (int[] s : new int[][]{{360,220},{427,240},{640,360},{854,480},{1200,700}}) {
            CatalogGroupLayout.Layout l = CatalogGroupLayout.compute(s[0], s[1], 64, 56, 56, 56, 20);
            int rows = CatalogGroupLayout.visibleChipRows(l.chipArea(), l.chipRowH());
            assertEquals(s[1] >= 340 ? 3 : 2, rows);
            assertTrue(rows >= 2);
            assertTrue(l.leftPane().height() > 0);
        }
    }

    @Test void exactSameKeyRequiresSamePrimaryAndExactModifierSet() {
        List<String> none = List.of();
        List<String> ctrl = List.of("key.keyboard.left_control");
        assertFalse(CatalogGroupLayout.isExactSameKey("key.keyboard.c", none, "key.keyboard.c", ctrl));
        assertFalse(CatalogGroupLayout.isExactSameKey("key.mouse.middle", none, "key.keyboard.c", ctrl));
        assertFalse(CatalogGroupLayout.isExactSameKey("key.keyboard.c", ctrl, "key.keyboard.m", ctrl));
        assertTrue(CatalogGroupLayout.isExactSameKey("key.keyboard.c", none, "key.keyboard.c", none));
        assertTrue(CatalogGroupLayout.isExactSameKey("key.keyboard.c", ctrl, "key.keyboard.c", ctrl));
        assertFalse(CatalogGroupLayout.isExactSameKey("key.mouse.left", none, "key.mouse.left", ctrl));
        assertFalse(CatalogGroupLayout.isExactSameKey("key.keyboard.unknown", none, "key.keyboard.unknown", none));
        assertFalse(CatalogGroupLayout.isExactSameKey(null, none, null, none));
    }

    @Test void chipWidthCompactAndCapped() {
        assertEquals(64, CatalogGroupLayout.chipWidth(40, 300));
        assertTrue(CatalogGroupLayout.chipWidth(2000, 300) <= CatalogGroupLayout.CHIP_MAX_W);
    }

    @Test void chipTooltipAbovePointerAndAvoidsChipAndStatus() {
        for (int[] s : new int[][]{{854,480},{1280,720},{640,360},{427,300},{1920,1080}}) {
            CatalogGroupLayout.Layout l = CatalogGroupLayout.compute(s[0], s[1], 64, 56, 56, 56, 20);
            CatalogGroupLayout.Rect chip = new CatalogGroupLayout.Rect(l.chipArea().x() + 20, l.chipArea().y() + 2, 120, 13);
            int mx = chip.x() + 30, my = chip.y() + 6;
            CatalogGroupLayout.Rect tip = CatalogGroupLayout.hoverChipTipRect(s[0], s[1], 280, 96, mx, my, chip, l.statusRow());
            assertFalse(tip.overlaps(chip));
            assertFalse(tip.overlaps(l.statusRow()));
            assertTrue(tip.bottom() <= my - 4);
            assertTrue(tip.x() >= 0 && tip.right() <= s[0] && tip.y() >= 0 && tip.bottom() <= s[1]);
        }
    }
}
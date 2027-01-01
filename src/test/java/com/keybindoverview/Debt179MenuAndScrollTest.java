package com.keybindoverview;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class Debt179MenuAndScrollTest {
    @Test void smoothScrollFractional337RowCenterHitsExactRow() {
        int top = 40, h = 22;
        for (double ls : new double[]{3.37 * h, 3.37}) {
            for (int k = 0; k < 40; k++) {
                int y = SmoothScroll.rowScreenY(top, h, k, ls);
                double center = y + (h - 2) / 2.0;
                assertEquals(k, SmoothScroll.rowIndexAt(center, top, h, ls), "row " + k + " at ls=" + ls);
            }
        }
    }

    @Test void smoothScrollRowBoundaryPlusMinusHalfPixel() {
        int top = 40, h = 22;
        for (double ls : new double[]{3.37 * h, 12.63 * h, 0.5}) {
            for (int k = 2; k < 20; k++) {
                double boundary = SmoothScroll.rowScreenY(top, h, k + 1, ls);
                assertEquals(k, SmoothScroll.rowIndexAt(boundary - 0.5, top, h, ls));
                assertEquals(k + 1, SmoothScroll.rowIndexAt(boundary + 0.5, top, h, ls));
            }
        }
    }

    @Test void menuTooltipMappingsCompleteAndPresentInAllLanguages() throws Exception {
        assertEquals(List.of("io", "groups"), ToolbarMenuTips.menuIds());
        for (String menu : ToolbarMenuTips.menuIds()) {
            List<String> labels = ToolbarMenuTips.labelKeysForMenu(menu);
            List<String> tips = ToolbarMenuTips.tooltipKeysForMenu(menu);
            assertEquals(labels.size(), tips.size());
            assertTrue(tips.size() >= 2);
            for (int i = 0; i < labels.size(); i++) {
                assertEquals(tips.get(i), ToolbarMenuTips.tooltipKeyForLabel(labels.get(i)));
            }
        }
        assertNull(ToolbarMenuTips.tooltipKeyForLabel("gui.keybindoverview.unknown_label"));
        Path langDir = Path.of("src/main/resources/assets/keybindoverview/lang");
        for (String loc : List.of("en_us", "zh_cn", "zh_tw")) {
            var json = JsonParser.parseString(Files.readString(langDir.resolve(loc + ".json"), StandardCharsets.UTF_8)).getAsJsonObject();
            for (String menu : ToolbarMenuTips.menuIds()) {
                for (String k : ToolbarMenuTips.tooltipKeysForMenu(menu)) {
                    assertTrue(json.has(k), loc + " missing " + k);
                    assertFalse(json.get(k).getAsString().isBlank(), loc + " blank " + k);
                }
            }
        }
    }

    @Test void menuHoverStateSwitchOutsideAndCloseSemantics() {
        List<MainToolbarLayout.Rect> rects = List.of(
                new MainToolbarLayout.Rect(100, 50, 120, 20),
                new MainToolbarLayout.Rect(100, 72, 120, 20));
        List<String> keys = List.of("k0", "k1");
        var st = new ToolbarMenuTips.HoverState();
        st.update(true, rects, keys, 130, 60);
        assertEquals(0, st.hoveredIndex());
        assertEquals("k0", st.tooltipKey());
        st.update(true, rects, keys, 130, 82);
        assertEquals(1, st.hoveredIndex());
        assertEquals("k1", st.tooltipKey());
        st.update(true, rects, keys, 130, 71);
        assertNull(st.tooltipKey(), "gap must not keep stale tooltip");
        assertEquals(-1, st.hoveredIndex());
        st.update(true, rects, keys, 130, 82);
        st.update(false, rects, keys, 130, 82);
        assertNull(st.tooltipKey(), "closed menu clears tooltip");
        assertEquals(-1, st.hoveredIndex());
        st.update(true, rects, keys, 130, 60);
        st.clear();
        assertNull(st.tooltipKey());
        assertEquals(-1, st.hoveredIndex());
        assertEquals(-1, MainToolbarLayout.itemIndexAt(List.of(), 130, 60));
    }

    @Test void menuTooltipRectNeverCoversHoveredRowAndStaysOnScreen() {
        for (int[] wh : new int[][]{{800, 600}, {480, 360}, {360, 260}}) {
            int sw = wh[0], sh = wh[1];
            MainToolbarLayout.Rect[] rows = {
                    new MainToolbarLayout.Rect(60, 50, 120, 20),
                    new MainToolbarLayout.Rect(sw - 140, 50, 120, 20),
                    new MainToolbarLayout.Rect(60, sh - 70, 120, 20)
            };
            for (var row : rows) {
                var r = MainToolbarLayout.itemTooltipRect(sw, sh, 420, 90, row);
                assertFalse(r.overlaps(row), "tooltip must not cover hovered row " + row + " got " + r);
                assertTrue(r.x() >= 4 && r.y() >= 4, "inset min: " + r);
                assertTrue(r.right() <= sw - 4 && r.bottom() <= sh - 4, "screen clamp: " + r);
            }
        }
        var rightSide = MainToolbarLayout.itemTooltipRect(800, 600, 200, 40,
                new MainToolbarLayout.Rect(60, 50, 120, 20));
        assertTrue(rightSide.x() >= 60 + 120, "prefers right side when space allows");
    }
}

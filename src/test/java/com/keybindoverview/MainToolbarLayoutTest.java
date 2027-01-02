package com.keybindoverview;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MainToolbarLayoutTest {
    private static void assertNonOverlapping(List<MainToolbarLayout.Rect> rects, int left, int right) {
        for (int i = 0; i < rects.size(); i++) {
            MainToolbarLayout.Rect r = rects.get(i);
            assertTrue(r.x() >= left && r.right() <= right, "rect within content bounds");
            assertTrue(r.width() >= 1 && r.height() > 0);
            for (int j = i + 1; j < rects.size(); j++) {
                assertFalse(r.overlaps(rects.get(j)), "buttons must not overlap");
            }
        }
    }

    @Test
    void wideScreenHasTwoEvenRowsAndCompactSearch() {
        int w = 760;
        double[] r1 = {54, 64, 110};
        double[] r2 = {56, 82, 48, 46, 46, 40, 82, 66};
        MainToolbarLayout.Layout l = MainToolbarLayout.compute(100, w, 480, 18, 4, 0.44, r1, r2, 66);
        assertEquals(4, l.row1().size());
        assertEquals(8, l.row2().size());
        assertNonOverlapping(l.all(), 100, 100 + w);
        double ratio = (double) l.row1().get(0).width() / w;
        assertTrue(ratio >= 0.40 && ratio <= 0.50, "search width ratio " + ratio);
        // Equal spacing between consecutive buttons on row 2.
        for (int i = 1; i < l.row2().size(); i++) {
            assertEquals(4, l.row2().get(i).x() - l.row2().get(i - 1).right());
        }
        assertTrue(l.listTop() < 78, "list top moves up from old three-row 94");
        assertTrue(l.listBottom() >= 480 - 34, "list extends close to bottom bar");
        assertTrue(l.bodyHeight() > 480 - 94 - 44, "body taller than old three-row layout");
        assertEquals(l.row2().get(l.row2().size() - 1), l.hintButton(), "hint slot is last row2 button");
        assertEquals(100 + w, l.hintButton().right(), "hint button right-aligned");
    }

    @Test
    void splitTwoRowToolbarWithHeaderHelpKeepsClustersCleanAndNonOverlapping() {
        int contentW = 760;
        double[] r1 = {70, 76, 86};
        double[] r2 = {86, 52, 92, 62, 62};
        MainToolbarLayout.Layout l = MainToolbarLayout.computeSplit(100, contentW, 480, 18, 5,
                0.48, r1, r2, 2, true, 22);
        assertEquals(4, l.row1().size());
        assertEquals(5, l.row2().size());
        assertNonOverlapping(l.all(), 100, 100 + contentW);
        assertTrue(l.row2SplitX() > l.row2().get(1).right());
        assertTrue(l.row2SplitX() < l.row2().get(2).x());
        assertEquals(100 + contentW, l.hintButton().right());
        assertTrue(l.hintButton().bottom() < l.row1().get(0).y(), "header help sits above row 1");
    }

    @Test
    void narrowScreenStillDoesNotOverlap() {
        MainToolbarLayout.Layout l = MainToolbarLayout.compute(10, 320, 360, 18, 4, 0.44,
                new double[]{54, 64, 100}, new double[]{50, 70, 40, 40, 40, 30, 70, 60}, 60);
        assertNonOverlapping(l.all(), 10, 330);
        assertTrue(l.hintButton().right() <= 330);
    }

    @Test
    void compactToolbarAndDropdownsDoNotOverlapAt1600Scale2And640() {
        for (int[] wh : new int[][]{{800, 450}, {640, 360}}) {
            int w = UiTestWidth(wh[0]);
            double[] r1 = {60, 60, 90};
            double[] r2 = {56, 82, 48, 40, 48, 48, 58};
            MainToolbarLayout.Layout l = MainToolbarLayout.compute(20, w, wh[1], 20, 4, 0.44, r1, r2, 60);
            assertNonOverlapping(l.all(), 20, 20 + w);
            assertEquals(l.row2().get(6), l.hintButton());
            List<MainToolbarLayout.Rect> pop = MainToolbarLayout.popupItems(l.row2().get(4), 3, 20, 130, 2, wh[0], wh[1]);
            assertEquals(3, pop.size());
            assertNonOverlapping(pop, 0, wh[0]);
            for (MainToolbarLayout.Rect r : pop) {
                assertTrue(r.bottom() <= wh[1], "popup stays above bottom");
                assertFalse(r.overlaps(l.row1().get(0)), "popup must not cover search box");
            }
        }
    }

    private static int UiTestWidth(int screenW) { return screenW - 40; }
}

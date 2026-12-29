package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KeyboardLayoutMathTest {
    @Test
    void wideWindowsGiveKeyboardMoreRoomWithoutChangingSmallScreenBounds() {
        assertEquals(940, KeyboardLayoutMath.contentWidth(1280));
        assertEquals(304, KeyboardLayoutMath.contentWidth(320));
        assertTrue(KeyboardLayoutMath.contentWidth(1280) > Ui.WIDE);
    }

    @Test
    void legendUsesAvailableHeightInsteadOfAFixedTwoRowCap() {
        assertEquals(102, KeyboardLayoutMath.legendHeight(20, 102));
        assertEquals(78, KeyboardLayoutMath.legendHeight(5, 300));
        assertEquals(54, KeyboardLayoutMath.legendHeight(20, 54));
        assertEquals(32, KeyboardLayoutMath.legendHeight(1, 300));
        assertTrue(KeyboardLayoutMath.legendHeight(20, 180)
                > KeyboardLayoutMath.legendHeight(20, 54));
    }

    @Test
    void savedSpaceAndExtraWidthCanEnlargeKeyboard() {
        int before = (int) Math.max(8, Math.min(40, Math.min((760 - 24 - 76) / 23.5, 300 / 6.0)));
        int after = KeyboardLayoutMath.keyUnit(840, 340, 23.5, 6, false);
        assertTrue(after > before);
        assertTrue(KeyboardLayoutMath.keyUnit(840, 1000, 23.5, 6, false) <= 52);
    }

    @Test
    void compactMouseReservationsReleaseWidthToTheKeyboard() {
        assertEquals(56, KeyboardLayoutMath.mouseAreaWidth(false));
        assertEquals(68, KeyboardLayoutMath.mouseAreaWidth(true));
        int plain = KeyboardLayoutMath.keyUnit(840, 340, 23.5, 6, false);
        int five = KeyboardLayoutMath.keyUnit(840, 340, 23.5, 6, true);
        assertTrue(plain >= five);
        assertTrue(KeyboardLayoutMath.SIDE_MOUSE_AREA_W < 72);
    }


    @Test
    void measuredToolbarWidthsNeverOverlapAtCommonOrTinyWidths() {
        int[] labels = {62, 104, 84, 42};
        for (int total : new int[]{160, 304, 480, 760, 940}) {
            int[] widths = KeyboardLayoutMath.fitButtonWidths(labels, total, 4, 28);
            int x = 0;
            for (int width : widths) {
                assertTrue(width > 0);
                x += width + 4;
            }
            assertTrue(x - 4 <= total);
        }
        int[] exact = KeyboardLayoutMath.fitButtonWidths(labels, 304, 4, 28);
        assertArrayEquals(labels, exact, "wide enough layouts keep every full measured label");
    }

    @Test
    void integratedMouseSideButtonsStayAttachedAndInsideContent() {
        int contentX = 8;
        int mouseX = KeyboardLayoutMath.mouseX(contentX, 940);
        int sideX = KeyboardLayoutMath.sideButtonX(mouseX);
        assertEquals(contentX + 940 - KeyboardLayoutMath.MOUSE_BODY_W, mouseX);
        assertTrue(sideX < mouseX);
        assertTrue(sideX >= contentX + 940 - KeyboardLayoutMath.SIDE_MOUSE_AREA_W);
        assertTrue(KeyboardLayoutMath.SIDE_MOUSE_AREA_W >= KeyboardLayoutMath.MOUSE_BODY_W
                + (mouseX - sideX));
    }

    @Test
    void entranceClockIsExactlyEightyPercentWithoutChangingGeometry() {
        assertEquals(144, KeyboardLayoutMath.entranceTime(180));
        assertEquals(176, KeyboardLayoutMath.entranceTime(220));
        assertEquals(32, KeyboardLayoutMath.entranceTime(40));
        assertEquals(352, KeyboardLayoutMath.entranceTime(180)
                + KeyboardLayoutMath.entranceTime(220) + KeyboardLayoutMath.entranceTime(40));
    }
}

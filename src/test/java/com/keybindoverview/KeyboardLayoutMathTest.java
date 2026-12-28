package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KeyboardLayoutMathTest {
    @Test
    void wideWindowsGiveKeyboardMoreRoomWithoutChangingSmallScreenBounds() {
        assertEquals(880, KeyboardLayoutMath.contentWidth(1280));
        assertEquals(304, KeyboardLayoutMath.contentWidth(320));
        assertTrue(KeyboardLayoutMath.contentWidth(1280) > Ui.WIDE);
    }

    @Test
    void legendHasBoundedViewportAtEveryWindowHeight() {
        assertEquals(54, KeyboardLayoutMath.legendHeight(20, 800));
        assertEquals(54, KeyboardLayoutMath.legendHeight(7, 533));
        assertEquals(46, KeyboardLayoutMath.legendHeight(20, 200));
        assertEquals(46, KeyboardLayoutMath.legendHeight(1, 800));
    }

    @Test
    void savedSpaceAndExtraWidthCanEnlargeKeyboard() {
        int before = (int) Math.max(8, Math.min(40, Math.min((760 - 24 - 76) / 23.5, 300 / 6.0)));
        int after = KeyboardLayoutMath.keyUnit(840, 340, 23.5, 6, false);
        assertTrue(after > before);
        assertTrue(KeyboardLayoutMath.keyUnit(840, 1000, 23.5, 6, false) <= 48);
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
    void integratedMouseSideButtonsStayAttachedAndInsideContent() {
        int contentX = 8;
        int mouseX = KeyboardLayoutMath.mouseX(contentX, 880);
        int sideX = KeyboardLayoutMath.sideButtonX(mouseX);
        assertEquals(contentX + 880 - KeyboardLayoutMath.MOUSE_BODY_W, mouseX);
        assertTrue(sideX < mouseX);
        assertTrue(sideX >= contentX + 880 - KeyboardLayoutMath.SIDE_MOUSE_AREA_W);
        assertTrue(KeyboardLayoutMath.SIDE_MOUSE_AREA_W >= KeyboardLayoutMath.MOUSE_BODY_W
                + (mouseX - sideX));
    }

}

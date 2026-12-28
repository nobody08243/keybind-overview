package com.keybindoverview;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IndexBarHitMathTest {
    @Test
    void onlyVisibleExistingLabelRowsHit() {
        assertEquals(3, IndexBarHitMath.indexAt(905, 119, 900, 940, 100, 18, 5, 2, 8));
        assertEquals(-1, IndexBarHitMath.indexAt(899, 119, 900, 940, 100, 18, 5, 2, 8));
        assertEquals(-1, IndexBarHitMath.indexAt(940, 119, 900, 940, 100, 18, 5, 2, 8));
        assertEquals(-1, IndexBarHitMath.indexAt(905, 99, 900, 940, 100, 18, 5, 2, 8));
        assertEquals(-1, IndexBarHitMath.indexAt(905, 190, 900, 940, 100, 18, 5, 2, 8));
        assertEquals(-1, IndexBarHitMath.indexAt(905, 155, 900, 940, 100, 18, 5, 2, 4));
    }

    @Test
    void arrowsTrackGapsAndClippedRemainderDoNotAliasTheFirstOrLastMod() {
        assertEquals(-1, IndexBarHitMath.indexAt(880, 105, 900, 940, 100, 18, 5, 0, 20));
        assertEquals(-1, IndexBarHitMath.indexAt(905, 94, 900, 940, 100, 18, 5, 0, 20));
        assertEquals(-1, IndexBarHitMath.indexAt(905, 190, 900, 940, 100, 18, 5, 15, 20));
        assertEquals(-1, IndexBarHitMath.indexAt(905, 100, 900, 940, 100, 0, 5, 0, 20));
    }

    @Test
    void fullNameTooltipOnlyHitsTheMiddleOfLongNameViewport() {
        int left = 900;
        int right = 940;
        int rowTop = 100;
        // Scrollbar and nearby right-side padding never show the mod-name tooltip.
        assertFalse(IndexBarHitMath.nameTextAt(896, 109, left, right, 180, rowTop, 18, 9));
        assertFalse(IndexBarHitMath.nameTextAt(900, 109, left, right, 180, rowTop, 18, 9));
        assertFalse(IndexBarHitMath.nameTextAt(903, 109, left, right, 180, rowTop, 18, 9));
        assertFalse(IndexBarHitMath.nameTextAt(936, 109, left, right, 180, rowTop, 18, 9));
        assertFalse(IndexBarHitMath.nameTextAt(939, 109, left, right, 180, rowTop, 18, 9));
        assertTrue(IndexBarHitMath.nameTextAt(912, 109, left, right, 180, rowTop, 18, 9));
        assertTrue(IndexBarHitMath.nameTextAt(928, 109, left, right, 180, rowTop, 18, 9));
        // Vertical row padding, space below the clipped row and points beyond it are inert.
        assertFalse(IndexBarHitMath.nameTextAt(920, 102, left, right, 180, rowTop, 18, 9));
        assertFalse(IndexBarHitMath.nameTextAt(920, 116, left, right, 180, rowTop, 18, 9));
        assertFalse(IndexBarHitMath.nameTextAt(920, 119, left, right, 180, rowTop, 18, 9));
        assertFalse(IndexBarHitMath.nameTextAt(940, 109, left, right, 180, rowTop, 18, 9));
    }

    @Test
    void shortNameTooltipUsesItsCenteredTextNotBlankItemPadding() {
        // Text width 12 is centered at x=914..926 inside 900..940; middle 60% is about 916..922.
        assertFalse(IndexBarHitMath.nameTextAt(905, 109, 900, 940, 12, 100, 18, 9));
        assertFalse(IndexBarHitMath.nameTextAt(914, 109, 900, 940, 12, 100, 18, 9));
        assertFalse(IndexBarHitMath.nameTextAt(924, 109, 900, 940, 12, 100, 18, 9));
        assertTrue(IndexBarHitMath.nameTextAt(919, 109, 900, 940, 12, 100, 18, 9));
        // Clicking still uses the whole visible item even where tooltip hover is false.
        assertEquals(2, IndexBarHitMath.indexAt(905, 109, 900, 940, 100, 18, 5, 2, 8));
        assertFalse(IndexBarHitMath.nameTextAt(905, 109, 900, 940, 12, 100, 18, 9));
    }
}

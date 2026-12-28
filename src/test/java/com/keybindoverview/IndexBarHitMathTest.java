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
}

package com.keybindoverview;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IndexMarqueeTest {
    @Test
    void shortTextNeverMoves() {
        for (long t : new long[]{0, 900, 10_000, 100_000}) {
            assertEquals(0, IndexMarquee.offset(80, 100, t));
        }
    }

    @Test
    void longTextWaitsTravelsOnceAndRestsBeforeRestarting() {
        int overflow = 140;
        assertEquals(0, IndexMarquee.offset(240, 100, 0));
        assertEquals(0, IndexMarquee.offset(240, 100, IndexMarquee.START_DWELL_MS));
        long travel = Math.round(overflow * 1000.0 / IndexMarquee.PIXELS_PER_SECOND);
        int middle = IndexMarquee.offset(240, 100, IndexMarquee.START_DWELL_MS + travel / 2);
        assertTrue(middle > 0 && middle < overflow);
        assertEquals(overflow, IndexMarquee.offset(240, 100, IndexMarquee.START_DWELL_MS + travel));
        assertEquals(overflow, IndexMarquee.offset(240, 100,
                IndexMarquee.START_DWELL_MS + travel + IndexMarquee.END_DWELL_MS - 1));
        assertEquals(0, IndexMarquee.offset(240, 100,
                IndexMarquee.START_DWELL_MS + travel + IndexMarquee.END_DWELL_MS));
    }

    @Test
    void elapsedTimeNotFrameCountControlsPosition() {
        assertEquals(IndexMarquee.offset(400, 120, 2500), IndexMarquee.offset(400, 120, 2500));
        assertEquals(0, IndexMarquee.offset(400, 120, -50));
        assertEquals(0, IndexMarquee.offset(400, 0, 5000));
    }
}

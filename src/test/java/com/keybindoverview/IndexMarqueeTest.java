package com.keybindoverview;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IndexMarqueeTest {
    @Test
    void shortNamesStayStillAndLongNamesUseTheWholeTextPlusGapCycle() {
        assertEquals(0, IndexMarquee.offset(80, 100, 20_000));
        int textWidth = 162;
        int period = IndexMarquee.period(textWidth);
        assertEquals(textWidth + IndexMarquee.GAP_PX, period);
        long cycleMs = (long) Math.ceil(period * 1000.0 / IndexMarquee.PIXELS_PER_SECOND);
        assertEquals(0, IndexMarquee.offset(textWidth, 100, 699));
        assertTrue(IndexMarquee.offset(textWidth, 100, 2_000) > 0);
        assertEquals(0, IndexMarquee.offset(textWidth, 100,
                IndexMarquee.START_DWELL_MS + Math.round(period * 1000.0 / IndexMarquee.PIXELS_PER_SECOND)));
        assertEquals(textWidth, IndexMarquee.offset(textWidth, 100,
                IndexMarquee.START_DWELL_MS + Math.round(textWidth * 1000.0 / IndexMarquee.PIXELS_PER_SECOND)),
                "the first copy has fully left before its duplicate reaches the viewport");
        assertEquals(IndexMarquee.offset(textWidth, 100, 4_321),
                IndexMarquee.offset(textWidth, 100, 4_321 + cycleMs));
    }

    @Test
    void offsetUsesElapsedMillisecondsNotFrameCountAndIsSlower() {
        assertEquals(18f, IndexMarquee.PIXELS_PER_SECOND);
        for (long t : new long[]{0, 699, 700, 900, 1_500, 3_000, 4_000}) {
            int expected = IndexMarquee.offset(300, 100, t);
            int last = -1;
            for (long frame = 0; frame <= t; frame += 7) last = IndexMarquee.offset(300, 100, frame);
            if (t % 7 == 0) assertEquals(expected, last);
            assertEquals(expected, IndexMarquee.offset(300, 100, t));
        }
        assertEquals(9, IndexMarquee.offset(300, 100, IndexMarquee.START_DWELL_MS + 500));
    }

    @Test
    void hoverFreezesAndResumeContinuesWithoutJumping() {
        IndexMarquee.Clock clock = new IndexMarquee.Clock();
        assertEquals(0, clock.offset(240, 100, 1_000, false));
        assertEquals(0, clock.offset(240, 100, 1_700, false));
        int moving = clock.offset(240, 100, 2_200, false);
        assertTrue(moving > 0);
        assertEquals(moving, clock.offset(240, 100, 2_250, true));
        assertEquals(moving, clock.offset(240, 100, 7_250, true));
        assertEquals(moving, clock.offset(240, 100, 7_300, false));
        assertTrue(clock.offset(240, 100, 7_500, false) > moving);
    }

    @Test
    void invalidOrShortGeometryResetsStaleAnimation() {
        IndexMarquee.Clock clock = new IndexMarquee.Clock();
        assertEquals(0, IndexMarquee.offset(240, 0, 1_000));
        assertEquals(0, IndexMarquee.offset(240, 100, -100));
        assertEquals(0, clock.offset(240, 100, 1_000, false));
        assertTrue(clock.offset(240, 100, 2_000, false) > 0);
        assertEquals(0, clock.offset(40, 100, 2_100, false));
        assertEquals(0, clock.offset(240, 100, 5_000, false));
    }
}

package com.keybindoverview;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IndexMarqueeTest {
    @Test
    void shortNamesStayStillAndLongNamesCoverTheWholeString() {
        assertEquals(0, IndexMarquee.offset(80, 100, 20_000));
        int textWidth = 240;
        int viewport = 100;
        int overflow = textWidth - viewport;
        long travel = Math.round(overflow * 1000.0 / IndexMarquee.PIXELS_PER_SECOND);
        long cycle = IndexMarquee.START_DWELL_MS + travel + IndexMarquee.END_DWELL_MS;
        List<Integer> samples = new ArrayList<>();
        for (long t = 0; t < cycle; t += 16) samples.add(IndexMarquee.offset(textWidth, viewport, t));
        samples.add(IndexMarquee.offset(textWidth, viewport, cycle));
        assertEquals(0, samples.getFirst());
        assertEquals(overflow, samples.stream().mapToInt(Integer::intValue).max().orElseThrow());
        assertEquals(textWidth, overflow + viewport, "the final visible window includes the string end");
        for (int i = 1; i < samples.size() - 1; i++) {
            assertTrue(samples.get(i) >= samples.get(i - 1), "one-way reveal before the cycle restart");
        }
        assertEquals(0, samples.getLast());
        assertEquals(IndexMarquee.offset(textWidth, viewport, 777),
                IndexMarquee.offset(textWidth, viewport, cycle + 777));
    }

    @Test
    void offsetUsesElapsedMillisecondsNotFrameCount() {
        for (long t : new long[]{0, 699, 700, 900, 1_500, 3_000, 4_000}) {
            int expected = IndexMarquee.offset(300, 100, t);
            int last = -1;
            for (long frame = 0; frame <= t; frame += 7) last = IndexMarquee.offset(300, 100, frame);
            if (t % 7 == 0) assertEquals(expected, last);
            assertEquals(expected, IndexMarquee.offset(300, 100, t));
        }
    }

    @Test
    void hoverFreezesAndResumeContinuesWithoutJumping() {
        IndexMarquee.Clock clock = new IndexMarquee.Clock();
        assertEquals(0, clock.offset(240, 100, 1_000, false));
        assertEquals(0, clock.offset(240, 100, 1_700, false));
        int moving = clock.offset(240, 100, 2_200, false);
        assertTrue(moving > 0);
        assertEquals(moving, clock.offset(240, 100, 2_250, true));
        assertEquals(moving, clock.offset(240, 100, 7_250, true), "hover time must not advance the text");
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
        assertEquals(0, clock.offset(240, 100, 5_000, false), "a newly long name restarts at its beginning");
    }
}

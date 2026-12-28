package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScrollDragMathTest {
    @Test
    void entireVisibleThumbIsHitIncludingBothEdges() {
        assertTrue(ScrollDragMath.inside(100, 100, 30));
        assertTrue(ScrollDragMath.inside(115, 100, 30));
        assertTrue(ScrollDragMath.inside(130, 100, 30));
        assertFalse(ScrollDragMath.inside(99.99, 100, 30));
        assertFalse(ScrollDragMath.inside(130.01, 100, 30));
    }

    @Test
    void dragPreservesGrabOffsetInsteadOfJumpingToThumbCenter() {
        double trackY = 90;
        int trackHeight = 300;
        int thumbHeight = 45;
        int maxScroll = 720;
        double initialScroll = 173;
        double thumbY = trackY + initialScroll / maxScroll * (trackHeight - thumbHeight);
        double grab = ScrollDragMath.grabOffset(thumbY + 7.25, thumbY, thumbHeight);

        assertEquals(initialScroll, ScrollDragMath.scrollForDrag(thumbY + 7.25, trackY,
                trackHeight, thumbHeight, maxScroll, grab), 0.000001);
        double down = ScrollDragMath.scrollForDrag(thumbY + 17.25, trackY,
                trackHeight, thumbHeight, maxScroll, grab);
        assertTrue(down > initialScroll);
        assertEquals(initialScroll + 10.0 / (trackHeight - thumbHeight) * maxScroll, down, 0.000001);
    }

    @Test
    void outOfBoundsAndDegenerateTracksClampWithoutJitter() {
        double grab = 11;
        assertEquals(0, ScrollDragMath.scrollForDrag(-500, 90, 300, 45, 720, grab));
        assertEquals(720, ScrollDragMath.scrollForDrag(900, 90, 300, 45, 720, grab));
        assertEquals(0, ScrollDragMath.scrollForDrag(120, 90, 300, 45, 0, grab));
        assertEquals(0, ScrollDragMath.scrollForDrag(120, 90, 30, 30, 720, grab));
    }

    @Test
    void fractionalGuiCoordinatesRemainContinuous() {
        double grab = ScrollDragMath.grabOffset(103.75, 100.5, 28);
        double previous = ScrollDragMath.scrollForDrag(103.75, 90.5, 211, 28, 487, grab);
        for (int i = 1; i <= 100; i++) {
            double next = ScrollDragMath.scrollForDrag(103.75 + i * 0.25,
                    90.5, 211, 28, 487, grab);
            assertTrue(next >= previous);
            previous = next;
        }
    }
}

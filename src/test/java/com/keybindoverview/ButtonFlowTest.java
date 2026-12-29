package com.keybindoverview;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ButtonFlowTest {
    @Test void wrapsUsingMeasuredWidthsWithoutLeavingBounds() {
        var result = ButtonFlow.flow(List.of(120, 100, 110, 80), 10, 20, 250, 4, 20);
        assertTrue(result.rects().get(2).y() > result.rects().get(0).y());
        assertTrue(ButtonFlow.inside(result.rects(), 10, 20, 250, result.bottom() - 20));
        assertEquals(120, result.rects().get(0).width());
        assertEquals(10, result.rects().get(2).x());
    }

    @Test void longButtonGetsWholeNextRowInsteadOfNegativeSpace() {
        var result = ButtonFlow.flow(List.of(40, 120, 60), 0, 0, 200, 4, 20);
        assertEquals(0, result.rects().get(1).y());
        assertTrue(result.rects().get(2).y() > 0);
        assertTrue(ButtonFlow.inside(result.rects(), 0, 0, 200, result.bottom()));
    }

    @Test void veryLongTextIsBoundedAndEveryHitRectMatchesItsDrawingRect() {
        var result = ButtonFlow.flow(List.of(900, 30), 7, 9, 120, 4, 18);
        assertEquals(120, result.rects().get(0).width());
        for (var rect : result.rects()) {
            assertTrue(rect.contains(rect.x(), rect.y()));
            assertTrue(rect.contains(rect.right() - 0.01, rect.bottom() - 0.01));
            assertFalse(rect.contains(rect.right(), rect.y()));
        }
        assertTrue(ButtonFlow.inside(result.rects(), 7, 9, 120, result.bottom() - 9));
    }

    @Test void emptyFlowHasNoPhantomButtonAndRejectsInvalidBounds() {
        assertEquals(15, ButtonFlow.flow(List.of(), 0, 15, 100, 4, 20).bottom());
        assertThrows(IllegalArgumentException.class, () -> ButtonFlow.flow(List.of(20), 0, 0, 0, 4, 20));
    }
}

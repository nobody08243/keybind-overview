package com.keybindoverview;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class UndoHistoryTest {
    private record BindingSnapshot(String primary, List<String> amecsModifiers) {}

    @Test void emptyHistoryIsUnavailableAndSuccessfulChangeBecomesImmediatelyUndoable() {
        UndoHistory<BindingSnapshot> history = new UndoHistory<>(50);
        assertFalse(history.canUndo());
        assertNull(history.pop());
        var before = new BindingSnapshot("key.keyboard.i", List.of("key.keyboard.left.alt",
                "key.keyboard.left.control"));
        history.push(before);
        assertTrue(history.canUndo());
        assertEquals(before, history.peek());
        assertEquals(before, history.pop());
        assertEquals(List.of("key.keyboard.left.alt", "key.keyboard.left.control"), before.amecsModifiers());
        assertFalse(history.canUndo());
    }

    @Test void chronologicalBindingAndCatalogChangesShareOneStack() {
        UndoHistory<String> history = new UndoHistory<>(50);
        history.push("binding:before");
        history.push("catalog:before");
        assertEquals("catalog:before", history.pop());
        assertEquals("binding:before", history.pop());
        assertFalse(history.canUndo());
    }

    @Test void capacityDropsOnlyTheOldestEntry() {
        UndoHistory<Integer> history = new UndoHistory<>(2);
        history.push(1);
        history.push(2);
        history.push(3);
        assertEquals(2, history.size());
        assertEquals(3, history.pop());
        assertEquals(2, history.pop());
        assertNull(history.pop());
    }

    @Test void availableUndoUsesExactlyTheDrawnMouseHitRectangle() {
        var rect = ButtonFlow.flow(List.of(80), 10, 20, 200, 4, 18).rects().get(0);
        UndoHistory<String> history = new UndoHistory<>(4);
        history.push("before");
        boolean clicked = history.canUndo() && rect.contains(11, 21);
        if (clicked) assertEquals("before", history.pop());
        assertTrue(clicked);
        assertFalse(history.canUndo());
        assertFalse(history.canUndo() && rect.contains(11, 21));
        assertFalse(rect.contains(rect.right(), 21));
        assertFalse(rect.contains(11, rect.bottom()));
    }
}

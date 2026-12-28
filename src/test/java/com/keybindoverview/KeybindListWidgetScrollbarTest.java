package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KeybindListWidgetScrollbarTest {
    @Test
    void renderedTrackAndEveryThumbColumnShareTheShiftedCoordinate() {
        KeybindListWidget list = new KeybindListWidget(null, 220, 180, 40, 18);
        java.util.List<KeybindListWidget.Row> rows = new java.util.ArrayList<>();
        for (int i = 0; i < 30; i++) {
            rows.add(new KeybindListWidget.HeaderRow(
                    "mod" + i, "", 0, 180, "mod" + i, false, key -> {}));
        }
        list.setRows(rows);
        int trackX = list.scrollBarX();
        assertEquals(list.getRowRight() + 8 - KeybindListWidget.SCROLLBAR_SHIFT_LEFT, trackX);
        for (int x = trackX; x <= trackX + AbstractSelectionListWidth.WIDTH; x++) {
            assertTrue(list.isScrollbarAt(x, 50), "visible thumb column " + x);
        }
        assertFalse(list.isScrollbarAt(trackX - 3, 50));
        assertFalse(list.isScrollbarAt(trackX + AbstractSelectionListWidth.WIDTH + 3, 50));
    }

    @Test
    void movingOrScalingTheListMovesTheSameTrackWithoutAnOffset() {
        KeybindListWidget list = new KeybindListWidget(null, 220, 180, 40, 18);
        int before = list.scrollBarX();
        list.setX(list.getX() + 20);
        assertEquals(before + 20, list.scrollBarX());
        // Screen mouse coordinates are already GUI-scaled; the same logical column still hits.
        assertEquals(list.getRowRight() + 4, list.scrollBarX());
    }


    @Test
    void rightEdgeStartsADragAndPreservesTheThumbGrabOffset() {
        KeybindListWidget list = populatedList();
        int trackX = list.scrollBarX();
        net.minecraft.client.input.MouseButtonEvent down =
                new net.minecraft.client.input.MouseButtonEvent(trackX + 6, 50,
                        new net.minecraft.client.input.MouseButtonInfo(0, 0));
        assertTrue(list.isScrollbarAt(down.x(), down.y()));
        assertTrue(list.updateScrolling(down));
        assertTrue(list.isScrollbarDragging());
        assertEquals(0, list.scrollAmount(), 0.000001);
        net.minecraft.client.input.MouseButtonEvent drag =
                new net.minecraft.client.input.MouseButtonEvent(trackX + 6, 70,
                        new net.minecraft.client.input.MouseButtonInfo(0, 0));
        assertTrue(list.mouseDragged(drag, 0, 20));
        assertEquals(60, list.scrollAmount(), 0.25,
                "Minecraft reserves one fractional content pixel; the 20px drag still maps linearly");
        list.onRelease(drag);
        assertFalse(list.isScrollbarDragging());
    }

    private static KeybindListWidget populatedList() {
        KeybindListWidget list = new KeybindListWidget(null, 220, 180, 40, 18);
        java.util.List<KeybindListWidget.Row> rows = new java.util.ArrayList<>();
        for (int i = 0; i < 30; i++) {
            rows.add(new KeybindListWidget.HeaderRow(
                    "mod" + i, "", 0, 180, "mod" + i, false, key -> {}));
        }
        list.setRows(rows);
        return list;
    }

    /** Avoids a Minecraft bootstrap solely to read the public constant from its superclass. */
    private static final class AbstractSelectionListWidth {
        private static final int WIDTH = 6;
    }
}

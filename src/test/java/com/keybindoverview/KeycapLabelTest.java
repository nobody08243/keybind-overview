package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KeycapLabelTest {
    @Test
    void distinguishesNumpadDigitsAndTopRowZero() {
        assertEquals("KP0", KeybindLayout.shortKeyLabel("key.keyboard.keypad.0", "0"));
        assertEquals("KP9", KeybindLayout.shortKeyLabel("key.keyboard.keypad.9", "9"));
        assertEquals("KP.", KeybindLayout.shortKeyLabel("key.keyboard.keypad.decimal", "."));
        assertEquals("KPEnt", KeybindLayout.shortKeyLabel("key.keyboard.keypad.enter", "Ent"));
        assertEquals("0", KeybindLayout.shortKeyLabel("key.keyboard.0", "0"));

        String topZero = findLabel("key.keyboard.0");
        String padZero = findLabel("key.keyboard.keypad.0");
        assertEquals("0", topZero);
        assertEquals("KP0", padZero);
        assertNotEquals(topZero, padZero);
    }

    @Test
    void distinguishesLeftAndRightModifiersInLayout() {
        assertNotEquals(findLabel("key.keyboard.left.shift"), findLabel("key.keyboard.right.shift"));
        assertNotEquals(findLabel("key.keyboard.left.control"), findLabel("key.keyboard.right.control"));
        assertNotEquals(findLabel("key.keyboard.left.alt"), findLabel("key.keyboard.right.alt"));
        assertNotEquals(findLabel("key.keyboard.left.win"), findLabel("key.keyboard.right.win"));
        assertEquals("LCtrl", findLabel("key.keyboard.left.control"));
        assertEquals("RCtrl", findLabel("key.keyboard.right.control"));
    }

    private static String findLabel(String saveKey) {
        for (var row : KeybindLayout.ROWS) {
            for (var key : row) {
                if (saveKey.equals(key.saveKey())) return key.label();
            }
        }
        return fail("Missing key in layout: " + saveKey);
    }
}

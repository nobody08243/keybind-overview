package com.keybindoverview;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MouseButtonStateTest {
    @Test
    void ordinaryMouseHasNoPhantomSideButtons() {
        MouseButtonState state = new MouseButtonState();
        state.noteButton(0);
        state.noteButton(1);
        state.noteButton(2);
        assertFalse(state.hasSideButtons());
        assertEquals(3, KeybindLayout.mouseParts(state.hasSideButtons()).size());
    }

    @Test
    void standardSideEventOrExistingBindingLatchesFiveButtonView() {
        for (int button : List.of(3, 4)) {
            MouseButtonState event = new MouseButtonState();
            event.noteButton(button);
            assertTrue(event.hasSideButtons());
            assertEquals(5, KeybindLayout.mouseParts(event.hasSideButtons()).size());
        }
        for (String key : List.of("key.mouse.4", "key.mouse.5")) {
            MouseButtonState binding = new MouseButtonState();
            binding.noteBindings(List.of(key, "key.mouse.left"));
            assertTrue(binding.hasSideButtons());
        }
    }

    @Test
    void higherNumberedButtonsNeverSelectOrAppearInFiveButtonView() {
        for (int button = 5; button <= 8; button++) {
            MouseButtonState event = new MouseButtonState();
            event.noteButton(button);
            assertFalse(event.hasSideButtons());
            MouseButtonState binding = new MouseButtonState();
            binding.noteBindings(List.of("key.mouse." + (button + 1)));
            assertFalse(binding.hasSideButtons());
        }
        assertEquals(-1, MouseButtonState.buttonCode("key.mouse.not-a-number"));
        assertEquals(-1, MouseButtonState.buttonCode("key.keyboard.x"));
    }
}

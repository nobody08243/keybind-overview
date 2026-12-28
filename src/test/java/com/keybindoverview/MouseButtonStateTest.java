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
        assertTrue(KeybindLayout.mouseParts(3, true).stream()
                .noneMatch(p -> p.saveKey() != null && p.saveKey().matches("key\\.mouse\\.[4-8]")));
    }

    @Test
    void actualSideEventOrExistingSideBindingLatchesIntegratedView() {
        MouseButtonState event = new MouseButtonState();
        event.noteButton(3);
        assertTrue(event.hasSideButtons());
        MouseButtonState binding = new MouseButtonState();
        binding.noteBindings(List.of("key.mouse.8", "key.mouse.left"));
        assertTrue(binding.hasSideButtons());
        assertTrue(binding.isKnown(7));
    }

    @Test
    void m9IsReservedButNeverUsedAsSideViewEvidence() {
        MouseButtonState state = new MouseButtonState();
        assertEquals(8, MouseButtonState.buttonCode("key.mouse.9"));
        state.noteButton(8);
        assertTrue(state.isKnown(8));
        assertFalse(state.hasSideButtons());
        assertEquals(-1, MouseButtonState.buttonCode("key.mouse.not-a-number"));
        assertEquals(-1, MouseButtonState.buttonCode("key.keyboard.x"));
    }
}

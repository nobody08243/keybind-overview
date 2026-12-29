package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KeyTooltipTest {
    @Test
    void everyVisibleKeyboardAndMouseKeyHasAnUnboundExplanation() {
        for (KeybindLayout.LayoutMode mode : KeybindLayout.LayoutMode.values()) {
            for (var row : KeybindLayout.rowsFor(mode)) {
                for (KeybindLayout.Key key : row) {
                    if (key.isSpacer()) continue;
                    String tooltip = KeyTooltip.forKey(key.label(), "", "UNBOUND", "CLICK");
                    assertTrue(tooltip.startsWith(key.label()), key.saveKey());
                    assertTrue(tooltip.contains("UNBOUND"), key.saveKey());
                    assertFalse(tooltip.contains("CLICK"), key.saveKey());
                }
            }
        }
        for (boolean five : new boolean[]{false, true}) {
            for (var part : KeybindLayout.mouseParts(five)) {
                String name = part.label().isEmpty() ? part.saveKey() : part.label();
                String tooltip = KeyTooltip.forKey(name, "", "UNBOUND", "CLICK");
                assertTrue(tooltip.contains(name));
                assertTrue(tooltip.contains("UNBOUND"));
            }
        }
    }

    @Test
    void boundKeyIncludesClickHintAndBindingDetails() {
        String tooltip = KeyTooltip.forKey("I", "[Replay Mod] Position : Alt + I",
                "UNBOUND", "CLICK");
        assertTrue(tooltip.startsWith("I\nCLICK\n"));
        assertTrue(tooltip.contains("Alt + I"));
        assertFalse(tooltip.contains("UNBOUND"));
    }
}

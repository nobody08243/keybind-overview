package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MalilibTranslationTest {
    @Test
    void modProvidedTranslationAlwaysPrecedesRawId() {
        assertEquals("层模式 - 下一层", MalilibCompat.preferredDisplayName(
                "层模式 - 下一层", "Layer Mode Next", "layerModeNext"));
        assertEquals("打开 - 主菜单界面", MalilibCompat.preferredDisplayName(
                "打开 - 主菜单界面", "Open Gui Main Menu", "openGuiMainMenu"));
    }

    @Test
    void missingTranslationFallsBackToPrettyNameThenRawId() {
        assertEquals("Layer Mode Next", MalilibCompat.preferredDisplayName(
                null, "Layer Mode Next", "layerModeNext"));
        assertEquals("layerModeNext", MalilibCompat.preferredDisplayName(
                "", " ", "layerModeNext"));
        assertEquals("?", MalilibCompat.preferredDisplayName(null, null, null));
    }
}

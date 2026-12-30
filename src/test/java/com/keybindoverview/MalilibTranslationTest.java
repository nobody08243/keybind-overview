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

    @Test
    void guiDisplayNameTakesPrecedenceAndPreservesColorCodes() {
        assertEquals("§e打开主菜单", MalilibCompat.preferredDisplayName(
                "§e打开主菜单", "打开主菜单", "Open Main Menu", "openGuiMainMenu"));
        assertEquals("打开主菜单", MalilibCompat.preferredDisplayName(
                " ", "打开主菜单", "Open Main Menu", "openGuiMainMenu"));
    }

    @Test
    void stripsFormattingAndNormalizesCommentsSafely() {
        assertEquals("打开主菜单", MalilibCompat.stripFormatting("§e§l打开主菜单§r"));
        assertEquals("HexColor", MalilibCompat.stripFormatting("§x§f§f§5§5§0§0HexColor"));
        assertEquals("用于切换 HUD 显示\n§7支持热键", MalilibCompat.normalizeComment(
                "  用于切换 HUD 显示\r\n§7支持热键  ", "toggleHud"));
        assertEquals("", MalilibCompat.normalizeComment("minihud.config.comment.toggleHud", "toggleHud"));
        assertEquals("", MalilibCompat.normalizeComment("toggleHud", "toggleHud"));
    }
}

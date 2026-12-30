package com.keybindoverview;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class Fix168LogicTest {
    @Test
    void commentOnlyHitsSortAfterNameAndPinyinHitsStably() {
        assertEquals(List.of(3, 1, 4, 0, 2), SearchUtil.qualityOrder(List.of(1, 2, 1, 3, 2)));
        assertEquals(List.of(0, 1, 2), SearchUtil.qualityOrder(List.of(2, 2, 2)));
    }

    @Test
    void malformedJsonDetailStripsClassNamesUrlsPathsAndUnrenderableGlyphs() {
        String raw = "com.google.gson.stream.MalformedJsonException: Expected value at line 3 https://example.com/x.json C:\\temp\\broken.json \uFFFD";
        String clean = CatalogErrorText.cleanDetail(raw);
        assertFalse(clean.contains("MalformedJsonException"));
        assertFalse(clean.contains("com.google"));
        assertFalse(clean.contains("http"));
        assertFalse(clean.contains("C:\\"));
        assertFalse(clean.contains("\uFFFD"));
        assertEquals("broken.json", CatalogErrorText.fileNameOf("read C:\\temp\\broken.json failed"));
        assertTrue(CatalogErrorText.cleanDetail("  \u0001\uFFFD ").isEmpty());
    }

    @Test
    void levelLabelKeysExistInAllThreeLanguagesAndTraditionalIsUsed() throws Exception {
        String hard = CoexistenceRules.levelLabelKey("HARD");
        assertEquals("gui.keybindoverview.coexistence_level_hard", hard);
        assertEquals("gui.keybindoverview.coexistence_level_soft", CoexistenceRules.levelLabelKey("SOFT"));
        assertEquals("gui.keybindoverview.coexistence_level_potential", CoexistenceRules.levelLabelKey("POTENTIAL"));
        for (String lang : List.of("en_us", "zh_cn", "zh_tw")) {
            String json = Files.readString(Path.of("src/main/resources/assets/keybindoverview/lang", lang + ".json"));
            assertTrue(json.contains(hard), lang + " missing hard key");
            assertTrue(json.contains("gui.keybindoverview.coexistence_fallback_notice"));
            assertTrue(json.contains("gui.keybindoverview.catalog_error_select_hint"));
        }
        String tw = Files.readString(Path.of("src/main/resources/assets/keybindoverview/lang/zh_tw.json"));
        assertTrue(tw.contains("硬衝突") && tw.contains("軟衝突"));
        assertFalse(tw.contains("软冲突"));
    }

    @Test
    void keycapHitIndexUsesSameRectsAndPicksTopmostWithinBounds() {
        List<int[]> boxes = List.of(new int[]{0, 0, 40, 20}, new int[]{50, 0, 90, 20}, new int[]{60, 5, 80, 15});
        assertEquals(0, KeyboardLayoutMath.hitBoxIndex(boxes, 10, 10));
        assertEquals(2, KeyboardLayoutMath.hitBoxIndex(boxes, 65, 8));
        assertEquals(1, KeyboardLayoutMath.hitBoxIndex(boxes, 85, 18));
        assertEquals(-1, KeyboardLayoutMath.hitBoxIndex(boxes, 45, 10));
        assertEquals(-1, KeyboardLayoutMath.hitBoxIndex(boxes, 40, 5));
    }
}
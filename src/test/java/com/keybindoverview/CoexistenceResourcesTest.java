package com.keybindoverview;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CoexistenceResourcesTest {
    @Test
    void builtInResourceContainsOnlyTheVerifiedLitematicaUsePair() throws Exception {
        try (var in = getClass().getResourceAsStream("/assets/keybindoverview/coexistence-rules.json")) {
            assertNotNull(in);
            List<CoexistenceRule> rules = CoexistenceRules.readBuiltIns(in);
            assertEquals(1, rules.size());
            CoexistenceRule rule = rules.get(0);
            assertEquals("vanilla:key.use", rule.pair().secondId());
            assertEquals("malilib:Litematica/litematica.hotkeys.category.generic_hotkeys/easyPlaceUseKey",
                    rule.pair().firstId());
            assertFalse(rule.evidence().isEmpty());
            assertTrue(rule.evidence().stream().allMatch(e ->
                    "d1bd3ea91bd32c42a8dbecd0ab64385027f63d6d".equals(e.commit())));
        }
    }

    @Test
    void allThreeLanguagesHaveTheSameKeysAndRequiredChineseCopy() throws Exception {
        Path lang = Path.of("src/main/resources/assets/keybindoverview/lang");
        var en = JsonParser.parseString(Files.readString(lang.resolve("en_us.json"), StandardCharsets.UTF_8))
                .getAsJsonObject();
        var cn = JsonParser.parseString(Files.readString(lang.resolve("zh_cn.json"), StandardCharsets.UTF_8))
                .getAsJsonObject();
        var tw = JsonParser.parseString(Files.readString(lang.resolve("zh_tw.json"), StandardCharsets.UTF_8))
                .getAsJsonObject();
        assertEquals(en.keySet(), cn.keySet());
        assertEquals(en.keySet(), tw.keySet());
        assertEquals("智能冲突过滤", cn.get("gui.keybindoverview.smart_filter").getAsString());
        assertEquals("隐藏已确认可共存的重复按键", cn.get("gui.keybindoverview.smart_filter_desc").getAsString());
        assertTrue(cn.has("coexistence.reason.litematica_easy_place_use"));
    }
}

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
    void packagedDefaultsContainNoCoexistenceRules() throws Exception {
        try (var in = getClass().getResourceAsStream("/assets/keybindoverview/coexistence-rules.json")) {
            assertNotNull(in);
            assertTrue(CoexistenceRules.readBuiltIns(in).isEmpty());
        }
    }

    @Test
    void manuallyCreatedLegacyPairSurvivesWithoutTheOldBuiltIn() throws Exception {
        String json = "{\"schemaVersion\":1,\"smartFilterEnabled\":true,\"userRules\":[{"
                + "\"firstId\":\"vanilla:key.use\",\"secondId\":\"malilib:Litematica/litematica.hotkeys.category.generic_hotkeys/easyPlaceUseKey\",\"enabled\":true}]}";
        var parsed = CoexistenceRules.readUser(json, List.of(), true);
        assertEquals(1, parsed.state().confirmedPairs().size());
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

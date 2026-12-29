package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies the resource packs consumed directly by Minecraft's language manager. */
class ModLanguageTest {
    @Test
    void allThreeGameLanguagesContainTheSameKeys() throws Exception {
        Map<String, JsonObject> languages = new LinkedHashMap<>();
        languages.put("en_us", load("en_us"));
        languages.put("zh_cn", load("zh_cn"));
        languages.put("zh_tw", load("zh_tw"));
        assertEquals("All", languages.get("en_us").get("gui.keybindoverview.filter_all").getAsString());
        assertEquals("全部", languages.get("zh_cn").get("gui.keybindoverview.filter_all").getAsString());
        assertEquals("全部", languages.get("zh_tw").get("gui.keybindoverview.filter_all").getAsString());
        assertEquals(languages.get("en_us").keySet(), languages.get("zh_cn").keySet());
        assertEquals(languages.get("en_us").keySet(), languages.get("zh_tw").keySet());
    }

    @Test
    void languagePacksHaveNoIndependentSwitchOrPreferenceStrings() throws Exception {
        for (String code : new String[]{"en_us", "zh_cn", "zh_tw"}) {
            JsonObject lang = load(code);
            for (String key : lang.keySet()) {
                assertFalse(key.startsWith("gui.keybindoverview.language_"),
                        code + " still contains mod-local language UI: " + key);
            }
        }
    }

    @Test
    void placeholdersMatchAcrossGameLanguages() throws Exception {
        JsonObject english = load("en_us");
        JsonObject simplified = load("zh_cn");
        JsonObject traditional = load("zh_tw");
        for (String key : english.keySet()) {
            String value = english.get(key).getAsString();
            long placeholders = value.chars().filter(c -> c == '%').count();
            assertEquals(placeholders, simplified.get(key).getAsString().chars().filter(c -> c == '%').count(), key);
            assertEquals(placeholders, traditional.get(key).getAsString().chars().filter(c -> c == '%').count(), key);
        }
    }

    @Test
    void bindingTranslationUsesDirectAndActualModOwnedConventionsWithoutHardcodedText() {
        assertEquals(java.util.List.of("lambdynlights.hotkey.toggle"), ModLanguage.bindingTranslationKeys(
                "lambdynlights", "lambdynlights.hotkey.toggle"));
        assertEquals(java.util.List.of("openInfoViewGui", "tweakermore.config.openInfoViewGui",
                "tweakermore.hotkey.openInfoViewGui"), ModLanguage.bindingTranslationKeys(
                "tweakermore", "openInfoViewGui"));
        assertEquals(java.util.List.of("zoomify.key.zoom"), ModLanguage.bindingTranslationKeys(
                "zoomify", "zoomify.key.zoom"));
    }

    private static JsonObject load(String code) throws Exception {
        String path = "/assets/keybindoverview/lang/" + code + ".json";
        try (InputStream in = ModLanguageTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}

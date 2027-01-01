package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies dynamic lang key families (resolved by prefix + suffix at runtime) exist in all three languages. */
class LanguageKeyUsageTest {
    @Test
    void dynamicKeyFamiliesAndToolbarMenuKeysExistInAllThreeLanguages() throws Exception {
        List<String> required = List.of(
                "gui.keybindoverview.coexistence_error.is_directory",
                "gui.keybindoverview.coexistence_error.too_large",
                "gui.keybindoverview.coexistence_error.too_deep",
                "gui.keybindoverview.coexistence_error.parse",
                "gui.keybindoverview.coexistence_error.io",
                "gui.keybindoverview.coexistence_level_hard",
                "gui.keybindoverview.coexistence_level_soft",
                "gui.keybindoverview.coexistence_level_potential",
                "gui.keybindoverview.import_failed.too_large",
                "gui.keybindoverview.import_failed.too_deep",
                "gui.keybindoverview.menu_import",
                "gui.keybindoverview.menu_groups",
                "gui.keybindoverview.menu_coexistence",
                "gui.keybindoverview.tooltip.menu_import",
                "gui.keybindoverview.tooltip.menu_groups",
                "gui.keybindoverview.group_name_exists",
                "gui.keybindoverview.catalog_restore_default",
                "gui.keybindoverview.tooltip.catalog_restore_default");
        JsonObject en = load("en_us.json");
        JsonObject cn = load("zh_cn.json");
        JsonObject tw = load("zh_tw.json");
        assertEquals(en.keySet(), cn.keySet());
        assertEquals(en.keySet(), tw.keySet());
        for (String key : required) {
            assertTrue(en.has(key), "en missing " + key);
            assertTrue(cn.has(key), "zh_cn missing " + key);
            assertTrue(tw.has(key), "zh_tw missing " + key);
        }
    }

    private static JsonObject load(String fn) throws Exception {
        return JsonParser.parseString(Files.readString(
                Path.of("src/main/resources/assets/keybindoverview/lang", fn))).getAsJsonObject();
    }
}
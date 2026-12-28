package com.keybindoverview;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ModLanguageTest {
    @TempDir
    Path temp;

    @AfterEach
    void reset() {
        ModLanguage.resetAfterTests();
    }

    @Test
    void missingPreferenceDefaultsToEnglish() {
        ModLanguage.useConfigFileForTests(temp.resolve("missing.json"));
        assertEquals(ModLanguage.ENGLISH, ModLanguage.current());
        assertEquals("All", ModLanguage.get("gui.keybindoverview.filter_all"));
        assertEquals("中文", ModLanguage.switchLabel());
    }

    @Test
    void cycleSwitchesAllThreeLanguagesAndPersistsAcrossReload() throws Exception {
        Path config = temp.resolve("config").resolve("language.json");
        ModLanguage.useConfigFileForTests(config);
        assertTrue(ModLanguage.cycle());
        assertEquals(ModLanguage.ZH_CN, ModLanguage.current());
        assertEquals("智能冲突过滤", ModLanguage.get("gui.keybindoverview.smart_filter"));
        assertTrue(Files.readString(config).contains("\"language\":\"zh_cn\""));
        assertTrue(ModLanguage.cycle());
        assertEquals(ModLanguage.ZH_TW, ModLanguage.current());
        assertEquals("智慧衝突過濾", ModLanguage.get("gui.keybindoverview.smart_filter"));
        ModLanguage.useConfigFileForTests(config);
        assertEquals(ModLanguage.ZH_TW, ModLanguage.current());
        assertTrue(ModLanguage.cycle());
        assertEquals(ModLanguage.ENGLISH, ModLanguage.current());
        assertEquals("Smart conflict filtering", ModLanguage.get("gui.keybindoverview.smart_filter"));
    }

    @Test
    void malformedUnsupportedAndUnknownPreferencesFallBackSafely() throws Exception {
        Path config = temp.resolve("language.json");
        Files.writeString(config, "{broken");
        ModLanguage.useConfigFileForTests(config);
        assertEquals(ModLanguage.ENGLISH, ModLanguage.current());
        assertEquals("All", ModLanguage.get("gui.keybindoverview.filter_all"));
        Files.writeString(config, "{\"schemaVersion\":99,\"language\":\"zh_cn\"}");
        ModLanguage.useConfigFileForTests(config);
        assertEquals(ModLanguage.ENGLISH, ModLanguage.current());
        Files.writeString(config, "{\"schemaVersion\":1,\"language\":\"fr_fr\"}");
        ModLanguage.useConfigFileForTests(config);
        assertEquals(ModLanguage.ENGLISH, ModLanguage.current());
    }

    @Test
    void formatArgumentsUseTheSelectedModLanguage() {
        ModLanguage.useConfigFileForTests(temp.resolve("language.json"));
        assertEquals("Hidden: 3 pairs", ModLanguage.get("gui.keybindoverview.coexistence_hidden", 3));
        ModLanguage.cycle();
        assertEquals("已隐藏 3 组", ModLanguage.get("gui.keybindoverview.coexistence_hidden", 3));
    }
}

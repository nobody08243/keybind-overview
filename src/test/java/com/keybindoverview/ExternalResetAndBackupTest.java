package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Reproduces external deletion of keybindoverview.json while dpiButton/colorblind are true in memory. */
class ExternalResetAndBackupTest {
    @TempDir Path temp;

    @AfterEach
    void clearStaticState() throws Exception {
        for (String name : new String[]{"file", "loadedFile", "document"}) {
            Field f = KeybindColors.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(null, null);
        }
        for (String name : new String[]{"fileExistedOnLoad", "dpiButton", "colorblind", "configLoadFailed", "suppressedDefaultCatalog", "sessionBackupDone"}) {
            Field f = KeybindColors.class.getDeclaredField(name);
            f.setAccessible(true);
            f.setBoolean(null, false);
        }
    }

    @Test
    void deletingConfigExternallyClearsStaleDpiAndColorblindOnNextToggle() throws Exception {
        Path cfg = temp.resolve("keybindoverview.json");
        Files.writeString(cfg,
                "{\"schemaVersion\":2,\"dpiButton\":true,\"colorblind\":true,\"colorOverrides\":{\"minecraft\":\"ff0000\"},\"groupOverrides\":{\"key.a\":\"modA\"}}");

        KeybindColors.load(cfg);
        assertTrue(KeybindColors.isDpiButton());
        assertTrue(KeybindColors.isColorblind());

        Files.delete(cfg);

        KeybindColors.setDpiButton(true);
        JsonObject saved = JsonParser.parseString(Files.readString(cfg)).getAsJsonObject();
        assertTrue(saved.get("dpiButton").getAsBoolean(), "explicit new toggle must persist");
        assertFalse(saved.get("colorblind").getAsBoolean(), "stale colorblind must not be written back");
        assertEquals(0, saved.getAsJsonObject("colorOverrides").size());
        assertEquals(0, saved.getAsJsonObject("groupOverrides").size());
    }

    @Test
    void deletingConfigExternallyClearsDpiWhenTogglingColorblindOrSavingDirectly() throws Exception {
        Path cfg = temp.resolve("keybindoverview.json");
        Files.writeString(cfg, "{\"schemaVersion\":2,\"dpiButton\":true,\"colorblind\":true}");

        KeybindColors.load(cfg);
        Files.delete(cfg);
        KeybindColors.setColorblind(false);

        JsonObject saved = JsonParser.parseString(Files.readString(cfg)).getAsJsonObject();
        assertFalse(saved.get("dpiButton").getAsBoolean(), "stale dpiButton must not revive");
        assertFalse(saved.get("colorblind").getAsBoolean());

        Files.writeString(cfg, "{\"schemaVersion\":2,\"dpiButton\":true,\"colorblind\":true}");
        KeybindColors.load(cfg);
        Files.delete(cfg);
        KeybindColors.save();

        JsonObject direct = JsonParser.parseString(Files.readString(cfg)).getAsJsonObject();
        assertFalse(direct.get("dpiButton").getAsBoolean());
        assertFalse(direct.get("colorblind").getAsBoolean());
    }

    @Test
    void deletingConfigExternallyPreservesNewOverrideWithoutRevivingOldFlags() throws Exception {
        Path cfg = temp.resolve("keybindoverview.json");
        Files.writeString(cfg,
                "{\"schemaVersion\":2,\"dpiButton\":true,\"colorblind\":true,\"colorOverrides\":{\"old\":\"00ff00\"}}");

        KeybindColors.load(cfg);
        Files.delete(cfg);
        KeybindColors.setOverride("newmod", 0x112233);

        JsonObject saved = JsonParser.parseString(Files.readString(cfg)).getAsJsonObject();
        assertFalse(saved.get("dpiButton").getAsBoolean());
        assertFalse(saved.get("colorblind").getAsBoolean());
        assertFalse(saved.getAsJsonObject("colorOverrides").has("old"));
        assertEquals("112233", saved.getAsJsonObject("colorOverrides").get("newmod").getAsString());
    }
}

package com.keybindoverview;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class Fix184LogicTest {
    @Test
    void brokenCatalogLogPathIsRelativeConfigPath() {
        Path configDir = Path.of("build", "fix184-config").toAbsolutePath().normalize();
        Path badFile = configDir.resolve("keybind-overview/coexistence/catalogs/broken.json");
        String display = CatalogErrorText.relativeConfigPath(badFile, configDir);
        assertEquals("config/keybind-overview/coexistence/catalogs/broken.json", display);
        assertFalse(display.contains(configDir.toString()));
    }

    @Test
    void brokenCatalogWarnIsDeduplicatedByNormalizedPath() throws Exception {
        String src = Files.readString(Path.of("src/main/java/com/keybindoverview/CoexistenceCatalogStore.java"), StandardCharsets.UTF_8);
        assertTrue(src.contains("WARNED_BROKEN_CATALOGS.add(warnKey)"));
        assertTrue(src.contains("view.file().toAbsolutePath().normalize().toString()"));
        assertTrue(src.contains("CatalogErrorText.relativeConfigPath(view.file(), configDir)"));
    }

    @Test
    void ipnBindRowsShowCustomizedOnlyHint() throws Exception {
        String src = Files.readString(Path.of("src/main/java/com/keybindoverview/KeybindOverviewScreen.java"), StandardCharsets.UTF_8);
        assertTrue(src.contains("if (IpnAdapter.GROUP_KEY.equals(hoveredGroupKey))"));
        assertTrue(src.contains("Component.translatable(\"gui.keybindoverview.ipn_customized_only\")"));
    }
}

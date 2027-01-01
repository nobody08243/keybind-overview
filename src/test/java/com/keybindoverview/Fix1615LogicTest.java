package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class Fix1615LogicTest {

    @Test
    void buildConfigJsonWritesOnlyKnownSchemaAndIgnoresDiskBackfill() {
        Path nonExistent = Path.of("target", "does-not-exist-1615.json");
        String json = KeybindConfigParser.buildConfigJson(null, false, true, true,
                Map.of("mod:g", 0x12AB34), Map.of("key.a", "modA"), true, nonExistent);
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        assertFalse(root.get("dpiButton").getAsBoolean(), "uses passed memory dpiButton, never disk");
        assertTrue(root.get("colorblind").getAsBoolean());
        assertTrue(root.get("suppressedDefaultCatalog").getAsBoolean());
        assertEquals("12ab34", root.getAsJsonObject("colorOverrides").get("mod:g").getAsString());
        assertEquals("modA", root.getAsJsonObject("groupOverrides").get("key.a").getAsString());
        assertFalse(root.has("pad"), "unknown pad blob is never serialized");
        assertTrue(json.length() < 1024);
    }

    @Test
    void duplicateGroupNamesAreDetectedAndDisambiguated() {
        CoexistenceCatalogs.Group g1 = new CoexistenceCatalogs.Group("id-alpha-1234", "Farm", "", List.of());
        CoexistenceCatalogs.Group g2 = new CoexistenceCatalogs.Group("id-beta-5678", "farm", "", List.of());
        CoexistenceCatalogs.Catalog cat = new CoexistenceCatalogs.Catalog(
                "cat1", "C", "", "", true, List.of(g1, g2));
        assertTrue(CoexistenceGroupEdits.nameTakenByOther(cat, new CoexistenceCatalogs.Group("new-id", " FARM ", "", List.of())));
        CoexistenceCatalogs.Catalog soloCat = new CoexistenceCatalogs.Catalog("c2", "C2", "", "", true, List.of(g1));
        assertFalse(CoexistenceGroupEdits.nameTakenByOther(soloCat, g1), "same group id is not a duplicate of itself");
        String d1 = CoexistenceGroupEdits.distinctGroupName(List.of(g1, g2), g1);
        String d2 = CoexistenceGroupEdits.distinctGroupName(List.of(g1, g2), g2);
        assertNotEquals(d1, d2, "same-name groups get distinguishable labels");
        assertEquals("Solo", CoexistenceGroupEdits.distinctGroupName(List.of(g1),
                new CoexistenceCatalogs.Group("z", "Solo", "", List.of())));
    }

    @Test
    void ruleImportRejectsDirectoryAndOversizeBeforeParsing() throws Exception {
        Path dir = Files.createTempDirectory("kbo-1615-import");
        try {
            assertFalse(CoexistenceStore.importFile(dir), "directory is not a rule JSON file");
            assertEquals("is_directory", CoexistenceStore.lastError());
            Path big = dir.resolve("big.json");
            Files.writeString(big, "{" + " ".repeat(8 * 1024 * 1024 + 10) + "}");
            assertFalse(CoexistenceStore.importFile(big), "file over 8 MB rejected up front");
            assertEquals("too_large", CoexistenceStore.lastError());
        } finally {
            try (var s = Files.list(dir)) { for (Path p : s.toList()) Files.deleteIfExists(p); }
            Files.deleteIfExists(dir);
        }
    }
}
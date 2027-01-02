package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class Fix1611LogicTest {
    private static CoexistenceCatalogs.FunctionRef ref(String mod, String key) {
        return new CoexistenceCatalogs.FunctionRef(mod, key);
    }

    private static CoexistenceCatalogs.Group group(String id, String name, String... keys) {
        List<CoexistenceCatalogs.FunctionRef> refs = new ArrayList<>();
        for (String k : keys) { String[] p = k.split(":", 2); refs.add(ref(p[0], p[1])); }
        return new CoexistenceCatalogs.Group(id, name, "", refs);
    }

    @Test
    void brokenJsonSalvageCoversFourCorruptionShapesAndPreservesOnSave() throws Exception {
        String valid = "{\"dpiButton\":true,\"colorblind\":false,\"colorOverrides\":{\"m:k1\":\"#112233\",\"m:k2\":\"a1b2c3\"},\"groupOverrides\":{\"g1\":\"m\",\"g2\":\"m2\"},\"note\":\"brace { inside string }\"}";
        List<String> broken = List.of(
                valid.substring(0, valid.length() - 1),
                valid.replace("\"dpiButton\":true,\"colorblind\"", "\"dpiButton\":true \"colorblind\""),
                "{\"note\":\"{ { } }\",\"colorOverrides\":{\"m:k1\":\"#112233\",\"m:k2\":\"a1b2c3\"},\"groupOverrides\":{\"g1\":\"m\",\"g2\":\"m2\"},\"colorblind\":true,",
                valid + " GARBAGE {{{ \" ]");
        JsonObject prevColors = null;
        for (String raw : broken) {
            KeybindConfigParser.Parsed p = KeybindConfigParser.parse(raw);
            assertTrue(p.parseFailed(), "expected syntax failure");
            assertEquals(2, p.colorOverrides().size(), "salvage colorOverrides");
            assertEquals(2, p.groupOverrides().size(), "salvage groupOverrides");
            assertEquals("m", p.groupOverrides().get("g1"));
            JsonObject outgoing = new JsonObject();
            outgoing.add("colorOverrides", new JsonObject());
            outgoing.add("groupOverrides", new JsonObject());
            outgoing.addProperty("colorblind", true);
            KeybindConfigParser.preserveNonEmptyOverridesOnSave(outgoing, raw);
            assertEquals(2, outgoing.getAsJsonObject("colorOverrides").size(), "outgoing color map non-empty");
            assertEquals(2, outgoing.getAsJsonObject("groupOverrides").size(), "outgoing group map non-empty");
            String written = outgoing.toString();
            KeybindConfigParser.Parsed roundTrip = KeybindConfigParser.parse(written);
            assertFalse(roundTrip.parseFailed());
            assertEquals(p.colorOverrides(), roundTrip.colorOverrides(), "color values unchanged");
            assertEquals(p.groupOverrides(), roundTrip.groupOverrides(), "group values unchanged");
            assertTrue(roundTrip.colorblind(), "colorblind toggle still applied");
            if (prevColors == null) prevColors = outgoing.getAsJsonObject("colorOverrides");
            else assertEquals(prevColors.toString(), outgoing.getAsJsonObject("colorOverrides").toString());
            JsonObject keep = new JsonObject();
            JsonObject one = new JsonObject(); one.addProperty("other:k", "#ffffff");
            keep.add("colorOverrides", one);
            keep.add("groupOverrides", new JsonObject());
            KeybindConfigParser.preserveNonEmptyOverridesOnSave(keep, raw);
            assertEquals(1, keep.getAsJsonObject("colorOverrides").size());
        }
        String clearedOnDisk = "{\"colorOverrides\":{},\"groupOverrides\":{}}";
        assertFalse(KeybindConfigParser.parse(clearedOnDisk).parseFailed());
        JsonObject out2 = new JsonObject();
        KeybindConfigParser.preserveNonEmptyOverridesOnSave(out2, clearedOnDisk);
        assertTrue(out2.getAsJsonObject("colorOverrides") == null || out2.getAsJsonObject("colorOverrides").size() == 0);
    }

    @Test
    void wizardUpsertDedupesByNameKeepingIdAndPosition() {
        CoexistenceCatalogs.Group a = group("g1", "Same", "m1:k1", "m2:k2");
        CoexistenceCatalogs.Group b = group("g2", "Other", "m3:k3");
        CoexistenceCatalogs.Catalog cat = new CoexistenceCatalogs.Catalog("local-coexistence", "n", "", "", true, List.of(a, b));
        CoexistenceCatalogs.Group dup = group("g-new", "Same", "m2:k2", "m1:k1");
        CoexistenceCatalogs.Catalog once = CoexistenceGroupEdits.upsertGroup(cat, dup);
        assertEquals(2, once.groups().size(), "same-name update appends no duplicate");
        assertEquals("g1", once.groups().get(0).id(), "existing id preserved");
        assertEquals("Same", once.groups().get(0).name(), "existing position preserved");
        CoexistenceCatalogs.Catalog twice = CoexistenceGroupEdits.upsertGroup(once, dup);
        assertEquals(2, twice.groups().size(), "saving twice still 2 groups");

        // Different name but identical member set must stay independent (Muse #6).
        CoexistenceCatalogs.Group sameMembersOtherName = group("g3", "Different", "m1:k1", "m2:k2");
        CoexistenceCatalogs.Catalog kept = CoexistenceGroupEdits.upsertGroup(twice, sameMembersOtherName);
        assertEquals(3, kept.groups().size(), "different name + same members are not merged");

        // Same name (case/trim-insensitive) with changed members updates in place.
        CoexistenceCatalogs.Group changed = group("g-x", "  same ", "m9:k9");
        CoexistenceCatalogs.Catalog updated = CoexistenceGroupEdits.upsertGroup(kept, changed);
        assertEquals(3, updated.groups().size(), "same-name member change stays in place");
        assertEquals("g1", updated.groups().get(0).id());
        assertEquals(1, updated.groups().get(0).functions().size());
    }
    @Test
    void defaultCatalogBoundariesAndArchiveSuppression() throws Exception {
        Path dir = Files.createTempDirectory("kbo-def-only-bad");
        CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(dir, List.of(), "Default Coexistence Catalog");
        Files.createDirectories(repo.catalogDir());
        Files.writeString(repo.catalogDir().resolve("badrow.json"), "{broken json");
        repo.load();
        assertTrue(repo.views().stream().anyMatch(v -> v.valid() && v.catalog() != null && "local-coexistence".equals(v.catalog().id())), "in-memory default provided when 0 valid catalogs");
        assertTrue(repo.views().stream().anyMatch(v -> !v.valid()), "bad row still listed");

        Path dir2 = Files.createTempDirectory("kbo-def-custom-valid");
        Files.createDirectories(dir2.resolve("coexistence").resolve("catalogs")); Files.writeString(dir2.resolve("coexistence").resolve("catalogs").resolve("mine.json"), CoexistenceCatalogs.write(new CoexistenceCatalogs.Catalog("mine", "Mine", "", "", true, List.of())));
        CoexistenceCatalogRepository repo2 = new CoexistenceCatalogRepository(dir2, List.of(), "Default Coexistence Catalog");
        repo2.load();
        assertFalse(repo2.views().stream().anyMatch(v -> v.catalog() != null && "local-coexistence".equals(v.catalog().id())), "no default injected alongside valid custom catalog");

        Path dir3 = Files.createTempDirectory("kbo-def-archive");
        Files.createDirectories(dir3.resolve("coexistence").resolve("catalogs")); Files.writeString(dir3.resolve("coexistence").resolve("catalogs").resolve("local-coexistence.json"), CoexistenceCatalogs.write(new CoexistenceCatalogs.Catalog("local-coexistence", "Default Coexistence Catalog", "", "", true, List.of())));
        CoexistenceCatalogRepository repo3 = new CoexistenceCatalogRepository(dir3, List.of(), "Default Coexistence Catalog");
        repo3.load();
        assertFalse(repo3.archive("local-coexistence"));
        assertEquals("protected", repo3.lastError());
        assertTrue(repo3.views().stream().anyMatch(v -> v.catalog() != null && "local-coexistence".equals(v.catalog().id())), "default catalog protected and still present");
        repo3.load();
        assertTrue(repo3.views().stream().anyMatch(v -> v.catalog() != null && "local-coexistence".equals(v.catalog().id())), "default catalog still present on reload");
        CoexistenceCatalogRepository fresh = new CoexistenceCatalogRepository(dir3, List.of(), "Default Coexistence Catalog");
        fresh.load();
        assertTrue(fresh.views().stream().anyMatch(v -> v.catalog() != null && "local-coexistence".equals(v.catalog().id())), "default catalog present after restart");
        assertTrue(Files.exists(repo3.catalogDir().resolve("local-coexistence.json")));
    }

    @Test
    void defaultCatalogDisplayLabelAndSizeLimit() {
        CoexistenceCatalogs.Catalog def = new CoexistenceCatalogs.Catalog("local-coexistence", "Default Coexistence Catalog", "", "", true, List.of());
        assertEquals("默认共存目录", CoexistenceCatalogs.displayLabel(def, "Default Coexistence Catalog", "默认共存目录"));
        CoexistenceCatalogs.Catalog renamed = new CoexistenceCatalogs.Catalog("local-coexistence", "My Custom", "", "", true, List.of());
        assertEquals("My Custom", CoexistenceCatalogs.displayLabel(renamed, "My Custom", "默认共存目录"));
        assertTrue(CoexistenceCatalogs.isSizeAllowed(CoexistenceCatalogs.MAX_CATALOG_BYTES));
        assertFalse(CoexistenceCatalogs.isSizeAllowed(CoexistenceCatalogs.MAX_CATALOG_BYTES + 1));
    }

    @Test
    void groupColorAssignmentAvoidsCollisionsOrderIndependently() {
        int[] palette = new int[20];
        for (int i = 0; i < palette.length; i++) palette[i] = 0x100000 + i;
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < 12; i++) keys.add("group-key-" + i);
        Map<String, Integer> m1 = KeybindColors.assignColorsPure(palette, keys);
        List<String> rev = new ArrayList<>(keys);
        java.util.Collections.reverse(rev);
        Map<String, Integer> m2 = KeybindColors.assignColorsPure(palette, rev);
        assertEquals(m1, m2, "order independent");
        assertEquals(12, new HashSet<>(m1.values()).size(), "12 groups on 20-color palette get 12 distinct colors");
        KeybindColors.resetStickyGroupColors();
        KeybindColors.assignGroupColors(keys);
        Set<Integer> colors = new HashSet<>();
        for (String k : keys) colors.add(KeybindColors.colorFor(k, 0));
        assertTrue(colors.size() >= 10, "runtime assigned colors avoid collisions too: " + colors.size());
    }

    @Test
    void commandKeyDisplayAndLangConsistency() throws Exception {
        String s = CommandKeysAdapter.comboKeyDisplay("key.keyboard.k", "key.keyboard.left.control", true);
        assertEquals(KeybindGroups.comboDisplay("key.keyboard.k", List.of("key.keyboard.left.control")), s);
        Path langDir = Path.of("src/main/resources/assets/keybindoverview/lang");
        JsonObject en = JsonParser.parseString(Files.readString(langDir.resolve("en_us.json"))).getAsJsonObject();
        JsonObject zh = JsonParser.parseString(Files.readString(langDir.resolve("zh_cn.json"))).getAsJsonObject();
        JsonObject tw = JsonParser.parseString(Files.readString(langDir.resolve("zh_tw.json"))).getAsJsonObject();
        assertEquals(en.keySet(), zh.keySet());
        assertEquals(en.keySet(), tw.keySet());
        for (JsonObject obj : List.of(en, zh, tw)) {
            String coexistence = obj.get("gui.keybindoverview.menu_coexistence").getAsString();
            String customGroup = obj.get("gui.keybindoverview.menu_custom_group").getAsString();
            String hints = obj.get("gui.keybindoverview.hints_coexist").getAsString();
            assertTrue(hints.contains(coexistence), "hints uses exact menu_coexistence label: " + coexistence);
            assertTrue(hints.contains(customGroup), "hints uses exact menu_custom_group label: " + customGroup);
            assertFalse(obj.get("gui.keybindoverview.quick_selected_ready").getAsString().contains("immediately"));
            assertFalse(obj.get("gui.keybindoverview.quick_selected_ready").getAsString().contains("立即"));
        }
        assertFalse(tw.get("gui.keybindoverview.hints_coexist").getAsString().contains("组"));
        String hintsSrc = Files.readString(Path.of("src/main/java/com/keybindoverview/HintsScreen.java"));
        assertFalse(hintsSrc.contains("find_active"));
    }
}
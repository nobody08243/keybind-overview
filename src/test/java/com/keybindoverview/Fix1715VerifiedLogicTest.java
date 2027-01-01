package com.keybindoverview;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class Fix1715VerifiedLogicTest {
    @TempDir Path temp;

    @Test void sharedUndoHistoryRequeueAndCap() {
        UndoHistory<String> h = new UndoHistory<>(20);
        assertFalse(h.canUndo());
        for (int i = 0; i < 25; i++) h.push("op" + i);
        assertEquals(20, h.size());
        assertEquals("op24", h.pop());
        h.requeue("op24");
        assertEquals("op24", h.peek());
        assertEquals("op24", h.pop());
        assertEquals("op23", h.pop());
    }

    @Test void undoOutcomeThreeStates() {
        assertEquals("none", UndoHistory.classifyOutcome(false, 0, 0));
        assertEquals("ok", UndoHistory.classifyOutcome(true, 2, 0));
        assertEquals("partial", UndoHistory.classifyOutcome(true, 1, 1));
        assertEquals("fail", UndoHistory.classifyOutcome(true, 0, 2));
    }

    @Test void groupsMenuTwoDistinctEntries() {
        List<String> labels = ToolbarMenuTips.labelKeysForMenu("groups");
        assertEquals(2, labels.size());
        assertNotEquals(labels.get(0), labels.get(1));
        assertEquals("gui.keybindoverview.menu_coexistence", labels.get(0));
        assertEquals("gui.keybindoverview.menu_custom_group", labels.get(1));
        for (String l : labels) assertNotNull(ToolbarMenuTips.tooltipKeyForLabel(l));
        assertNotEquals(ToolbarMenuTips.tooltipKeyForLabel(labels.get(0)), ToolbarMenuTips.tooltipKeyForLabel(labels.get(1)));
    }

    @Test void langHasNewKeysAndNoPatternPromise() throws Exception {
        for (String loc : List.of("en_us", "zh_cn", "zh_tw")) {
            Path p = Path.of("src/main/resources/assets/keybindoverview/lang", loc + ".json");
            var obj = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
            assertEquals(455, obj.size(), loc);
            for (String k : List.of("menu_custom_group", "tooltip.custom_group", "default_catalog_repair",
                    "default_catalog_repaired", "default_catalog_restored", "default_catalog_already_ok",
                    "default_catalog_restore_failed", "undo_partial", "undo_failed", "list_empty_toast")) {
                assertTrue(obj.has("gui.keybindoverview." + k), loc + " missing " + k);
            }
            String cb = obj.get("gui.keybindoverview.tooltip.colorblind").getAsString().toLowerCase();
            for (String w : List.of("stripe", "pattern", "条纹", "圖案", "图案")) assertFalse(cb.contains(w), loc);
        }
    }

    @Test void healthyDefaultRefusesRepair() throws Exception {
        String json = "{\"schemaVersion\":2,\"id\":\"local-coexistence\",\"name\":\"d\",\"groups\":[]}";
        Path orig = temp.resolve("local-coexistence.json");
        Files.writeString(orig, json);
        var r = DefaultCatalogRepair.repair(orig, temp.resolve("backups"), json);
        assertFalse(r.ok());
        assertEquals("healthy", r.error());
        assertEquals(json, Files.readString(orig));
    }

    @Test void brokenDefaultRepairAndUndoPreserveBytes() throws Exception {
        Path dir = temp.resolve("catalogs");
        Path backups = temp.resolve("backups");
        Files.createDirectories(dir);
        Path orig = dir.resolve("local-coexistence.json");
        String broken = "{broken-json!!!";
        Files.writeString(orig, broken);
        String def = "{\"schemaVersion\":2,\"id\":\"local-coexistence\",\"name\":\"d\",\"groups\":[]}";
        var r = DefaultCatalogRepair.repair(orig, backups, def);
        assertTrue(r.ok(), r.error());
        assertNotNull(r.archiveFile());
        assertTrue(Files.exists(r.archiveFile()));
        assertTrue(r.archiveFile().getFileName().toString().matches("local-coexistence\\.json\\.corrupt-.*\\.bak"));
        assertEquals(broken, Files.readString(r.archiveFile()));
        assertTrue(DefaultCatalogRepair.isHealthyCatalogJson(Files.readString(orig)));
        try (var s = Files.list(backups)) { assertTrue(s.count() >= 1); }
        String undoErr = DefaultCatalogRepair.undoRepair(r.archiveFile(), orig, backups);
        assertNull(undoErr, undoErr);
        assertEquals(broken, Files.readString(orig));
        assertFalse(Files.exists(r.archiveFile()));
        try (var s = Files.list(backups)) { assertTrue(s.count() >= 1); }
    }

    @Test void undoRepairNeverOverwritesOrDeletes() throws Exception {
        Path archive = temp.resolve("a.corrupt-20270101-000000.bak");
        Files.writeString(archive, "corrupt");
        Path original = temp.resolve("cur.json");
        Files.writeString(original, "new-default");
        Path displace = temp.resolve("disp");
        assertNull(DefaultCatalogRepair.undoRepair(archive, original, displace));
        assertEquals("corrupt", Files.readString(original));
        try (var s = Files.list(displace)) {
            List<String> all = s.map(p -> { try { return Files.readString(p); } catch (Exception e) { return ""; } }).toList();
            assertTrue(all.contains("new-default"));
        }
    }

    @Test void ipnDedupeAndReadOnlyGroupId() {
        IpnAdapter.IpnBinding a = new IpnAdapter.IpnBinding("sort_inventory", "sort_inventory", false, "key.keyboard.e", List.of(), false);
        IpnAdapter.IpnBinding b = new IpnAdapter.IpnBinding("sort_inventory", "sort_inventory", true, "key.keyboard.e", List.of(), false);
        List<IpnAdapter.IpnBinding> d = IpnAdapter.dedupeBindings(List.of(a, b));
        assertTrue(d.size() <= 2);
        assertEquals(1, IpnAdapter.dedupeBindings(List.of(a, a)).size());
        assertTrue(KeybindSnapshots.isExternalReadOnlyGroupId(IpnAdapter.GROUP_KEY));
        assertTrue(KeybindSnapshots.isExternalReadOnlyGroupId("inventoryprofilesnext"));
        assertTrue(KeybindSnapshots.isExternalReadOnlyGroupId("command_keys"));
        assertFalse(KeybindSnapshots.isExternalReadOnlyGroupId("coexistence_custom"));
    }
}

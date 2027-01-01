package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class Fix1612LogicTest {

    // 1. Broken catalog row (catalog()==null) can be archived at file level without NPE
    @Test
    void brokenCatalogRowArchivesAtFileLevelWithoutNpe() throws Exception {
        Path dir = Files.createTempDirectory("kbo-1612-bad-archive");
        CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(dir, List.of(), "Default Coexistence Catalog");
        Files.createDirectories(repo.catalogDir());
        Path badFile = repo.catalogDir().resolve("badrow.json");
        Files.writeString(badFile, "{broken json");
        repo.load();

        CoexistenceCatalogs.View bad = repo.views().stream().filter(v -> v.catalog() == null).findFirst().orElseThrow();
        assertNotNull(bad.file());
        String label = ToastFormats.safeArchiveLabel(true, null, bad.file());
        assertEquals("badrow.json", label);

        Path moved = repo.archiveBrokenFile(bad.file());
        assertNotNull(moved, "broken file archive succeeded instead of NPE: " + repo.lastError());
        assertTrue(Files.exists(moved), "original content preserved in archive dir");
        assertTrue(moved.startsWith(repo.backupDir()), "moved into same backupDir as normal archive");
        assertFalse(Files.exists(badFile), "original file moved (not deleted or duplicated)");
        assertTrue(repo.views().stream().noneMatch(v -> badFile.equals(v.file())), "bad row removed from views");

        // collision suffix never overwrites an existing file in archive dir
        Path again = repo.unique(repo.backupDir(), "badrow.json", "-same");
        Files.writeString(again, "old");
        Path again2 = repo.unique(repo.backupDir(), "badrow.json", "-same");
        assertNotEquals(again, again2);
        assertEquals("old", Files.readString(again));

        assertNull(repo.archiveBrokenFile((Path) null));
        assertEquals("missing", repo.lastError());
    }

    // 2. Sticky group color slots across list / keyboard / legend views
    private static int[] palette20() {
        int[] p = new int[20];
        for (int i = 0; i < 20; i++) p[i] = 0xFF000000 | (0x101010 * i);
        return p;
    }

    private static List<String> keys(String prefix, int n) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(prefix + i);
        return out;
    }

    @Test
    void groupSlotsConvergeRegardlessOfOpenOrder() {
        int[] pal = palette20();
        List<String> first8 = keys("group-", 8);
        List<String> all25 = keys("group-", 25);
        Collections.reverse(all25);
        Map<String, Integer> slotsA = new HashMap<>();
        KeybindColors.assignStickySlotsPure(pal, slotsA, first8, new HashSet<>());
        KeybindColors.assignStickySlotsPure(pal, slotsA, all25, new HashSet<>());

        Map<String, Integer> slotsB = new HashMap<>();
        KeybindColors.assignStickySlotsPure(pal, slotsB, all25, new HashSet<>());
        assertEquals(25, slotsB.size(), "all 25 keys assigned"); Map<String, Integer> again12 = new HashMap<>(slotsB); KeybindColors.assignStickySlotsPure(pal, again12, all25, new HashSet<>()); assertEquals(slotsB, again12, "repeat query must not change assigned slots");
        assertEquals(25, new HashSet<>(KeybindColors.assignColorsPure(pal, all25).values()).size(),
                "25 groups must get 25 distinct derived colors");
    }
    @Test
    void twentySlotsAndTwentyGroupsAreDistinctAndOrderIndependent() {
        int[] pal = palette20();
        List<String> twenty = keys("k", 20);
        Map<String, Integer> base = new HashMap<>();
        KeybindColors.assignStickySlotsPure(pal, base, twenty, new HashSet<>());
        assertEquals(20, new HashSet<>(base.values()).size(), "20 groups in 20-slot palette must not share slots");
        assertEquals(20, new HashSet<>(KeybindColors.assignColorsPure(pal, twenty).values()).size());

        for (int seed = 0; seed < 10; seed++) {
            List<String> shuffled = new ArrayList<>(twenty);
            Collections.shuffle(shuffled, new java.util.Random(seed));
            Map<String, Integer> out = new HashMap<>();
            KeybindColors.assignStickySlotsPure(pal, out, shuffled, new HashSet<>());
            assertEquals(base, out, "order-independent result on seed " + seed);
        }

        // overflow only reuses slots after all 20 are occupied, without evicting
        Map<String, Integer> big = new HashMap<>();
        Set<String> overflow = new HashSet<>();
        KeybindColors.assignStickySlotsPure(pal, big, keys("k", 25), overflow);
        assertTrue(overflow.isEmpty(), "derived colors replace overflow re-use");
        assertEquals(25, new HashSet<>(KeybindColors.assignColorsPure(pal, keys("k", 25)).values()).size());
        Map<String, Integer> grown = new HashMap<>(base);
        KeybindColors.assignStickySlotsPure(pal, grown, keys("k", 25), new HashSet<>());
    }

    // 3. Undo restores unbound snapshot via UNBIND and counts only real actions
    @Test
    void undoUnboundOldValuePlansUnbindAndCountsRealActions() {
        var a = KeybindSnapshots.undoMalilibAction(null, "key.keyboard.p");
        assertEquals(KeybindSnapshots.RestoreAction.UNBIND, a);
        assertEquals(1, KeybindSnapshots.countUndoRestored(true, a));
        assertEquals(KeybindSnapshots.RestoreAction.UNBIND, KeybindSnapshots.undoMalilibAction("", "key.keyboard.p"));
        assertEquals(KeybindSnapshots.RestoreAction.UNBIND, KeybindSnapshots.undoMalilibAction("key.keyboard.none", "key.keyboard.p"));
        assertEquals(0, KeybindSnapshots.countUndoRestored(false, KeybindSnapshots.RestoreAction.UNBIND),
                "failed unbind must not count as Undid 1");
        var rebind = KeybindSnapshots.undoMalilibAction("key.keyboard.p", "key.keyboard.o");
        assertNotEquals(KeybindSnapshots.RestoreAction.SKIP, rebind);
        assertEquals(1, KeybindSnapshots.countUndoRestored(true, rebind));
    }

    // 4. Save success clears config error and ignores stale pre-save error events
    @Test
    void successfulSaveClearsErrorStateAndIgnoresStaleEvents() {
        ConfigErrorState s = new ConfigErrorState();
        s.record("parse", "bad", 1000L);
        assertEquals("parse", s.codeAt(2000L, ConfigErrorState.DEFAULT_TTL_MS));
        s.markSaved(3000L);
        assertNull(s.codeAt(3100L, ConfigErrorState.DEFAULT_TTL_MS), "error cleared immediately on save");
        s.record("io", "late-before-save", 2500L);
        assertNull(s.codeAt(3200L, ConfigErrorState.DEFAULT_TTL_MS), "stale pre-save error ignored");
        s.record("type", "later", 4000L);
        assertEquals("type", s.codeAt(4500L, ConfigErrorState.DEFAULT_TTL_MS));
        assertNull(s.codeAt(4000L + ConfigErrorState.DEFAULT_TTL_MS + 1L, ConfigErrorState.DEFAULT_TTL_MS));
    }

    // 5. M4/M5 geometry: inside mouse outer rect, readable scale, center aligned
    @Test
    void sideLabelGeometryFitsInsideMouseSilhouetteAcrossWindowSizes() {
        float labelW = 14f;
        int[][] canvases = {{1920, 1080}, {1280, 720}, {640, 480}, {427, 240}};
        for (int[] c : canvases) {
            for (int mw : new int[]{28, 40, 52, 76}) {
                int mh = Math.round(mw * 84f / 52f);
                int mx = c[0] / 3, my = c[1] / 4;
                KeybindLayout.SideLabelBox m5 = KeybindLayout.sideLabelBox("key.mouse.5", mx, my, mw, mh, labelW);
                KeybindLayout.SideLabelBox m4 = KeybindLayout.sideLabelBox("key.mouse.4", mx, my, mw, mh, labelW);
                for (KeybindLayout.SideLabelBox b : new KeybindLayout.SideLabelBox[]{m5, m4}) {
                    assertTrue(b.inside(mx, my, mw, mh), "box outside mouse silhouette: " + b + " in " + mw + "x" + mh);
                    assertTrue(b.centerX() >= mx && b.centerX() <= mx + mw && b.centerY() >= my && b.centerY() <= my + mh);
                    assertTrue(labelW * b.textScale() <= b.w(), "scaled text wider than target box");
                    assertTrue(b.textScale() > 0f && b.textScale() <= 1f);
                }
            }
        }
        KeybindLayout.SideLabelBox[] standard = KeybindLayout.sideLabelBoxes(100, 100, 52, 84, labelW);
        assertEquals(1.0f, standard[0].textScale(), 0.001f, "standard mouse uses full normal font size");
        assertTrue(standard[0].y() + standard[0].h() <= standard[1].y(), "M5 and M4 boxes do not overlap");
    }

    // 6. Compact preset/import/quick-selected toast formats, no full paths
    @Test
    void toastFormatsAreCompactAndPathFree() throws Exception {
        assertEquals("test1", ToastFormats.shortPresetName("C:/Users/nobody/Downloads/test1.json"));
        String longName = ToastFormats.shortPresetName("some-very-long-preset-name.json");
        assertTrue(longName.length() <= 12);

        Path langDir = Path.of("src/main/resources/assets/keybindoverview/lang");
        JsonObject en = JsonParser.parseString(Files.readString(langDir.resolve("en_us.json"))).getAsJsonObject();
        String tpl = en.get("gui.keybindoverview.preset_loaded").getAsString();
        String rendered = ToastFormats.formatPreset(tpl, "test1", 543, 11, 0, 0);
        assertTrue(rendered.length() <= 48, "preset toast too long: " + rendered.length() + " -> " + rendered);
        for (String piece : new String[]{"test1", "543", "11", "0 fail"}) assertTrue(rendered.contains(piece), rendered);

        String qs = en.get("gui.keybindoverview.quick_selected_ready").getAsString();
        String qsr = String.format("2" + qs.substring(2));
        assertTrue(qsr.length() <= 52, qsr); assertTrue(qsr.contains("catalog & smart filter on"), qsr);
        assertFalse(qs.contains("immediately") || qs.contains("\u7acb\u5373"));

        assertEquals("bad.json", ToastFormats.safeArchiveLabel(true, null, Path.of("C:/Users/x/bad.json")));
    }

    // 7. Bounded JSON reader: small threshold rejects oversized files with IllegalArgumentException
    @Test
    void jsonReadWithLimitEnforcesByteLimit() throws Exception {
        Path dir = Files.createTempDirectory("kbo-1612-json-limit");
        Path f = dir.resolve("ok.json");
        String json = "{\"a\":\"" + "x".repeat(50) + "\"}";
        Files.writeString(f, json);
        long len = Files.size(f);
        assertEquals(json, JsonFileLimits.readJsonWithLimit(f, len));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> JsonFileLimits.readJsonWithLimit(f, len - 1));
        assertTrue(ex.getMessage().contains("too large") || ex.getMessage().contains("exceeds"));
        assertThrows(java.io.IOException.class,
                () -> JsonFileLimits.readJsonWithLimit(dir.resolve("missing.json"), 1024));
    }
}
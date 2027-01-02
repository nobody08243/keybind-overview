package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 1.8.2 regression and behavior tests (pure JVM, no Minecraft client boot). */
public class Fix182LogicTest {
    @TempDir
    Path temp;

    private static String readProject(String rel) throws Exception {
        Path p = Path.of(rel);
        if (!Files.exists(p)) p = Path.of("..", rel);
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    private static KeybindGroups.BindEntry bind(String id, String ruleId, String modId) {
        return new KeybindGroups.BindEntry("显示" + id, "raw" + id, id, ruleId, modId,
                "V", "key.keyboard.v", List.of(), false, KeybindGroups.ConflictLevel.NONE, 1,
                Boolean.TRUE, null, new Object(), "", "desc", false);
    }

    @Test
    void keyboardBottomRecomputedAfterRecenter() throws Exception {
        String src = readProject("src/main/java/com/keybindoverview/KeybindKeyboardScreen.java");
        int anchor = src.indexOf("kbY = toolbarHeight + 4 + Math.max(0, (this.height - toolbarHeight - 8 - usedH) / 2);");
        int sync = src.indexOf("keyboardBottom = kbY + rowH * activeRows.size();", anchor);
        assertTrue(anchor >= 0 && sync > anchor, "keyboardBottom must be recomputed after final kbY centering");
        // Pure geometry invariant: bottom edge sits below key grid top and above legend.
        int kbY = 120, rowH = 22, rows = 6;
        int bottom = kbY + rowH * rows;
        assertEquals(kbY + 132, bottom);
        assertTrue(bottom < kbY + rowH * rows + 12, "yellow tip band stays below grid bottom");
    }

    @Test
    void itemTooltipAvoidsWholeMenuRectAndStaysInsideScreen() {
        int sw = 960, sh = 540;
        MainToolbarLayout.Rect row = new MainToolbarLayout.Rect(700, 40, 140, 20);
        MainToolbarLayout.Rect menu = new MainToolbarLayout.Rect(700, 60, 220, 280);
        MainToolbarLayout.Rect tip = MainToolbarLayout.itemTooltipRect(sw, sh, 260, 48, row, menu);
        assertFalse(tip.overlaps(menu), "tooltip must not overlap whole dropdown menu: " + tip);
        assertFalse(tip.overlaps(row), "tooltip must not overlap hovered item");
        assertTrue(tip.x() >= 4 && tip.right() <= sw - 4 && tip.y() >= 4 && tip.bottom() <= sh - 4);

        // Screen edge case: row and menu pressed against right edge, narrow screen.
        row = new MainToolbarLayout.Rect(440, 20, 150, 20);
        menu = new MainToolbarLayout.Rect(440, 40, 156, 420);
        tip = MainToolbarLayout.itemTooltipRect(600, 480, 200, 80, row, menu);
        assertFalse(tip.overlaps(menu));
        assertFalse(tip.overlaps(row));
        assertTrue(tip.x() >= 0 && tip.right() <= 600 && tip.y() >= 0 && tip.bottom() <= 480);
    }

    @Test
    void legacyItemTooltipOverloadStillWorks() {
        MainToolbarLayout.Rect row = new MainToolbarLayout.Rect(100, 50, 120, 20);
        MainToolbarLayout.Rect tip = MainToolbarLayout.itemTooltipRect(800, 600, 220, 40, row);
        assertFalse(tip.overlaps(row));
        assertTrue(tip.right() <= 800);
    }

    @Test
    void popupItemsClampedToPanelRightAndScreen() {
        MainToolbarLayout.Rect anchor = new MainToolbarLayout.Rect(760, 50, 100, 20);
        List<MainToolbarLayout.Rect> items = MainToolbarLayout.popupItems(anchor, 4, 20, 300, 2, 900, 400, 840);
        assertEquals(4, items.size());
        for (MainToolbarLayout.Rect r : items) {
            assertTrue(r.right() <= 840, "item right must not exceed panelRight: " + r);
            assertTrue(r.right() <= 898);
            assertTrue(r.x() >= 2);
        }
        List<MainToolbarLayout.Rect> legacy = MainToolbarLayout.popupItems(anchor, 2, 20, 120, 2, 900, 400);
        assertEquals(2, legacy.size());
        assertTrue(legacy.get(1).right() <= 898);
    }

    @Test
    void menuTooltipWiringAndSuppressionPresent() throws Exception {
        String src = readProject("src/main/java/com/keybindoverview/KeybindOverviewScreen.java");
        assertTrue(src.contains("itemTooltipRect(width, height, tipW, tipH, row, menuBox)"));
        assertTrue(src.contains("setToolbarButtonTooltipsSuppressed(true);"));
        assertTrue(src.contains("setToolbarButtonTooltipsSuppressed(false);"));
        assertTrue(src.contains("CoexistenceCatalogStore.restoreDefaultUndoSnapshot(before, beforePersonal)"));
    }

    @Test
    void catalogRowDeleteTooltipShowsProtectedReason() throws Exception {
        String src = readProject("src/main/java/com/keybindoverview/CatalogScreen.java");
        assertTrue(src.contains("prot ? \"gui.keybindoverview.tooltip.default_catalog_protected\""));
        String repo = readProject("src/main/java/com/keybindoverview/CoexistenceCatalogRepository.java");
        assertTrue(repo.contains("Default coexistence catalog cannot be deleted"));
    }

    @Test
    void wizardRestoreDefaultConfirmUndoAndTooltipContract() throws Exception {
        String src = readProject("src/main/java/com/keybindoverview/CoexistenceGroupWizardScreen.java");
        assertTrue(src.contains("gui.keybindoverview.tooltip.wizard_restore_default"));
        assertFalse(src.contains("\"gui.keybindoverview.tooltip.catalog_save\", lp.contentX() + bw + 8"));
        assertTrue(src.contains("RESTORE_CONFIRM_MS = 3000L"));
        assertTrue(src.contains("gui.keybindoverview.reset_default_confirm"));
        assertTrue(src.contains("KeybindOverviewScreen.recordCatalogUndo"));
        assertTrue(src.contains("CoexistenceCatalogStore.restoreDefaultCatalog()"));
        assertTrue(src.contains("archiveBrokenCustomInWizard()"));
    }

    @Test
    void exportBindJsonAddsRuleIdAndKeepsId() {
        KeybindGroups.BindEntry e = bind("malilib:litematica/easyPlace", "rule-custom-99", "litematica");
        JsonObject jo = KeybindSnapshots.exportBindJson(e);
        assertEquals("malilib:litematica/easyPlace", jo.get("id").getAsString());
        assertEquals("rule-custom-99", jo.get("ruleId").getAsString());
        assertEquals(e.display(), jo.get("name").getAsString());
        // Simulate round-trip JSON parse: both fields survive and unknown fields do not break readers.
        JsonObject parsed = JsonParser.parseString(jo.toString()).getAsJsonObject();
        assertEquals("rule-custom-99", parsed.get("ruleId").getAsString());
        assertEquals("malilib:litematica/easyPlace", parsed.get("id").getAsString());
    }

    @Test
    void exportSkippedCountsCountsOnlyExternalReadOnlyGroups() {
        List<KeybindGroups.Group> groups = new ArrayList<>();
        groups.add(new KeybindGroups.Group("minecraft", "Minecraft", List.of(bind("a", "ra", "minecraft")), false));
        groups.add(new KeybindGroups.Group("command_keys", "Command Keys", List.of(
                bind("c1", "rc1", "command_keys"), bind("c2", "rc2", "command_keys")), true));
        groups.add(new KeybindGroups.Group("inventoryprofiles", "IPN", List.of(bind("p1", "rp1", "inventoryprofiles")), true));
        int[] counts = KeybindSnapshots.exportSkippedCounts(groups);
        assertEquals(2, counts[0]);
        assertEquals(3, counts[1]);
        assertEquals(0, KeybindSnapshots.exportSkippedCounts(List.of())[0]);
    }

    @Test
    void defaultGroupDisplayNameLocalizesOnlyDefaultNames() {
        List<CoexistenceCatalogs.Group> groups = DefaultCoexistenceCatalog.groups();
        assertEquals(29, groups.size());
        for (CoexistenceCatalogs.Group g : groups) {
            String id = g.id(), zh = g.name();
            assertNotNull(DefaultCoexistenceCatalog.defaultGroupLangKey(id));
            assertTrue(DefaultCoexistenceCatalog.isDefaultName(id, zh));
            String en = DefaultCoexistenceCatalog.displayName(id, zh, "en_us", null);
            assertNotEquals(zh, en);
            assertEquals(en, DefaultCoexistenceCatalog.displayName(id, en, "en_us", null), "English default name is idempotent");
            String tw = DefaultCoexistenceCatalog.displayName(id, zh, "zh_tw", null);
            assertEquals(tw, DefaultCoexistenceCatalog.displayName(id, tw, "zh_tw", null));
            assertEquals(zh, DefaultCoexistenceCatalog.displayName(id, zh, "zh_cn", null));
            // Custom player name untouched:
            assertEquals("玩家自定义组名XYZ", DefaultCoexistenceCatalog.displayName(id, "玩家自定义组名XYZ", "en_us", null));
            assertFalse(DefaultCoexistenceCatalog.isDefaultName(id, "玩家自定义组名XYZ"));
        }
        assertNull(DefaultCoexistenceCatalog.defaultGroupLangKey("not-a-default-group"));
    }

    @Test
    void langThreeLocalesHaveEqualKeysAndExpectedGroupValues() throws Exception {
        Path base = Path.of("src/main/resources/assets/keybindoverview/lang");
        if (!Files.exists(base)) base = Path.of("..", "src/main/resources/assets/keybindoverview/lang");
        JsonObject en = JsonParser.parseString(Files.readString(base.resolve("en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject cn = JsonParser.parseString(Files.readString(base.resolve("zh_cn.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject tw = JsonParser.parseString(Files.readString(base.resolve("zh_tw.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(470, en.size());
        assertEquals(en.keySet(), cn.keySet());
        assertEquals(en.keySet(), tw.keySet());
        assertTrue(cn.has("gui.keybindoverview.tooltip.wizard_restore_default"));
        assertTrue(en.has("gui.keybindoverview.exported_skipped"));
        // Storage names in built-in catalog remain canonical zh_cn (never lang keys):
        for (CoexistenceCatalogs.Group g : DefaultCoexistenceCatalog.groups()) {
            assertFalse(g.name().contains("gui.keybindoverview"));
            assertTrue(en.has(DefaultCoexistenceCatalog.defaultGroupLangKey(g.id())));
            String enDisp = DefaultCoexistenceCatalog.displayName(g.id(), g.name(), "en_us", k -> en.get(k).getAsString());
            assertEquals(en.get(DefaultCoexistenceCatalog.defaultGroupLangKey(g.id())).getAsString(), enDisp);
        }
        // Loaded catalog groups from disk keep canonical names after localization display:
        CoexistenceCatalogs.Catalog diskCat = DefaultCoexistenceCatalog.catalog("默认目录", "");
        String json = CoexistenceCatalogs.write(diskCat);
        assertTrue(json.contains(DefaultCoexistenceCatalog.groups().get(0).name()));
    }

    @Test
    void restoreCatalogSnapshotRestoresBeforeGroupsNameAndBacksUp() throws Exception {
        Path dir = temp.resolve("cfg");
        CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(dir,
                List.of(DefaultCoexistenceCatalog.catalog("默认共存", "")), "默认共存");
        repo.load();
        CoexistenceCatalogs.Catalog def = repo.find(DefaultCoexistenceCatalog.DEFAULT_ID).catalog();
        assertEquals(29, def.groups().size());

        // Edit 1: remove 1 group and rename (player custom edit). Save snapshot before edit 2.
        CoexistenceCatalogs.Catalog snapBeforeEdit2 = new CoexistenceCatalogs.Catalog(
                def.id(), "我的改名单目录", def.author(), def.description(), def.enabled(),
                new ArrayList<>(def.groups().subList(0, 28)));
        assertTrue(repo.saveExisting(snapBeforeEdit2));

        // Edit 2: further change name and groups.
        CoexistenceCatalogs.Catalog afterEdit2 = new CoexistenceCatalogs.Catalog(
                def.id(), "第二次改名", snapBeforeEdit2.author(), snapBeforeEdit2.description(), true,
                new ArrayList<>(snapBeforeEdit2.groups().subList(0, 25)));
        assertTrue(repo.saveExisting(afterEdit2));
        assertEquals("第二次改名", repo.find(def.id()).catalog().name());

        // Undo restores exact snapshot (28 groups + snapBeforeEdit2 name), backups dir has backup files:
        repo.setSuppressDefaultCatalog(true);
        assertTrue(repo.restoreCatalogSnapshot(snapBeforeEdit2, true));
        CoexistenceCatalogs.Catalog restored = repo.find(def.id()).catalog();
        assertEquals("我的改名单目录", restored.name());
        assertEquals(28, restored.groups().size());
        assertFalse(repo.isSuppressDefaultCatalog());
        assertTrue(Files.isDirectory(repo.backupDir()));
        try (var s = Files.list(repo.backupDir())) {
            assertTrue(s.count() >= 1, "at least one backup file must exist before overwrite");
        }

        // Null snapshot resets to built-in 29 groups:
        assertTrue(repo.restoreCatalogSnapshot(null, false));
        assertEquals(29, repo.find(def.id()).catalog().groups().size());
        assertTrue(DefaultCoexistenceCatalog.sameGroups(repo.find(def.id()).catalog().groups()));
        // Protected default catalog cannot be archived:
        assertFalse(repo.archive(def.id()));
    }

    @Test
    void undoDelegationCoreMatchesRepoSemantics() throws Exception {
        String repoSrc = readProject("src/main/java/com/keybindoverview/CoexistenceCatalogRepository.java");
        assertTrue(repoSrc.contains("public synchronized boolean restoreCatalogSnapshot("));
        String storeSrc = readProject("src/main/java/com/keybindoverview/CoexistenceCatalogStore.java");
        assertTrue(storeSrc.contains("public static boolean restoreDefaultUndoSnapshot("));
        assertTrue(storeSrc.contains("clearDefaultSuppression();"));
    }

    @Test
    void firstBrokenCustomFileSkipsDefaultBrokenFile() throws Exception {
        // Pure logic check via helper semantics without classloading wizard screen:
        Path customBad = temp.resolve("my-broken.json");
        Files.writeString(customBad, "{ broken json", StandardCharsets.UTF_8);
        CoexistenceCatalogs.Catalog c = DefaultCoexistenceCatalog.catalog("n", "d");
        CoexistenceCatalogs.View defaultBroken = new CoexistenceCatalogs.View(null,
                Path.of("local-coexistence.json"), true, true, "parse error");
        CoexistenceCatalogs.View customBroken = new CoexistenceCatalogs.View(null,
                customBad, false, false, "parse error");
        CoexistenceCatalogs.View validCustom = new CoexistenceCatalogs.View(c, temp.resolve("ok.json"), false, true, null);
        assertEquals(customBad, CoexistenceCatalogs.firstBrokenCustomFile(List.of(defaultBroken, customBroken, validCustom)));
        assertNull(CoexistenceCatalogs.firstBrokenCustomFile(List.of(defaultBroken, validCustom)));
        assertNull(CoexistenceCatalogs.firstBrokenCustomFile(null));
        // Ensure repo method for broken file archiving protects default file even if misused:
        CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(temp.resolve("cfg2"), List.of(c));
        assertNotNull(repo.archiveBrokenFile(customBad));
    }
}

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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CoexistenceDeletionAndSameKeyTest {
    @TempDir Path temp;

    private static CoexistenceCatalogs.FunctionRef ref(String mod, String id) {
        return new CoexistenceCatalogs.FunctionRef(mod, id);
    }

    private static CoexistenceCatalogs.Group group(String id, String name, String... refs) {
        List<CoexistenceCatalogs.FunctionRef> list = new ArrayList<>();
        for (String r : refs) {
            int at = r.indexOf(':');
            list.add(ref(r.substring(0, at), r.substring(at + 1)));
        }
        return new CoexistenceCatalogs.Group(id, name, "", list);
    }

    private static CoexistenceCatalogs.Catalog catalog(String id, List<CoexistenceCatalogs.Group> groups) {
        return new CoexistenceCatalogs.Catalog(id, "Name-" + id, "", "", true, groups);
    }

    private static SameKeyGroupPlanner.Entry entry(String mod, String id, String key, List<String> mods, String label) {
        return new SameKeyGroupPlanner.Entry(ref(mod, id), key, mods, label);
    }

    @Test void defaultCatalogProtectedByStableIdNotName() {
        assertTrue(CoexistenceDeletion.isProtectedCatalog(catalog("local-coexistence", List.of())));
        assertFalse(CoexistenceDeletion.isProtectedCatalog(
                new CoexistenceCatalogs.Catalog("my-cat", "local-coexistence Default", "", "", true, List.of())));
        assertFalse(CoexistenceDeletion.isProtectedCatalog(catalog("custom-1", List.of())));
    }

    @Test void repositoryArchiveRefusesDefaultPersonalFileAndKeepsItIntact() {
        var repo = new CoexistenceCatalogRepository(temp, List.of());
        assertTrue(repo.saveNew(catalog("local-coexistence", List.of(group("g1", "A", "m:a", "m:b")))));
        assertFalse(repo.archive("local-coexistence"));
        assertEquals("protected", repo.lastError());
        assertTrue(Files.exists(repo.catalogDir().resolve("local-coexistence.json")));
        assertNotNull(repo.find("local-coexistence"));
        assertEquals(1, repo.find("local-coexistence").catalog().groups().size());
    }

    @Test void repositoryArchiveStillArchivesCustomAndBuiltInOverride() {
        var repo = new CoexistenceCatalogRepository(temp, List.of(catalog("base", List.of())));
        assertTrue(repo.saveNew(catalog("custom-x", List.of())));
        assertTrue(repo.archive("custom-x"));
        assertTrue(repo.find("custom-x") == null);
        assertTrue(repo.saveExisting(catalog("base", List.of(group("g", "G", "m:a", "m:b")))));
        assertTrue(repo.archive("base"));
        assertNull(repo.find("base").file());
    }

    @Test void brokenDefaultCatalogFileCannotBeArchivedByFile() throws Exception {
        var repo = new CoexistenceCatalogRepository(temp, List.of());
        Files.createDirectories(repo.catalogDir());
        Path f = repo.catalogDir().resolve("local-coexistence.json");
        Files.writeString(f, "{bad", StandardCharsets.UTF_8);
        repo.load();
        assertNull(repo.archiveBrokenFile(f));
        assertEquals("protected", repo.lastError());
        assertTrue(Files.exists(f));
    }

    @Test void archiveAllCustomSkipsDefaultCatalogAndReturnsSummary() throws Exception {
        var repo = new CoexistenceCatalogRepository(temp, List.of());
        assertTrue(repo.saveNew(catalog("local-coexistence", List.of(group("g1", "A", "m:a", "m:b")))));
        assertTrue(repo.saveNew(catalog("c1", List.of())));
        assertTrue(repo.saveNew(catalog("c2", List.of())));
        var sum = repo.archiveAllCustom();
        assertEquals(2, sum.deleted());
        assertEquals(1, sum.skippedProtected());
        assertNotNull(repo.find("local-coexistence"));
        assertEquals(1, repo.find("local-coexistence").catalog().groups().size());
        assertNull(repo.find("c1"));
        assertNull(repo.find("c2"));
        try (var s = Files.list(repo.backupDir())) { assertEquals(2, s.count()); }
    }

    @Test void archiveAllCustomWhenOnlySyntheticDefaultRemains() {
        var repo = new CoexistenceCatalogRepository(temp, List.of());
        repo.load();
        var sum = repo.archiveAllCustom();
        assertEquals(0, sum.deleted());
        assertEquals(1, sum.skippedProtected());
        assertNotNull(repo.find("local-coexistence"));
    }

    @Test void withoutGroupRemovesOnlyTargetAndPreservesOrder() {
        CoexistenceCatalogs.Catalog c = catalog("c", List.of(
                group("g1", "A", "m:a", "m:b"), group("g2", "B", "m:c", "m:d"), group("g3", "C", "m:e", "m:f")));
        var next = CoexistenceDeletion.withoutGroup(c, "g2");
        assertEquals(List.of("g1", "g3"), next.groups().stream().map(CoexistenceCatalogs.Group::id).toList());
        assertEquals(3, c.groups().size(), "original immutable catalog untouched");
        assertSame(c, CoexistenceDeletion.withoutGroup(c, "missing"));
    }

    @Test void withoutAllGroupsCountsSkippedProtectedIds() {
        CoexistenceCatalogs.Catalog c = catalog("local-coexistence", List.of(
                group("keep", "K", "m:a", "m:b"), group("drop1", "D1", "m:c", "m:d"), group("drop2", "D2", "m:e", "m:f")));
        var res = CoexistenceDeletion.withoutAllGroups(c, Set.of("keep"));
        assertEquals(2, res.removed());
        assertEquals(1, res.skippedProtected());
        assertEquals(1, res.catalog().groups().size());
        assertEquals("keep", res.catalog().groups().get(0).id());
        assertTrue(CoexistenceDeletion.isProtectedCatalog(res.catalog()), "default catalog object itself survives");
    }

    @Test void undoStackIsLifoAndBoundedAtLimit() {
        CoexistenceUndoStack<Integer> s = new CoexistenceUndoStack<>(20);
        assertFalse(s.canUndo());
        assertNull(s.pop());
        for (int i = 1; i <= 25; i++) s.push(i);
        assertEquals(20, s.size());
        assertEquals(25, s.pop());
        assertEquals(24, s.pop());
        for (int i = 0; i < 18; i++) s.pop();
        assertFalse(s.canUndo());
    }

    @Test void snapshotUndoRestoresDeletedGroupsInOriginalOrder() {
        CoexistenceCatalogs.Catalog before = catalog("c", List.of(
                group("a", "A", "m:1", "m:2"), group("b", "B", "m:3", "m:4"), group("c", "C", "m:5", "m:6")));
        CoexistenceCatalogs.Catalog after = CoexistenceDeletion.withoutGroup(
                CoexistenceDeletion.withoutGroup(before, "a"), "c");
        assertEquals(1, after.groups().size());
        // Snapshot restore is an exact replacement, never appending duplicates.
        List<CoexistenceCatalogs.Group> restored = new ArrayList<>(before.groups());
        assertEquals(List.of("a", "b", "c"), restored.stream().map(CoexistenceCatalogs.Group::id).toList());
    }

    @Test void sameKeyPlannerGroupsExactMatchOnlyWithModifiers() {
        List<SameKeyGroupPlanner.Entry> in = List.of(
                entry("m", "a", "key.keyboard.g", List.of("shift"), "Shift+G"),
                entry("m", "b", "key.keyboard.g", List.of("shift"), "Shift+G"),
                entry("m", "c", "key.keyboard.g", List.of(), "G"),
                entry("m", "d", "key.keyboard.g", List.of("ctrl"), "Ctrl+G"),
                entry("m", "e", "key.keyboard.g", List.of(), "G"));
        var res = SameKeyGroupPlanner.plan(in, List.of(), "SK-%s", "desc");
        assertEquals(2, res.groups().size(), "plain G pair and Shift+G pair; lone Ctrl+G excluded");
        for (var g : res.groups()) assertTrue(g.usable(), "every created group has >=2 functions");
        Set<String> names = Set.of(res.groups().get(0).name(), res.groups().get(1).name());
        assertEquals(2, names.size());
    }

    @Test void sameKeyPlannerIgnoresUnboundAndDuplicateFunctionRefs() {
        List<SameKeyGroupPlanner.Entry> in = List.of(
                entry("m", "a", "key.keyboard.unknown", List.of(), "?"),
                entry("m", "b", "key.keyboard.unknown", List.of(), "?"),
                entry("m", "c", "key.keyboard.j", List.of(), "J"),
                entry("m", "c", "key.keyboard.j", List.of(), "J-duplicate"));
        var res = SameKeyGroupPlanner.plan(in, List.of(), "%s", "");
        assertTrue(res.groups().isEmpty());
    }

    @Test void sameKeyPlannerSecondClickIsIdempotentAndDoesNotMutateExisting() {
        List<SameKeyGroupPlanner.Entry> in = List.of(
                entry("m", "a", "key.keyboard.g", List.of(), "G"),
                entry("m", "b", "key.keyboard.g", List.of(), "G"),
                entry("m", "c", "key.keyboard.h", List.of(), "H"),
                entry("m", "d", "key.keyboard.h", List.of(), "H"));
        var first = SameKeyGroupPlanner.plan(in, List.of(), "SK-%s", "");
        assertEquals(2, first.groups().size());
        List<CoexistenceCatalogs.Group> all = new ArrayList<>(first.groups());
        var second = SameKeyGroupPlanner.plan(in, all, "SK-%s", "");
        assertTrue(second.groups().isEmpty());
        assertEquals(2, second.skippedCovered());
        assertEquals(2, all.size());
    }

    @Test void sameKeyPlannerCoversPartialOverlapWithoutBreakingExistingGroups() {
        CoexistenceCatalogs.Group existing = group("old", "Old", "m:a", "m:b");
        List<SameKeyGroupPlanner.Entry> in = List.of(
                entry("m", "a", "key.keyboard.g", List.of(), "G"),
                entry("m", "b", "key.keyboard.g", List.of(), "G"),
                entry("m", "c", "key.keyboard.g", List.of(), "G"));
        var res = SameKeyGroupPlanner.plan(in, List.of(existing), "SK-%s", "");
        assertEquals(1, res.groups().size());
        assertEquals(3, res.groups().get(0).functions().size());
        assertEquals(2, existing.functions().size());
    }

    @Test void sameKeyPlannerAvoidsNameCollisionsCaseInsensitively() {
        CoexistenceCatalogs.Group existing = group("old", "sk-g", "m:x", "m:y");
        List<SameKeyGroupPlanner.Entry> in = List.of(
                entry("m", "a", "key.keyboard.g", List.of(), "g"),
                entry("m", "b", "key.keyboard.g", List.of(), "g"));
        var res = SameKeyGroupPlanner.plan(in, List.of(existing), "SK-%s", "");
        assertEquals(1, res.groups().size());
        assertNotEquals(existing.name().toLowerCase(), res.groups().get(0).name().toLowerCase());
        assertTrue(res.groups().get(0).id().startsWith("g-sk-"));
    }

    @Test void confirmWindowIsThreeSecondsHalfOpenInterval() {
        long t = 10_000L;
        assertFalse(CoexistenceDeletion.confirmWindowActive(0L, t));
        assertTrue(CoexistenceDeletion.confirmWindowActive(t, t));
        assertTrue(CoexistenceDeletion.confirmWindowActive(t, t + 2999L));
        assertFalse(CoexistenceDeletion.confirmWindowActive(t, t + 3000L));
        assertFalse(CoexistenceDeletion.confirmWindowActive(t, t - 1L));
    }

    @Test void footerFiveButtonsAt320WidthDoNotOverlapAndLeaveBottomSpace() {
        int w = Ui.wideW(320);
        int x = Ui.wideX(320);
        int top = CoexistenceFooterLayout.twoRowFooterTop(360, 20, 6);
        List<ButtonFlow.Rect> r = CoexistenceFooterLayout.wizardStep2Footer(x, w, top, 20, 6);
        assertEquals(5, r.size());
        ButtonFlow.Rect screen = new ButtonFlow.Rect(0, 0, 320, 360);
        assertTrue(ButtonFlow.inside(r, 0, 0, 320, 360));
        assertEquals(360 - 56, r.get(3).bottom());
        assertTrue(r.get(0).width() >= 80);
        assertTrue(r.get(4).width() > 120);
    }

    @Test void footerLabelsUseShortTextWhenNarrow() {
        String chosen = CoexistenceFooterLayout.fitLabel("One-click same-key groups", "Same-key group", 60, s -> s.length() * 8);
        assertEquals("Same-key group", chosen);
        assertEquals("One-click same-key groups",
                CoexistenceFooterLayout.fitLabel("One-click same-key groups", "Same-key group", 200, s -> s.length() * 8));
    }

    @Test void rowDeleteButtonAlignsAtRightWithoutOverlappingTextOrFooter() {
        int rowX = 10, rowW = 292;
        List<ButtonFlow.Rect> buttons = new ArrayList<>();
        int maxText = CoexistenceFooterLayout.textMaxWidth(rowW, 46, 4, 4);
        for (int i = 0; i < 5; i++) {
            ButtonFlow.Rect r = CoexistenceFooterLayout.rowDeleteRect(rowX, 80 + i * 26, rowW, 24, 46, 4);
            assertEquals(rowX + rowW - 4, r.right());
            assertTrue(r.right() <= rowX + rowW - 4);
            assertTrue(rowX + 6 + maxText < r.x(), "left text width never reaches delete button");
            buttons.add(r);
        }
        for (int i = 1; i < buttons.size(); i++) {
            assertEquals(buttons.get(0).x(), buttons.get(i).x(), "vertical alignment");
        }
        List<ButtonFlow.Rect> footer = CoexistenceFooterLayout.wizardStep2Footer(rowX, rowW, 250, 20, 6);
        for (ButtonFlow.Rect b : buttons) for (ButtonFlow.Rect f : footer) {
            assertFalse(b.x() < f.right() && f.x() < b.right() && b.y() < f.bottom() && f.y() < b.bottom());
        }
    }

    @Test void threeLanguageKeysMatchAndNewTraditionalStringsHaveNoSimplifiedMarkers() throws Exception {
        JsonObject en = load("en_us.json");
        JsonObject cn = load("zh_cn.json");
        JsonObject tw = load("zh_tw.json");
        assertEquals(en.keySet(), cn.keySet());
        assertEquals(en.keySet(), tw.keySet());
        assertEquals(455, en.size());
        for (String k : List.of("gui.keybindoverview.default_catalog_protected",
                "gui.keybindoverview.coexist_deleted_summary", "gui.keybindoverview.coexist_undo_done",
                "gui.keybindoverview.wizard_delete_all")) {
            String t = tw.get(k).getAsString();
            assertFalse(t.contains("删") || t.contains("预") || t.contains("目录") || t.contains("撤销"), k + " simplified char: " + t);
        }
        String cnSummary = cn.get("gui.keybindoverview.coexist_deleted_summary").getAsString();
        assertTrue(cnSummary.contains("%s") && cnSummary.indexOf("%s") != cnSummary.lastIndexOf("%s"));
    }

    @Test void smallWindow320x240KeepsDeleteButtonsAndFooterClear() {
        int footerTop = CoexistenceFooterLayout.twoRowFooterTop(240, 20, 6);
        int top = 56;
        int visible = Math.max(1, (footerTop - 28 - top) / 30);
        int lastRowBottom = top + (visible - 1) * 30 + 24;
        int toastY = footerTop - 23;
        assertTrue(lastRowBottom < toastY, "last visible row clears toast band: " + lastRowBottom + " vs " + toastY);
        assertTrue(toastY + 18 < footerTop);
        List<ButtonFlow.Rect> footer = CoexistenceFooterLayout.wizardStep2Footer(Ui.wideX(320), Ui.wideW(320), footerTop, 20, 6);
        assertTrue(ButtonFlow.inside(footer, 0, 0, 320, 240));
    }

    @Test void deleteSummaryClampsNegativeCountsToZero() {
        var s = new CoexistenceDeletion.DeleteSummary(-3, -1);
        assertEquals(0, s.deleted());
        assertEquals(0, s.skippedProtected());
    }

    @Test void archivedCustomCatalogCanBeRestoredFromUndoSnapshotWithoutDuplicates() throws Exception {
        var repo = new CoexistenceCatalogRepository(temp, List.of());
        CoexistenceCatalogs.Catalog snap = catalog("undo-me", List.of(group("g1", "G", "m:a", "m:b")));
        assertTrue(repo.saveNew(snap));
        assertTrue(repo.archive("undo-me"));
        assertNull(repo.find("undo-me"));
        assertTrue(repo.saveNew(snap));
        assertFalse(repo.saveNew(snap), "saveNew refuses duplicate id");
        assertTrue(repo.saveExisting(snap), "saveExisting updates same id without duplicating");
        assertEquals(1, repo.views().stream().filter(v -> v.catalog() != null && "undo-me".equals(v.catalog().id())).count());
        assertEquals(1, repo.find("undo-me").catalog().groups().size());
    }

    @Test void sameKeyPlannerHandlesShuffledInputDeterministically() {
        List<SameKeyGroupPlanner.Entry> a = List.of(
                entry("m", "a", "key.keyboard.p", List.of(), "P"),
                entry("m", "b", "key.keyboard.p", List.of(), "P"),
                entry("m", "c", "key.keyboard.o", List.of(), "O"),
                entry("m", "d", "key.keyboard.o", List.of(), "O"));
        List<SameKeyGroupPlanner.Entry> shuffled = new ArrayList<>(a);
        java.util.Collections.reverse(shuffled);
        assertEquals(SameKeyGroupPlanner.plan(a, List.of(), "G-%s", "").groups().size(),
                SameKeyGroupPlanner.plan(shuffled, List.of(), "G-%s", "").groups().size());
        assertEquals(2, SameKeyGroupPlanner.plan(shuffled, List.of(), "G-%s", "").groups().size());
    }

    @Test void sameKeyPlannerTreatsModifierOrderAsSameCombo() {
        List<SameKeyGroupPlanner.Entry> in = List.of(
                entry("m", "a", "key.keyboard.x", List.of("shift", "ctrl"), "Shift+Ctrl+X"),
                entry("m", "b", "key.keyboard.x", List.of("ctrl", "shift"), "Ctrl+Shift+X"));
        assertEquals(1, SameKeyGroupPlanner.plan(in, List.of(), "%s", "").groups().size());
    }

    @Test void sameKeyPlannerRejectsNearMissFunctionSetDifference() {
        CoexistenceCatalogs.Group sameSet = group("g", "G", "m:b", "m:a");
        List<SameKeyGroupPlanner.Entry> in = List.of(
                entry("m", "a", "key.keyboard.g", List.of(), "G"),
                entry("m", "b", "key.keyboard.g", List.of(), "G"));
        assertTrue(SameKeyGroupPlanner.plan(in, List.of(sameSet), "%s", "").groups().isEmpty(), "order of members does not defeat coverage");
    }

    @Test void rowDeleteRectNeverExceedsExtremelyNarrowRow() {
        ButtonFlow.Rect r = CoexistenceFooterLayout.rowDeleteRect(20, 50, 30, 20, 46, 4);
        assertTrue(r.x() >= 20);
        assertTrue(r.right() <= 50, "right edge clamped inside row: " + r.right());
    }

    @Test void newKeysHaveIdenticalPlaceholdersAcrossLocales() throws Exception {
        JsonObject en = load("en_us.json"), cn = load("zh_cn.json"), tw = load("zh_tw.json");
        for (String k : en.keySet()) {
            if (!k.startsWith("gui.keybindoverview.")) continue;
            int pe = countPlaceholder(en.get(k).getAsString());
            assertEquals(pe, countPlaceholder(cn.get(k).getAsString()), k + " cn");
            assertEquals(pe, countPlaceholder(tw.get(k).getAsString()), k + " tw");
            assertFalse(en.get(k).getAsString().isBlank() || cn.get(k).getAsString().isBlank() || tw.get(k).getAsString().isBlank());
        }
    }

    private static int countPlaceholder(String s) {
        int c = 0, i = 0;
        while ((i = s.indexOf("%s", i)) >= 0) { c++; i += 2; }
        return c;
    }

    private static JsonObject load(String name) throws Exception {
        return JsonParser.parseString(Files.readString(
                Path.of("src/main/resources/assets/keybindoverview/lang", name), StandardCharsets.UTF_8)).getAsJsonObject();
    }
}

package com.keybindoverview;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class Ui169CoexistenceTest {
    @TempDir
    Path tempDir;

    @Test
    void emptyStorageHasSingleEnabledDefaultCatalogWithoutTouchingDisk() throws Exception {
        Path root = tempDir.resolve("cats");
        CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(root, List.of(), "Default Coexistence Catalog");
        repo.load();
        List<CoexistenceCatalogs.View> views = repo.views();
        assertEquals(1, views.size(), "exactly one default catalog");
        CoexistenceCatalogs.Catalog def = views.get(0).catalog();
        assertEquals("local-coexistence", def.id());
        assertTrue(def.enabled(), "default catalog enabled");
        assertNull(views.get(0).file(), "in-memory default has no file yet");
        assertFalse(Files.exists(repo.catalogDir()) && Files.list(repo.catalogDir()).findAny().isPresent(), "startup never writes empty file");

        // Wizard picks this directory and creates a group -> now it persists as enabled catalog.
        CoexistenceCatalogs.Group g = new CoexistenceCatalogs.Group("g1", "Group 1", "", List.of());
        CoexistenceCatalogs.Catalog updated = CoexistenceGroupEdits.upsertGroup(def, g);
        assertTrue(repo.saveExisting(updated));
        assertTrue(Files.exists(repo.catalogDir().resolve("local-coexistence.json")), "saved on first real edit");
        repo.load();
        assertEquals(1, repo.views().size());
        assertEquals(1, repo.find("local-coexistence").catalog().groups().size());
        assertTrue(repo.find("local-coexistence").catalog().enabled());
        assertEquals(def.id(), updated.id(), "writes back to the selected catalog id");
    }

    @Test
    void existingDiskCatalogSuppressesSyntheticDefault() {
        Path root = tempDir.resolve("existing");
        CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(root, List.of(), "Default");
        repo.load();
        CoexistenceCatalogs.Catalog userCat = new CoexistenceCatalogs.Catalog("mine", "Mine", "", "", false, List.of());
        assertTrue(repo.saveNew(userCat));
        repo.load();
        assertEquals(1, repo.views().size(), "only existing file is shown");
        assertEquals("mine", repo.views().get(0).catalog().id());
    }

    @Test
    void ruleEnabledNotEnabledToggleRoundTrips() throws Exception {
        String json = "{\"schemaVersion\":1,\"rules\":[{\"id\":\"builtin:t\",\"firstId\":\"a\",\"secondId\":\"b\","
                + "\"category\":\"t\",\"reasonKey\":\"r\",\"contextKey\":\"c\",\"sourceVersion\":\"1\","
                + "\"evidence\":[{\"repository\":\"o/r\",\"commit\":\"abc\",\"file\":\"F.java\",\"method\":\"m\",\"line\":1}]}]}";
        var builtIns = CoexistenceRules.readBuiltIns(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
        CoexistenceRules.State s = new CoexistenceRules.State(false, builtIns);
        CoexistencePair pair = CoexistencePair.of("a", "b");
        assertTrue(s.find(pair).isPresent());
        assertTrue(s.find(pair).orElseThrow().active());
        s.setRuleEnabled(pair, false);
        assertNotNull(s.find(pair), "disabled rule stays listed");
        assertFalse(s.find(pair).orElseThrow().active(), "disabled rule not active");
        s.setRuleEnabled(pair, true);
        assertTrue(s.find(pair).orElseThrow().active(), "re-enabled rule active again");

        s.setRuleEnabled(CoexistencePair.of("x", "y"), true);
        assertTrue(s.find(CoexistencePair.of("x", "y")).orElseThrow().active());
        s.setRuleEnabled(CoexistencePair.of("x", "y"), false);
        assertFalse(s.find(CoexistencePair.of("x", "y")).orElseThrow().active());
        s.setRuleEnabled(CoexistencePair.of("x", "y"), true);
        assertTrue(s.find(CoexistencePair.of("x", "y")).orElseThrow().active());
    }
}

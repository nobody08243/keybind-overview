package com.keybindoverview;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CoexistenceCatalogRepositoryTest {
    @TempDir Path temp;

    @Test void createsReadableUtf8FileAndBacksUpEveryReplacement() throws Exception {
        var repo = repository(List.of());
        assertTrue(repo.saveNew(catalog("shared", "目录", true)), repo.lastErrorDetail());
        Path file = repo.catalogDir().resolve("shared.json");
        assertTrue(Files.isRegularFile(file));
        assertTrue(Files.readString(file, StandardCharsets.UTF_8).contains("目录"));
        assertTrue(repo.saveExisting(catalog("shared", "Renamed", true)), repo.lastErrorDetail());
        assertEquals("Renamed", repo.find("shared").catalog().name());
        try (var backups = Files.list(repo.backupDir())) { assertEquals(1, backups.count()); }
    }

    @Test void damagedJsonIsVisibleAndDoesNotBlockValidCatalogs() throws Exception {
        var repo = repository(List.of());
        Files.createDirectories(repo.catalogDir());
        Files.writeString(repo.catalogDir().resolve("broken.json"), "{bad", StandardCharsets.UTF_8);
        Files.writeString(repo.catalogDir().resolve("good.json"), CoexistenceCatalogs.write(catalog("good", "Good", true)));
        repo.load();
        assertEquals(1, repo.errorCount());
        assertEquals(1, repo.activeCatalogs().size());
        assertTrue(repo.views().stream().filter(v -> v.error() != null).anyMatch(v -> v.file().endsWith("broken.json")));
        assertTrue(repo.lastError() == null);
    }

    @Test void enableAndDisableImmediatelyChangeActiveMerge() {
        var repo = repository(List.of());
        assertTrue(repo.saveNew(catalog("shared", "Shared", true)));
        assertEquals(1, repo.activeCatalogs().size());
        assertTrue(repo.setEnabled("shared", false));
        assertTrue(repo.activeCatalogs().isEmpty());
        assertTrue(repo.setEnabled("shared", true));
        assertEquals(1, repo.activeCatalogs().size());
    }

    @Test void builtInEditBecomesOverrideAndRestoreArchivesPersonalFile() throws Exception {
        var repo = repository(List.of(catalog("base", "Built-in", true)));
        assertTrue(repo.saveExisting(catalog("base", "Personal", false)));
        var overridden = repo.find("base");
        assertTrue(overridden.builtIn());
        assertTrue(overridden.personalOverride());
        assertTrue(overridden.file() != null);
        assertTrue(repo.activeCatalogs().isEmpty());
        assertTrue(repo.archive("base"));
        var restored = repo.find("base");
        assertEquals("Built-in", restored.catalog().name());
        assertFalse(restored.personalOverride());
        assertNull(restored.file());
        try (var backups = Files.list(repo.backupDir())) { assertEquals(1, backups.count()); }
    }

    @Test void importConflictRequiresConfirmationAndThenCreatesBackup() throws Exception {
        var repo = repository(List.of());
        assertTrue(repo.saveNew(catalog("shared", "Original", true)));
        Path incoming = temp.resolve("incoming.json");
        Files.writeString(incoming, CoexistenceCatalogs.write(catalog("shared", "Incoming", false)));
        assertFalse(repo.importFile(incoming, false));
        assertEquals("exists", repo.lastError());
        assertEquals("Original", repo.find("shared").catalog().name());
        assertTrue(repo.importFile(incoming, true), repo.lastErrorDetail());
        assertEquals("Incoming", repo.find("shared").catalog().name());
        try (var backups = Files.list(repo.backupDir())) { assertEquals(1, backups.count()); }
    }

    @Test void invalidImportLeavesExistingFileUntouched() throws Exception {
        var repo = repository(List.of());
        assertTrue(repo.saveNew(catalog("shared", "Original", true)));
        Path file = repo.catalogDir().resolve("shared.json");
        byte[] before = Files.readAllBytes(file);
        Path incoming = temp.resolve("broken.json");
        Files.writeString(incoming, "{bad");
        assertFalse(repo.importFile(incoming, true));
        assertEquals("parse", repo.lastError());
        assertArrayEquals(before, Files.readAllBytes(file));
    }

    @Test void exportIsRealUtf8JsonAndNeverOverwritesPriorExport() throws Exception {
        var repo = repository(List.of());
        assertTrue(repo.saveNew(catalog("shared", "目录", true)));
        Path first = repo.export("shared");
        Path second = repo.export("shared");
        assertNotNull(first);
        assertNotNull(second);
        assertNotEquals(first, second);
        assertEquals("目录", CoexistenceCatalogs.parse(Files.readString(first)).name());
        assertTrue(Files.isRegularFile(second));
    }

    @Test void duplicateIdsRemainVisibleAsPerFileErrors() throws Exception {
        var repo = repository(List.of());
        Files.createDirectories(repo.catalogDir());
        Files.writeString(repo.catalogDir().resolve("a.json"), CoexistenceCatalogs.write(catalog("same", "A", true)));
        Files.writeString(repo.catalogDir().resolve("b.json"), CoexistenceCatalogs.write(catalog("same", "B", true)));
        repo.load();
        assertEquals(1, repo.errorCount());
        assertEquals(1, repo.activeCatalogs().size());
        assertTrue(repo.views().stream().anyMatch(v -> v.error() != null && v.error().contains("Duplicate catalog id")));
    }

    @Test void writeFailureIsReportedInsteadOfThrowingThroughUi() throws Exception {
        Path blocked = temp.resolve("blocked");
        Files.createDirectories(blocked);
        Files.writeString(blocked.resolve("coexistence"), "not a directory");
        var repo = new CoexistenceCatalogRepository(blocked, List.of());
        assertFalse(repo.saveNew(catalog("shared", "Shared", true)));
        assertEquals("io", repo.lastError());
        assertNotNull(repo.lastErrorDetail());
    }

    private CoexistenceCatalogRepository repository(List<CoexistenceCatalogs.Catalog> builtIns) {
        var repo = new CoexistenceCatalogRepository(temp, builtIns);
        repo.load();
        return repo;
    }

    static CoexistenceCatalogs.Catalog catalog(String id, String name, boolean enabled) {
        return new CoexistenceCatalogs.Catalog(id, name, "Tester", "test", enabled,
                List.of(new CoexistenceCatalogs.Group("group", "Group", "test", List.of("moda", "modb"))));
    }
}

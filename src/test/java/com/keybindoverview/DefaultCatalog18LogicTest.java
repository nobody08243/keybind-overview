package com.keybindoverview;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class DefaultCatalog18LogicTest {
    @TempDir Path temp;

    @Test void builtInHas29ValidTwoFunctionGroups() {
        List<CoexistenceCatalogs.Group> g = DefaultCoexistenceCatalog.groups();
        assertEquals(29, g.size());
        Set<String> ids = new HashSet<>();
        for (CoexistenceCatalogs.Group grp : g) {
            assertTrue(ids.add(grp.id()), "duplicate id " + grp.id());
            assertEquals(2, grp.functions().size());
            assertFalse(grp.name().contains("Format error"));
        }
        CoexistenceCatalogs.Catalog c = DefaultCoexistenceCatalog.catalog("默认共存目录", "desc");
        assertEquals("local-coexistence", c.id());
        assertTrue(c.enabled());
        assertTrue(DefaultCoexistenceCatalog.sameGroups(c.groups()));
    }

    @Test void defaultIdMatchesStoreConstant() {
        assertEquals(CoexistenceCatalogStore.QUICK_CATALOG_ID, DefaultCoexistenceCatalog.DEFAULT_ID);
        assertTrue(CoexistenceDeletion.isDefaultCatalogId(DefaultCoexistenceCatalog.DEFAULT_ID));
        assertFalse(CoexistenceDeletion.isDefaultCatalogId("custom-1"));
    }

    @Test void sameGroupsDetectsUserEdits() {
        CoexistenceCatalogs.Catalog c = DefaultCoexistenceCatalog.catalog("n", "d");
        List<CoexistenceCatalogs.Group> edited = new ArrayList<>(c.groups());
        edited.remove(0);
        assertFalse(DefaultCoexistenceCatalog.sameGroups(edited));
    }

    @Test void defaultIdHealthyCheckAcceptsContentEdits() {
        CoexistenceCatalogs.Catalog c = DefaultCoexistenceCatalog.catalog("自定义名", "d");
        List<CoexistenceCatalogs.Group> edited = new ArrayList<>(c.groups());
        edited.remove(0);
        edited.remove(0);
        String json = CoexistenceCatalogs.write(new CoexistenceCatalogs.Catalog(c.id(), c.name(), c.author(), c.description(), false, edited));
        assertTrue(DefaultCatalogRepair.isHealthyCatalogJson(json, "local-coexistence"));
        assertFalse(DefaultCatalogRepair.isHealthyCatalogJson(json, "other-id"));
        assertFalse(DefaultCatalogRepair.isHealthyCatalogJson("{broken", "local-coexistence"));
        assertFalse(DefaultCatalogRepair.isHealthyCatalogJson("{\"schemaVersion\":3,\"id\":\"local-coexistence\"}", "local-coexistence"));
    }

    @Test void cleanGroupNameStripsFormatErrorPrefix() throws Exception {
        assertEquals("abc", CoexistenceCatalogs.cleanGroupName("Format error: abc"));
        assertEquals("abc", CoexistenceCatalogs.cleanGroupName("Format error: Format error: abc"));
        String dirty = "{\"schemaVersion\":2,\"id\":\"x1\",\"name\":\"n\",\"enabled\":true,\"groups\":[{\"id\":\"g1\",\"name\":\"Format error: F3\",\"functions\":[{\"modId\":\"minecraft\",\"keybindingId\":\"vanilla:key.chat\"},{\"modId\":\"minecraft\",\"keybindingId\":\"vanilla:key.forward\"}]}]}";
        assertEquals("F3", CoexistenceCatalogs.parse(dirty).groups().get(0).name());
    }

    @Test void externalReadOnlyUsesExactGroupKey() {
        assertTrue(KeybindSnapshots.isExternalReadOnlyGroupId("commandkeys"));
        assertTrue(KeybindSnapshots.isExternalReadOnlyGroupId(IpnAdapter.GROUP_KEY));
        assertFalse(KeybindSnapshots.isExternalReadOnlyGroupId("mycommandkeyshelper"));
        assertFalse(KeybindSnapshots.isExternalReadOnlyGroupId("some-inventoryprofiles-addon"));
    }

    @Test void derivedSlotColorsAreDistinctBeyondPalette() {
        int[] palette = { 0xFFFF0000, 0xFF00FF00, 0xFF0000FF };
        Set<Integer> seen = new HashSet<>();
        for (int slot = 0; slot < palette.length; slot++) seen.add(palette[slot] & 0x00FFFFFF);
        for (int slot = palette.length; slot < palette.length + 10; slot++) {
            int c1 = KeybindColors.slotColor(palette, slot);
            assertEquals(c1, KeybindColors.slotColor(palette, slot));
            assertTrue(seen.add(c1 & 0x00FFFFFF), "duplicate derived color for slot " + slot);
        }
    }

    @Test void repositoryDefaultContentEditableAndProtectedFromWholeDelete() throws Exception {
        CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(temp.resolve("cfg"),
                List.of(DefaultCoexistenceCatalog.catalog("n", "d")), "n");
        repo.load();
        CoexistenceCatalogs.View v = repo.find("local-coexistence");
        assertNotNull(v);
        assertEquals(29, v.catalog().groups().size());
        assertTrue(CoexistenceDeletion.isProtectedView(v));
        List<CoexistenceCatalogs.Group> fewer = new ArrayList<>(v.catalog().groups());
        fewer.remove(0);
        CoexistenceCatalogs.Catalog edited = new CoexistenceCatalogs.Catalog(v.catalog().id(), v.catalog().name(),
                v.catalog().author(), v.catalog().description(), v.catalog().enabled(), fewer);
        assertTrue(repo.saveExisting(edited));
        assertEquals(28, repo.find("local-coexistence").catalog().groups().size());
        assertFalse(repo.archive("local-coexistence"));
        assertNotNull(repo.find("local-coexistence"));
    }

    @Test void resetOverwritesEditedFileWithSnapshotUndoRestores() throws Exception {
        CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(temp.resolve("cfg2"),
                List.of(DefaultCoexistenceCatalog.catalog("n", "d")), "n");
        repo.load();
        CoexistenceCatalogs.Catalog builtIn = repo.find("local-coexistence").catalog();
        List<CoexistenceCatalogs.Group> fewer = new ArrayList<>(builtIn.groups());
        fewer.remove(0);
        CoexistenceCatalogs.Catalog edited = new CoexistenceCatalogs.Catalog(builtIn.id(), builtIn.name(),
                builtIn.author(), builtIn.description(), builtIn.enabled(), fewer);
        assertTrue(repo.saveExisting(edited));
        assertTrue(repo.saveExisting(builtIn));
        assertEquals(29, repo.find("local-coexistence").catalog().groups().size());
        assertTrue(repo.saveExisting(edited));
        assertEquals(28, repo.find("local-coexistence").catalog().groups().size());
    }

    @Test void corruptDefaultRepairBacksUpAndRebuilds29Groups() throws Exception {
        Path dir = temp.resolve("cat");
        Path backups = temp.resolve("bak");
        Files.createDirectories(dir);
        Path orig = dir.resolve("local-coexistence.json");
        Files.writeString(orig, "{broken-json");
        CoexistenceCatalogs.Catalog def = DefaultCoexistenceCatalog.catalog("默认共存目录", "d");
        DefaultCatalogRepair.RepairResult r = DefaultCatalogRepair.repair(orig, backups, CoexistenceCatalogs.write(def));
        assertTrue(r.ok(), r.error());
        assertTrue(Files.exists(r.archiveFile()));
        assertEquals("{broken-json", Files.readString(r.archiveFile()));
        assertEquals(29, CoexistenceCatalogs.parse(Files.readString(orig)).groups().size());
    }
}
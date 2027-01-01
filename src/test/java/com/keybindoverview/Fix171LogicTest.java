package com.keybindoverview;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class Fix171LogicTest {
    @TempDir
    Path tempDir;

    private static final Set<String> LOADED = Set.of("minecraft", "litematica", "minihud", "sodium", "malilib");

    @Test
    void verifiedCategoryNamespaceWins() {
        assertEquals("litematica", KeybindGroups.inferModGroup(
                "litematica", "main", "key.othermod.foo", LOADED, Map.of()));
    }

    @Test
    void unknownNamespaceIsNotGuessedAsModGroup() {
        assertEquals("minecraft", KeybindGroups.inferModGroup(
                "unloadedlib", "main", "key.unloadedlib.open", LOADED, Map.of()));
        // Falls back to translation key hint only when that hint matches a genuinely loaded mod.
        assertEquals("litematica", KeybindGroups.inferModGroup(
                "unloadedlib", "main", "key.litematica.open", LOADED, Map.of()));
    }

    @Test
    void keybindAndKeyCategoriesPrefixesAreRecognized() {
        assertEquals("sodium", KeybindGroups.inferModGroup("minecraft", "main", "keybind.sodium.toggle", LOADED, Map.of()));
        assertEquals("minihud", KeybindGroups.inferModGroup("minecraft", "main", "keybinds.minihud.open", LOADED, Map.of()));
        assertEquals("minihud", KeybindGroups.inferModGroup("minecraft", "main", "key.categories.minihud", LOADED, Map.of()));
    }

    @Test
    void sharedFabricCategoryNamespaceFallsBackToOwningModHint() {
        assertEquals("litematica", KeybindGroups.inferModGroup("fabric", "main", "key.litematica.open", LOADED, Map.of()));
        assertEquals("minecraft", KeybindGroups.inferModGroup("fabric", "main", "key.unknownthing.open", LOADED, Map.of()));
    }
    @Test
    void vanillaAttributionDoesNotRegress() {
        assertEquals("minecraft", KeybindGroups.inferModGroup("minecraft", "movement", "key.moveForward", LOADED, Map.of()));
        assertEquals("minecraft", KeybindGroups.inferModGroup("minecraft", "gameplay", "key.jump", LOADED, Map.of()));
    }

    @Test
    void keyboardAndMouseWithSameNumericCodeDoNotCrossCollide() {
        String kb = "key.keyboard.3";
        String mouse = "key.mouse.3";
        List<CoexistenceFilter.Binding> bindings = List.of(
                new CoexistenceFilter.Binding("a", "modA", List.of(kb),
                        KeybindGroups.comboSignature(kb, List.of()), false, false, "modA"),
                new CoexistenceFilter.Binding("b", "modB", List.of(mouse),
                        KeybindGroups.comboSignature(mouse, List.of()), false, false, "modB"));
        List<CoexistenceFilter.Relationship> rels = CoexistenceFilter.relationships(bindings);
        assertTrue(rels.isEmpty(), "keyboard 3 and mouse button 3 must never collide: " + rels);
        CoexistenceFilter.Result res = CoexistenceFilter.apply(bindings, Set.of());
        assertEquals(CoexistenceFilter.Level.NONE, res.level("a"));
        assertEquals(CoexistenceFilter.Level.NONE, res.level("b"));
    }

    @Test
    void modifierOrderNormalizesEqualAndKVsCtrlKIsPotentialNotHard() {
        String ctrl = "key.keyboard.left.control";
        String shift = "key.keyboard.left.shift";
        String k = "key.keyboard.k";
        assertEquals(KeybindGroups.comboSignature(k, List.of(ctrl, shift)),
                KeybindGroups.comboSignature(k, List.of(shift, ctrl)));

        String bareSig = KeybindGroups.comboSignature(k, List.of());
        String ctrlSig = KeybindGroups.comboSignature(k, List.of(ctrl));
        List<CoexistenceFilter.Binding> bindings = List.of(
                new CoexistenceFilter.Binding("bare", "modA", List.of(k), bareSig, false, false, "modA"),
                new CoexistenceFilter.Binding("ctrl", "modB", List.of(k, ctrl), ctrlSig, false, false, "modB"));
        List<CoexistenceFilter.Relationship> rels = CoexistenceFilter.relationships(bindings);
        assertEquals(1, rels.size());
        assertEquals(CoexistenceFilter.Level.POTENTIAL, rels.get(0).level());
        assertNotEquals(CoexistenceFilter.Level.HARD, rels.get(0).level());
    }

    @Test
    void exactSameChordAcrossModsIsHard() {
        String k = "key.keyboard.k";
        String sig = KeybindGroups.comboSignature(k, List.of());
        List<CoexistenceFilter.Binding> bindings = List.of(
                new CoexistenceFilter.Binding("a", "modA", List.of(k), sig, false, false, "modA"),
                new CoexistenceFilter.Binding("b", "modB", List.of(k), sig, false, false, "modB"));
        assertEquals(CoexistenceFilter.Level.HARD, CoexistenceFilter.relationships(bindings).get(0).level());
    }

    @Test
    void atomicWriteReplacesExistingWithoutTmpResidue() throws Exception {
        Path target = tempDir.resolve("cfg.json");
        Files.writeString(target, "old-content");
        JsonFileLimits.writeStringAtomically(target, "{\"v\":171}");
        assertEquals("{\"v\":171}", Files.readString(target));
        assertFalse(Files.exists(tempDir.resolve("cfg.json.tmp")));
    }

    @Test
    void atomicWriteCreatesNewFileAndOverloadsSupplier() throws Exception {
        Path target = tempDir.resolve("sub").resolve("new.json");
        JsonFileLimits.writeStringAtomically(target, () -> "generated");
        assertEquals("generated", Files.readString(target));
        assertFalse(Files.exists(target.resolveSibling("new.json.tmp")));
    }

    @Test
    void serializerFailureLeavesOriginalBytesUntouchedAndNoTmp() throws Exception {
        Path target = tempDir.resolve("keep.json");
        byte[] original = "{\"keep\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(target, original);
        assertThrows(IllegalStateException.class, () ->
                JsonFileLimits.writeStringAtomically(target, () -> {
                    throw new IllegalStateException("simulated serialize failure");
                }));
        assertArrayEquals(original, Files.readAllBytes(target));
        assertFalse(Files.exists(tempDir.resolve("keep.json.tmp")));
    }

    @Test
    void normalizedModNameCacheStaysConsistent() {
        String a = SearchUtil.normalizeModName("Item-Scroller");
        assertEquals(a, SearchUtil.normalizeModName("Item-Scroller"));
        assertEquals(a, SearchUtil.normalizeModName("item scroller"));
    }
}

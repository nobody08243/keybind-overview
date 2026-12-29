package com.keybindoverview;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AmecsChordTest {
    private static final String ALT = "key.keyboard.left.alt";
    private static final String CTRL = "key.keyboard.left.control";

    private static CoexistenceFilter.Binding amecs(String id, String group, String primary,
                                                    String... modifiers) {
        List<String> keys = new java.util.ArrayList<>();
        keys.add(primary);
        keys.addAll(List.of(modifiers));
        return new CoexistenceFilter.Binding(id, group, keys,
                KeybindGroups.comboSignature(primary, List.of(modifiers)), true, true);
    }

    @Test
    void differentCompleteChordsAreNotConflicts() {
        var bindings = List.of(
                amecs("replay:position", "replaymod", "key.keyboard.i", ALT),
                amecs("litematica:info", "litematica", "key.keyboard.i"),
                amecs("other:controlI", "other", "key.keyboard.i", CTRL),
                amecs("replay:path", "replaymod", "key.keyboard.h", ALT));
        assertTrue(CoexistenceFilter.relationships(bindings).isEmpty());
        assertTrue(CoexistenceFilter.apply(bindings, Set.of()).levels().isEmpty());
    }

    @Test
    void identicalNormalizedChordsStillConflictAcrossMods() {
        var a = amecs("a", "one", "key.keyboard.i", ALT);
        var b = amecs("b", "two", "key.keyboard.i", ALT);
        var relationships = CoexistenceFilter.relationships(List.of(a, b));
        assertEquals(1, relationships.size());
        assertEquals(CoexistenceFilter.Level.HARD, relationships.get(0).level());
    }

    @Test
    void modifierOrderDoesNotChangeIdentity() {
        assertEquals(KeybindGroups.comboSignature("key.keyboard.i", List.of(ALT, CTRL)),
                KeybindGroups.comboSignature("key.keyboard.i", List.of(CTRL, ALT)));
        assertNotEquals(KeybindGroups.comboSignature("key.keyboard.i", List.of(ALT)),
                KeybindGroups.comboSignature("key.keyboard.i", List.of(CTRL)));
        assertNotEquals(KeybindGroups.comboSignature("key.keyboard.i", List.of(ALT)),
                KeybindGroups.comboSignature("key.keyboard.h", List.of(ALT)));
    }
}

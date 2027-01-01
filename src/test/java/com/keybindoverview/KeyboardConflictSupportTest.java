package com.keybindoverview;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class KeyboardConflictSupportTest {
    private static final KeyboardConflictSupport.Labels LABELS = new KeyboardConflictSupport.Labels(
            "\u00a7c! Hard conflict", "\u00a76? Potential conflict", "\u00a77~ Duplicate in mod",
            "Coexist / no conflict", "more");

    private static CoexistenceFilter.Binding bind(String id, String group, String key) {
        return new CoexistenceFilter.Binding(id, group, List.of(key), key, true);
    }

    @Test
    void hardPredicateMatchesHardOnly() {
        assertTrue(KeyboardConflictSupport.isHardConflict(CoexistenceFilter.Level.HARD));
        for (CoexistenceFilter.Level l : List.of(CoexistenceFilter.Level.NONE,
                CoexistenceFilter.Level.SOFT, CoexistenceFilter.Level.POTENTIAL)) {
            assertFalse(KeyboardConflictSupport.isHardConflict(l));
        }
    }

    @Test
    void confirmedCoexistenceRuleExemptsSharedHardPair() {
        var list = List.of(bind("a", "m1", "key.keyboard.k"), bind("b", "m2", "key.keyboard.k"));
        var raw = CoexistenceFilter.apply(list, Set.of());
        assertEquals(CoexistenceFilter.Level.HARD, raw.level("a"));
        assertTrue(KeyboardConflictSupport.isHardConflict(raw.level("b")));
        var pair = CoexistencePair.of("a", "b");
        var exempt = CoexistenceFilter.apply(list, Set.of(pair));
        assertEquals(CoexistenceFilter.Level.NONE, exempt.level("a"));
        assertFalse(KeyboardConflictSupport.isHardConflict(exempt.level("b")));
    }

    @Test
    void otherConfirmedRuleDoesNotMaskRealHardConflict() {
        var list = List.of(bind("a", "m1", "key.keyboard.k"), bind("b", "m2", "key.keyboard.k"));
        var r = CoexistenceFilter.apply(list, Set.of(CoexistencePair.of("x", "y")));
        assertTrue(KeyboardConflictSupport.isHardConflict(r.level("a")));
        assertTrue(KeyboardConflictSupport.isHardConflict(r.level("b")));
    }

    @Test
    void toLevelMapsEveryKeybindGroupLevel() {
        for (KeybindGroups.ConflictLevel l : KeybindGroups.ConflictLevel.values()) {
            assertEquals(l.name(), KeyboardConflictSupport.toLevel(l).name());
        }
    }

    @Test
    void tooltipListsCoexistingAndConflictingBindingsTogether() {
        List<KeyboardConflictSupport.Item> items = List.of(
                new KeyboardConflictSupport.Item("ModA", "Fly", "K", CoexistenceFilter.Level.NONE),
                new KeyboardConflictSupport.Item("ModB", "Camera", "K", CoexistenceFilter.Level.NONE),
                new KeyboardConflictSupport.Item("ModC", "Chat", "Ctrl+K", CoexistenceFilter.Level.POTENTIAL));
        String body = KeyboardConflictSupport.buildBody(items, LABELS, 16);
        assertEquals(3, body.split("\n").length);
        assertTrue(body.contains("[Coexist / no conflict] [ModA] Fly : K"));
        assertTrue(body.contains("[Coexist / no conflict] [ModB] Camera : K"));
        assertTrue(body.contains("[? Potential conflict] [ModC] Chat : Ctrl+K"));
    }

    @Test
    void tooltipTagsHardAndSoftWithoutSectionSigns() {
        List<KeyboardConflictSupport.Item> items = List.of(
                new KeyboardConflictSupport.Item("M1", "Use", "M", CoexistenceFilter.Level.HARD),
                new KeyboardConflictSupport.Item("M1", "Dup", "M", CoexistenceFilter.Level.SOFT));
        String body = KeyboardConflictSupport.buildBody(items, LABELS, 16);
        assertFalse(body.contains("\u00a7"));
        assertTrue(body.contains("[! Hard conflict] [M1] Use : M"));
        assertTrue(body.contains("[~ Duplicate in mod] [M1] Dup : M"));
    }

    @Test
    void singleUnsharedNoneItemHasNoCoexistTag() {
        String body = KeyboardConflictSupport.buildBody(List.of(
                new KeyboardConflictSupport.Item("M", "Solo", "P", CoexistenceFilter.Level.NONE)), LABELS, 16);
        assertFalse(body.contains("Coexist / no conflict"));
        assertTrue(body.contains("[M] Solo : P"));
    }

    @Test
    void overflowReportsExactRemainingCount() {
        List<KeyboardConflictSupport.Item> many = new ArrayList<>();
        for (int i = 0; i < 18; i++) {
            many.add(new KeyboardConflictSupport.Item("M", "B" + i, "K", CoexistenceFilter.Level.HARD));
        }
        String body = KeyboardConflictSupport.buildBody(many, LABELS, 16);
        String[] lines = body.split("\n");
        assertEquals(17, lines.length);
        assertEquals("+2 more", lines[16]);
        assertEquals("", KeyboardConflictSupport.buildBody(List.of(), LABELS, 16));
    }
}
package com.keybindoverview;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CoexistenceFilterTest {
    private static CoexistenceFilter.Binding bind(String id, String group, String key) {
        return new CoexistenceFilter.Binding(id, group, List.of(key), key, true);
    }

    @Test
    void filteringOffKeepsOriginalConflictDisplay() {
        var bindings = List.of(bind("litematica:easy", "litematica", "key.mouse.2"),
                bind("vanilla:key.use", "minecraft", "key.mouse.2"));
        var result = CoexistenceFilter.apply(bindings, Set.of());
        assertEquals(CoexistenceFilter.Level.HARD, result.level("litematica:easy"));
        assertEquals(CoexistenceFilter.Level.HARD, result.level("vanilla:key.use"));
        assertTrue(result.hidden().isEmpty());
    }

    @Test
    void verifiedLitematicaUsePairHidesOnlyWhenConfirmed() {
        var bindings = List.of(bind("litematica:easy", "litematica", "key.mouse.2"),
                bind("vanilla:key.use", "minecraft", "key.mouse.2"));
        var pair = CoexistencePair.of("vanilla:key.use", "litematica:easy");
        var result = CoexistenceFilter.apply(bindings, Set.of(pair));
        assertEquals(CoexistenceFilter.Level.NONE, result.level("litematica:easy"));
        assertEquals(CoexistenceFilter.Level.NONE, result.level("vanilla:key.use"));
        assertEquals(1, result.hidden().size());
        assertEquals(pair, result.hidden().get(0).pair());
    }

    @Test
    void unknownPairAlwaysStaysVisible() {
        var bindings = List.of(bind("a", "one", "key.keyboard.x"), bind("b", "two", "key.keyboard.x"));
        var result = CoexistenceFilter.apply(bindings, Set.of(CoexistencePair.of("other", "unknown")));
        assertEquals(CoexistenceFilter.Level.HARD, result.level("a"));
        assertEquals(CoexistenceFilter.Level.HARD, result.level("b"));
        assertTrue(result.hidden().isEmpty());
    }

    @Test
    void threeWayDuplicateFiltersPairNotWholeGroup() {
        var bindings = List.of(bind("a", "one", "key.keyboard.x"), bind("b", "two", "key.keyboard.x"),
                bind("c", "three", "key.keyboard.x"));
        var result = CoexistenceFilter.apply(bindings, Set.of(CoexistencePair.of("a", "b")));
        assertEquals(1, result.hidden().size());
        assertEquals(CoexistenceFilter.Level.HARD, result.level("a"));
        assertEquals(CoexistenceFilter.Level.HARD, result.level("b"));
        assertEquals(CoexistenceFilter.Level.HARD, result.level("c"));
    }

    @Test
    void threeWayAllowanceDoesNotHideFourthOutsideFunctionConflicts() {
        var bindings = List.of(bind("a", "one", "key.keyboard.x"), bind("b", "two", "key.keyboard.x"),
                bind("c", "three", "key.keyboard.x"), bind("d", "four", "key.keyboard.x"));
        var allowed = Set.of(CoexistencePair.of("a", "b"), CoexistencePair.of("a", "c"),
                CoexistencePair.of("b", "c"));
        var result = CoexistenceFilter.apply(bindings, allowed);
        assertEquals(3, result.hidden().size());
        for (String id : List.of("a", "b", "c", "d")) {
            assertEquals(CoexistenceFilter.Level.HARD, result.level(id), id);
        }
    }

    @Test
    void originalSoftPotentialAndModifierRulesRemain() {
        String ctrl = "key.keyboard.left.control";
        var bindings = List.of(
                new CoexistenceFilter.Binding("a", "one", List.of(ctrl, "key.keyboard.x"), ctrl + "+key.keyboard.x", false),
                new CoexistenceFilter.Binding("b", "two", List.of(ctrl, "key.keyboard.y"), ctrl + "+key.keyboard.y", false),
                new CoexistenceFilter.Binding("c", "one", List.of("key.keyboard.z"), "key.keyboard.z", true),
                new CoexistenceFilter.Binding("d", "one", List.of("key.keyboard.z"), "key.keyboard.z", true));
        var relationships = CoexistenceFilter.relationships(bindings);
        assertFalse(relationships.stream().anyMatch(r -> r.pair().contains("a") && r.pair().contains("b")));
        assertEquals(CoexistenceFilter.Level.SOFT, relationships.stream()
                .filter(r -> r.pair().contains("c") && r.pair().contains("d")).findFirst().orElseThrow().level());
        var shared = List.of(bind("v", "minecraft", "key.keyboard.x"),
                new CoexistenceFilter.Binding("m", "mod", List.of(ctrl, "key.keyboard.x"), ctrl + "+key.keyboard.x", false));
        assertEquals(CoexistenceFilter.Level.POTENTIAL, CoexistenceFilter.relationships(shared).get(0).level());
    }
}

package com.keybindoverview;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class CoexistenceCatalogsTest {
    private static final String VALID = """
            {"schemaVersion":2,"id":"shared","name":"Shared","author":"作者",
             "description":"demo","enabled":true,"groups":[
             {"id":"place","name":"Placement","description":"tested schema only","functions":[
              {"modId":" ModA ","keybindingId":"a"},
              {"modId":"modb","keybindingId":"b"},
              {"modId":"moda","keybindingId":"a"},
              {"modId":"modc","keybindingId":"c"}]},
             {"id":"short","functions":[{"modId":"moda","keybindingId":"a"}]}]}
            """;

    @Test void parsesNormalizesDeduplicatesAndExpandsEveryFunctionPairRegardlessOfKeys() throws Exception {
        var catalog = CoexistenceCatalogs.parse(VALID);
        assertEquals(3, catalog.groups().get(0).functions().size());
        assertEquals("moda", catalog.groups().get(0).functions().get(0).modId());
        var bindings = List.of(binding("a", "moda", "key.keyboard.x"),
                binding("b", "modb", "key.keyboard.y"), binding("c", "modc", "key.keyboard.z"),
                binding("outside", "other", "key.keyboard.x"));
        var pairs = CoexistenceCatalogs.activePairs(List.of(catalog), bindings);
        assertEquals(Set.of(CoexistencePair.of("a", "b"), CoexistencePair.of("a", "c"),
                CoexistencePair.of("b", "c")), pairs);
        assertFalse(pairs.stream().anyMatch(p -> p.contains("outside")));
    }

    @Test void sameModFunctionsCanBeExplicitlyGroupedButWholeModIsNotIgnored() throws Exception {
        var group = new CoexistenceCatalogs.Group("same", "Same", "", List.of(ref("moda", "a"), ref("moda", "a2")));
        var catalog = new CoexistenceCatalogs.Catalog("same", "Same", "", "", true, List.of(group));
        var pairs = CoexistenceCatalogs.activePairs(List.of(catalog), List.of(
                binding("a", "moda", "key.keyboard.x"), binding("a2", "moda", "key.keyboard.x"),
                binding("other", "moda", "key.keyboard.x")));
        assertEquals(Set.of(CoexistencePair.of("a", "a2")), pairs);
    }

    @Test void missingFunctionsRetainIdentityButDoNotMatchUntilInstalled() throws Exception {
        var catalog = CoexistenceCatalogs.parse(VALID);
        var onlyA = List.of(binding("a", "moda", "key.keyboard.x"));
        assertTrue(CoexistenceCatalogs.activePairs(List.of(catalog), onlyA).isEmpty());
        String json = CoexistenceCatalogs.write(catalog);
        assertTrue(json.contains("keybindingId"));
        assertEquals(catalog, CoexistenceCatalogs.parse(json));
        assertEquals(3, CoexistenceCatalogs.activePairs(List.of(CoexistenceCatalogs.parse(json)),
                List.of(binding("a", "moda", "x"), binding("b", "modb", "y"),
                        binding("c", "modc", "z"))).size());
    }

    @Test void disabledCatalogAndGroupsBelowTwoFunctionsHaveNoEffect() throws Exception {
        var catalog = CoexistenceCatalogs.parse(VALID).enabled(false);
        var bindings = List.of(binding("a", "moda", "x"), binding("b", "modb", "x"));
        assertTrue(CoexistenceCatalogs.activePairs(List.of(catalog), bindings).isEmpty());
        var one = new CoexistenceCatalogs.Catalog("one", "One", "", "", true,
                List.of(new CoexistenceCatalogs.Group("g", "G", "", List.of(ref("moda", "a")))));
        assertTrue(CoexistenceCatalogs.activePairs(List.of(one), bindings).isEmpty());
    }

    @Test void readableUtf8RoundTripRetainsMetadataAndDisabledState() throws Exception {
        var before = CoexistenceCatalogs.parse(VALID).enabled(false);
        String json = CoexistenceCatalogs.write(before);
        assertTrue(json.contains("\n  \"groups\""));
        var after = CoexistenceCatalogs.parse(json);
        assertEquals(before, after);
        assertEquals("作者", after.author());
        assertFalse(after.enabled());
    }

    @Test void legacyV1IsRejectedAndMigrationCreatesOnlyDisabledEmptyCopy() throws Exception {
        String legacy = """
                {"schemaVersion":1,"id":"old","name":"Old mods","enabled":true,
                 "groups":[{"id":"g","mods":["litematica","minecraft"]}]}
                """;
        var error = assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(legacy));
        assertTrue(error.getMessage().startsWith("legacy-v1:"));
        var migrated = CoexistenceCatalogs.legacyTemplate(legacy, "fallback");
        assertEquals("old-v2", migrated.id());
        assertFalse(migrated.enabled());
        assertTrue(migrated.groups().isEmpty());
        assertTrue(legacy.contains("\"mods\""));
    }

    @Test void mergeKeepsLegacyUserPairsAndFunctionCatalogPairs() {
        var legacy = CoexistencePair.of("old", "binding");
        var added = CoexistencePair.of("new", "binding");
        assertEquals(Set.of(legacy, added), CoexistenceCatalogs.mergePairs(List.of(legacy), List.of(added)));
    }

    @Test void malformedUnknownFieldsAndFutureVersionsAreRejected() {
        assertThrows(CoexistenceCatalogs.SchemaException.class, () -> CoexistenceCatalogs.parse("{broken"));
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"enabled\":true", "\"mystery\":true,\"enabled\":true")));
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"schemaVersion\":2", "\"schemaVersion\":3")));
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"functions\"", "\"mods\"")));
    }

    @Test void schemaVersionMustBeAnActualInteger() {
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"schemaVersion\":2", "\"schemaVersion\":2.5")));
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"schemaVersion\":2", "\"schemaVersion\":\"2\"")));
    }

    @Test void missingFieldsInvalidIdsAndDuplicateGroupsAreRejected() {
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"enabled\":true,", "")));
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"modId\":\" ModA \"", "\"modId\":\"bad id\"")));
        String duplicate = VALID.replace("\"id\":\"short\"", "\"id\":\"place\"");
        assertThrows(CoexistenceCatalogs.SchemaException.class, () -> CoexistenceCatalogs.parse(duplicate));
    }

    @Test void stableFileNameRejectsTraversal() {
        assertEquals("shared.json", CoexistenceCatalogs.safeFileName(" Shared "));
        assertThrows(IllegalArgumentException.class, () -> CoexistenceCatalogs.safeFileName("../escape"));
        assertThrows(IllegalArgumentException.class, () -> CoexistenceCatalogs.safeFileName("a/b"));
    }

    static CoexistenceCatalogs.FunctionRef ref(String mod, String id) {
        return new CoexistenceCatalogs.FunctionRef(mod, id);
    }

    static CoexistenceFilter.Binding binding(String id, String mod, String key) {
        return new CoexistenceFilter.Binding(id, mod, List.of(key), key, false, false, mod);
    }
}

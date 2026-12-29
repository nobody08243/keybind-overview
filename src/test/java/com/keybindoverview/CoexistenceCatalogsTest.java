package com.keybindoverview;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class CoexistenceCatalogsTest {
    private static final String VALID = """
            {"schemaVersion":1,"id":"shared","name":"Shared","author":"作者",
             "description":"demo","enabled":true,"groups":[
             {"id":"place","name":"Placement","description":"tested schema only",
              "mods":[" ModA ","modb","moda","","modc"]},
             {"id":"short","mods":["moda"]}]}
            """;

    @Test void parsesNormalizesDeduplicatesAndExpandsEveryCrossModPair() throws Exception {
        var catalog = CoexistenceCatalogs.parse(VALID);
        assertEquals(List.of("moda", "modb", "modc"), catalog.groups().get(0).mods());
        assertEquals(2, catalog.groups().size());
        var bindings = List.of(binding("a", "moda"), binding("b", "modb"), binding("c", "modc"),
                binding("a2", "moda"), binding("outside", "other"));
        var pairs = CoexistenceCatalogs.activePairs(List.of(catalog), bindings);
        assertEquals(5, pairs.size());
        assertTrue(pairs.contains(CoexistencePair.of("a", "b")));
        assertTrue(pairs.contains(CoexistencePair.of("a", "c")));
        assertTrue(pairs.contains(CoexistencePair.of("b", "c")));
        assertTrue(pairs.contains(CoexistencePair.of("a2", "b")));
        assertTrue(pairs.contains(CoexistencePair.of("a2", "c")));
        assertFalse(pairs.contains(CoexistencePair.of("a", "a2")));
    }

    @Test void disabledCatalogAndGroupsBelowTwoModsHaveNoEffect() throws Exception {
        var catalog = CoexistenceCatalogs.parse(VALID).enabled(false);
        var bindings = List.of(binding("a", "moda"), binding("b", "modb"));
        assertTrue(CoexistenceCatalogs.activePairs(List.of(catalog), bindings).isEmpty());
        var one = new CoexistenceCatalogs.Catalog("one", "One", "", "", true,
                List.of(new CoexistenceCatalogs.Group("g", "G", "", List.of("moda"))));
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

    @Test void mergeKeepsLegacyPairsAndCatalogPairs() {
        var legacy = CoexistencePair.of("old", "binding");
        var added = CoexistencePair.of("new", "binding");
        assertEquals(Set.of(legacy, added), CoexistenceCatalogs.mergePairs(List.of(legacy), List.of(added)));
    }

    @Test void malformedUnknownFieldsAndFutureVersionsAreRejected() {
        assertThrows(CoexistenceCatalogs.SchemaException.class, () -> CoexistenceCatalogs.parse("{broken"));
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"enabled\":true", "\"mystery\":true,\"enabled\":true")));
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"schemaVersion\":1", "\"schemaVersion\":2")));
    }

    @Test void schemaVersionMustBeAnActualInteger() {
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"schemaVersion\":1", "\"schemaVersion\":1.5")));
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"schemaVersion\":1", "\"schemaVersion\":\"1\"")));
    }

    @Test void missingFieldsInvalidIdsAndDuplicateGroupsAreRejected() {
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("\"enabled\":true,", "")));
        assertThrows(CoexistenceCatalogs.SchemaException.class,
                () -> CoexistenceCatalogs.parse(VALID.replace("[\" ModA \"", "[\"bad id\"")));
        String duplicate = VALID.replace("\"id\":\"short\"", "\"id\":\"place\"");
        assertThrows(CoexistenceCatalogs.SchemaException.class, () -> CoexistenceCatalogs.parse(duplicate));
    }

    @Test void stableFileNameRejectsTraversal() {
        assertEquals("shared.json", CoexistenceCatalogs.safeFileName(" Shared "));
        assertThrows(IllegalArgumentException.class, () -> CoexistenceCatalogs.safeFileName("../escape"));
        assertThrows(IllegalArgumentException.class, () -> CoexistenceCatalogs.safeFileName("a/b"));
    }

    private static CoexistenceFilter.Binding binding(String id, String mod) {
        return new CoexistenceFilter.Binding(id, mod, List.of("key.keyboard.e"), "key.keyboard.e", false);
    }
}

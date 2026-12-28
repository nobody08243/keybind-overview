package com.keybindoverview;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CoexistenceRulesTest {
    private static final String BUILT_INS = """
            {"schemaVersion":1,"rules":[{
              "id":"builtin:test","firstId":"a","secondId":"b",
              "category":"test","reasonKey":"reason.test","contextKey":"context.test",
              "sourceVersion":"1.0","evidence":[{
                "repository":"owner/repo","commit":"abc123","file":"Hotkeys.java",
                "method":"onKey","line":42}]
            }]}
            """;

    private CoexistenceRules.State state() throws Exception {
        var builtIns = CoexistenceRules.readBuiltIns(new ByteArrayInputStream(
                BUILT_INS.getBytes(StandardCharsets.UTF_8)));
        return new CoexistenceRules.State(false, builtIns);
    }

    @Test
    void builtInEvidenceAndCanonicalPairSurvive() throws Exception {
        CoexistenceRules.State state = state();
        assertEquals(1, state.confirmedPairs().size());
        CoexistenceRule rule = state.allRules().get(0).builtIn();
        assertNotNull(rule);
        assertEquals(CoexistencePair.of("b", "a"), rule.pair());
        assertEquals("abc123", rule.evidence().get(0).commit());
        assertEquals("reason.test", rule.reasonKey());
    }

    @Test
    void userMarkPersistsAndRestoresAfterReload() throws Exception {
        CoexistenceRules.State state = state();
        state.smartFilterEnabled(true);
        state.mark("x", "y");
        String saved = CoexistenceRules.writeUser(state);
        var loaded = CoexistenceRules.readUser(saved, state.builtIns(), false).state();
        assertTrue(loaded.smartFilterEnabled());
        assertTrue(loaded.confirmedPairs().contains(CoexistencePair.of("y", "x")));
        loaded.disable(CoexistencePair.of("x", "y"));
        assertFalse(loaded.confirmedPairs().contains(CoexistencePair.of("x", "y")));
        loaded.restore(CoexistencePair.of("x", "y"));
        assertTrue(loaded.confirmedPairs().contains(CoexistencePair.of("x", "y")));
        loaded.deleteUser(CoexistencePair.of("x", "y"));
        assertFalse(loaded.confirmedPairs().contains(CoexistencePair.of("x", "y")));
    }

    @Test
    void builtInDisableResetAndSymmetricUserOverrideWork() throws Exception {
        CoexistenceRules.State state = state();
        state.disable(CoexistencePair.of("b", "a"));
        assertTrue(state.confirmedPairs().isEmpty());
        String saved = CoexistenceRules.writeUser(state);
        var loaded = CoexistenceRules.readUser(saved, state.builtIns(), false).state();
        assertTrue(loaded.confirmedPairs().isEmpty());
        // Marking the same pair removes the built-in override instead of duplicating it.
        loaded.mark("b", "a");
        assertTrue(loaded.confirmedPairs().contains(CoexistencePair.of("a", "b")));
        assertFalse(loaded.allRules().stream().anyMatch(v -> v.builtIn() != null && !v.active()));
        loaded.resetRules();
        assertTrue(loaded.confirmedPairs().contains(CoexistencePair.of("a", "b")));
    }

    @Test
    void strictImportExportAndDefaultsRoundTrip() throws Exception {
        CoexistenceRules.State state = state();
        state.smartFilterEnabled(true);
        state.mark("x", "y");
        String exported = CoexistenceRules.writeUser(state);
        var imported = CoexistenceRules.readUser(exported, state.builtIns(), true).state();
        assertEquals(2, imported.confirmedPairs().size());
        assertTrue(imported.smartFilterEnabled());
    }

    @Test
    void malformedJsonAndBadTypesAreRejectedWithoutThrowingOutOfParser() {
        var parse = assertThrows(CoexistenceRules.SchemaException.class,
                () -> CoexistenceRules.readUser("{bad", List.of(), true));
        assertEquals("parse", parse.code());
        var version = assertThrows(CoexistenceRules.SchemaException.class,
                () -> CoexistenceRules.readUser("{\"schemaVersion\":999}", List.of(), true));
        assertEquals("version", version.code());
        var type = assertThrows(CoexistenceRules.SchemaException.class,
                () -> CoexistenceRules.readUser("{\"schemaVersion\":1,\"userRules\":[{}]}",
                        List.of(), true));
        assertEquals("type", type.code());
    }

    @Test
    void strictImportRejectsUnsupportedMetadata() {
        String json = CoexistenceRules.writeUser(stateUnchecked()) + "";
        String changed = json.replace("\"schemaVersion\": 1", "\"schemaVersion\": 1, \"mystery\": true");
        var error = assertThrows(CoexistenceRules.SchemaException.class,
                () -> CoexistenceRules.readUser(changed, List.of(), true));
        assertEquals("type", error.code());
    }

    @Test
    void deletingBuiltInPersistsDisableAndDeletingUserRemovesOnlyThatRule() throws Exception {
        CoexistenceRules.State state = state();
        state.mark("x", "y");
        assertTrue(state.deleteRule(CoexistencePair.of("b", "a")));
        assertFalse(state.isConfirmed(CoexistencePair.of("a", "b")));
        assertTrue(state.isConfirmed(CoexistencePair.of("x", "y")));
        var loaded = CoexistenceRules.readUser(CoexistenceRules.writeUser(state),
                state.builtIns(), false).state();
        assertFalse(loaded.isConfirmed(CoexistencePair.of("a", "b")));
        assertTrue(loaded.deleteRule(CoexistencePair.of("y", "x")));
        assertTrue(loaded.userRules().isEmpty());
        loaded.restore(CoexistencePair.of("a", "b"));
        assertTrue(loaded.isConfirmed(CoexistencePair.of("a", "b")));
        loaded.resetRules();
        assertEquals(1, loaded.allRules().size());
        assertTrue(loaded.allRules().get(0).active());
    }

    private CoexistenceRules.State stateUnchecked() {
        try { return state(); } catch (Exception e) { throw new RuntimeException(e); }
    }
}

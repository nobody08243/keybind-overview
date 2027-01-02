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
    void differentCompleteChordsWithModifiersAreNotConflicts() {
        var bindings = List.of(
                amecs("replay:position", "replaymod", "key.keyboard.i", ALT),
                amecs("other:controlI", "other", "key.keyboard.i", CTRL),
                amecs("replay:path", "replaymod", "key.keyboard.h", ALT));
        assertTrue(CoexistenceFilter.relationships(bindings).isEmpty());
        assertTrue(CoexistenceFilter.apply(bindings, Set.of()).levels().isEmpty());
    }

    @Test
    void bareKeyVsModifiedChordReportsPotentialEvenWhenFlaggedModifierAware() {
        // Bug 1 fix: bare E/I must NOT be silently exempted against Shift+E / Alt+I.
        var bareVanilla = amecs("vanilla:bareI", "minecraft", "key.keyboard.i");
        var altVanilla = amecs("replay:position", "replaymod", "key.keyboard.i", ALT);
        var relsVanilla = CoexistenceFilter.relationships(List.of(bareVanilla, altVanilla));
        assertEquals(1, relsVanilla.size());
        assertEquals(CoexistenceFilter.Level.POTENTIAL, relsVanilla.get(0).level());

        // Must match the severity when the modified binding comes from MaLiLib (modifierAware = false).
        var malilibAlt = new CoexistenceFilter.Binding("malilib:altI", "litematica",
                List.of("key.keyboard.i", ALT),
                KeybindGroups.comboSignature("key.keyboard.i", List.of(ALT)), false, false);
        var relsMalilib = CoexistenceFilter.relationships(List.of(bareVanilla, malilibAlt));
        assertEquals(1, relsMalilib.size());
        assertEquals(relsVanilla.get(0).level(), relsMalilib.get(0).level());

        // Same-key bare Amecs bindings remain HARD across different mods.
        var bareOther = amecs("other:bareI", "other", "key.keyboard.i");
        var relsBare = CoexistenceFilter.relationships(List.of(bareVanilla, bareOther));
        assertEquals(1, relsBare.size());
        assertEquals(CoexistenceFilter.Level.HARD, relsBare.get(0).level());
    }

    @Test
    void amecsAtomicRollbackRevertsPartialWritesOnSetterFailure() {
        class FakeAccess implements AmecsCompat.ModifierAccess {
            boolean ctrl = true, alt = false, shift = true;
            boolean failOnAlt = false;
            boolean failRollbackCtrl = false;
            @Override public boolean getControl() { return ctrl; }
            @Override public boolean getAlt() { return alt; }
            @Override public boolean getShift() { return shift; }
            @Override public void setControl(boolean value) {
                if (failRollbackCtrl && value == true && ctrl == false) {
                    throw new RuntimeException("rollback boom");
                }
                ctrl = value;
            }
            @Override public void setAlt(boolean value) {
                if (failOnAlt) throw new RuntimeException("setAlt boom");
                alt = value;
            }
            @Override public void setShift(boolean value) { shift = value; }
        }

        FakeAccess ok = new FakeAccess();
        AmecsCompat.RestoreOutcome good = AmecsCompat.applyFlagsAtomically(ok, false, true, false);
        assertTrue(good.ok());
        assertFalse(ok.ctrl);
        assertTrue(ok.alt);
        assertFalse(ok.shift);

        FakeAccess partial = new FakeAccess();
        partial.failOnAlt = true;
        AmecsCompat.RestoreOutcome rolled = AmecsCompat.applyFlagsAtomically(partial, false, true, false);
        assertFalse(rolled.ok());
        assertTrue(rolled.rolledBack());
        assertFalse(rolled.rollbackIncomplete());
        assertTrue(partial.ctrl, "control must be rolled back to true");
        assertFalse(partial.alt);
        assertTrue(partial.shift);

        FakeAccess brokenRollback = new FakeAccess();
        brokenRollback.failOnAlt = true;
        brokenRollback.failRollbackCtrl = true;
        AmecsCompat.RestoreOutcome incomplete = AmecsCompat.applyFlagsAtomically(brokenRollback, false, true, false);
        assertFalse(incomplete.ok());
        assertTrue(incomplete.rollbackIncomplete());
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

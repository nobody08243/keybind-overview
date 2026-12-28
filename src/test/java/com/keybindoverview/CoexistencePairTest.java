package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoexistencePairTest {
    @Test
    void pairIsSymmetricAndCanonical() {
        CoexistencePair a = CoexistencePair.of("vanilla:key.use", "mod:hotkey");
        CoexistencePair b = CoexistencePair.of("mod:hotkey", "vanilla:key.use");
        assertEquals(a, b);
        assertEquals("mod:hotkey", a.firstId());
        assertEquals("vanilla:key.use", a.secondId());
        assertEquals(a, CoexistencePair.parse(a.key()));
        assertTrue(a.contains("mod:hotkey"));
        assertFalse(a.contains("mod:other"));
    }

    @Test
    void pairRejectsEmptyAndSelfRelationships() {
        assertThrows(IllegalArgumentException.class, () -> CoexistencePair.of("", "a"));
        assertThrows(IllegalArgumentException.class, () -> CoexistencePair.of("a", "a"));
        assertNull(CoexistencePair.safe(null, "a"));
        assertThrows(IllegalArgumentException.class, () -> CoexistencePair.parse("not-a-pair"));
    }
}

package com.keybindoverview;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SessionStateTest {
    @BeforeEach
    @AfterEach
    void clearLocks() {
        SessionState.retainKeyboardGroupLocks(Set.of());
    }

    @Test
    void rightLockTogglesEachGroupIndependently() {
        assertTrue(SessionState.toggleKeyboardGroupLock("mod:a"));
        assertTrue(SessionState.toggleKeyboardGroupLock("mod:b"));
        assertEquals(Set.of("mod:a", "mod:b"), SessionState.keyboardGroupLocks());

        assertFalse(SessionState.toggleKeyboardGroupLock("mod:a"));
        assertFalse(SessionState.isKeyboardGroupLocked("mod:a"));
        assertTrue(SessionState.isKeyboardGroupLocked("mod:b"));
    }

    @Test
    void invalidKeysDoNotCreateLocksAndStaleOnesCanBeRetained() {
        assertFalse(SessionState.toggleKeyboardGroupLock(null));
        assertFalse(SessionState.toggleKeyboardGroupLock(" "));
        SessionState.toggleKeyboardGroupLock("mod:a");
        SessionState.toggleKeyboardGroupLock("mod:b");
        SessionState.retainKeyboardGroupLocks(Set.of("mod:b"));
        assertEquals(Set.of("mod:b"), SessionState.keyboardGroupLocks());
    }
}

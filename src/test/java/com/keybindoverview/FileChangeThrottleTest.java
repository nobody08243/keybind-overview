package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FileChangeThrottleTest {
    @Test
    void gatesChecksToConfiguredIntervalAndHandlesRollback() {
        FileChangeThrottle t = new FileChangeThrottle(750L);
        assertTrue(t.shouldCheck(1000L));
        assertFalse(t.shouldCheck(1200L));
        assertFalse(t.shouldCheck(1749L));
        assertTrue(t.shouldCheck(1750L));
        assertTrue(t.shouldCheck(500L), "clock rollback must safely re-arm check window");
    }

    @Test
    void detectsSignatureChangesWithoutFalsePositives() {
        FileChangeThrottle t = new FileChangeThrottle(500L);
        t.sync(true, 100L, 200L, 1000L);
        assertFalse(t.updateSignature(true, 100L, 200L));
        assertTrue(t.updateSignature(true, 101L, 200L));
        assertFalse(t.updateSignature(true, 101L, 200L));
        assertTrue(t.updateSignature(true, 101L, 250L));
        assertTrue(t.updateSignature(false, Long.MIN_VALUE, -1L));
        assertFalse(t.updateSignature(false, Long.MIN_VALUE, -1L));
    }

    @Test
    void firstObservedSignatureDoesNotTriggerSpuriousReload() {
        FileChangeThrottle t = new FileChangeThrottle(500L);
        assertFalse(t.updateSignature(true, 10L, 20L));
        assertTrue(t.updateSignature(true, 11L, 20L));
        t.reset();
        assertFalse(t.updateSignature(true, 11L, 20L));
    }
}

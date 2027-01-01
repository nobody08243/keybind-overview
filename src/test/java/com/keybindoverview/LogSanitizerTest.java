package com.keybindoverview;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class LogSanitizerTest {
    @Test
    void stripsWindowsMacAndLinuxUserHomePaths() {
        String win = LogSanitizer.sanitizeMessage("Failed opening C:\\Users\\Alice\\.minecraft\\config\\foo.json");
        assertFalse(win.contains("Alice"));
        assertFalse(win.contains("C:\\Users"));
        assertTrue(win.contains("<user>"));

        String mac = LogSanitizer.sanitizeMessage("Denied /Users/bob/Library/Application Support/mc/a.json");
        assertFalse(mac.contains("bob"));
        assertTrue(mac.contains("<user>"));

        String linux = LogSanitizer.sanitizeMessage("Missing /home/charlie/.local/share/mc/cfg.json");
        assertFalse(linux.contains("charlie"));
        assertTrue(linux.contains("<user>"));
    }

    @Test
    void stripsAbsoluteNonUserPathsAndControlCharacters() {
        String msg = LogSanitizer.sanitizeMessage("Bad\r\npath\tD:\\Games\\MC\\config.json");
        assertFalse(msg.contains("\n"));
        assertFalse(msg.contains("\r"));
        assertFalse(msg.contains("D:\\Games"));
        assertTrue(msg.contains("<path>"));
    }

    @Test
    void describeIncludesSimpleClassNameAndSanitizedMessageOnly() {
        IOException ex = new IOException("C:\\Users\\Secret\\config\\keybindoverview.json denied");
        String desc = LogSanitizer.describe(ex);
        assertTrue(desc.startsWith("IOException: "));
        assertFalse(desc.contains("Secret"));
        assertFalse(desc.contains("\n"));
        assertEquals("unknown", LogSanitizer.describe(null));
    }

    @Test
    void truncatesExcessivelyLongMessages() {
        String longMsg = "x".repeat(400);
        String out = LogSanitizer.sanitizeMessage(longMsg);
        assertTrue(out.length() <= 163);
        assertTrue(out.endsWith("..."));
    }
}

package com.keybindoverview;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Pure JVM tests for LPCTools JSON hotkey extraction and atomic field patching. */
class LpctoolsCompatTest {

    private static final String SAMPLE_CONFIG = """
            {
              "configOpenGui": {
                "keys": "Z,C",
                "settings": {
                  "activate_on": "press"
                }
              },
              "tools": {
                "autoMine": {
                  "hotkey": {
                    "keys": "LEFT_CONTROL,Y"
                  },
                  "enabled": true
                },
                "emptyKey": {
                  "keys": ""
                }
              },
              "unrelated": "hello"
            }
            """;

    @Test
    void extractsHotkeyNodesWithStableDotPaths() {
        List<LpctoolsCompat.JsonHotkeyNode> nodes = LpctoolsCompat.extractHotkeyNodes(SAMPLE_CONFIG);
        assertEquals(3, nodes.size());
        assertEquals("configOpenGui", nodes.get(0).dotPath());
        assertEquals("Z,C", nodes.get(0).keysValue());
        assertEquals("tools.autoMine.hotkey", nodes.get(1).dotPath());
        assertEquals("hotkey", nodes.get(1).leafName());
        assertEquals("LEFT_CONTROL,Y", nodes.get(1).keysValue());
        assertEquals("tools.emptyKey", nodes.get(2).dotPath());
        assertEquals("", nodes.get(2).keysValue());
    }

    @Test
    void readsAndPatchesOnlyTargetKeysFieldWithoutClobberingSiblings() {
        assertEquals("LEFT_CONTROL,Y", LpctoolsCompat.readKeysAtPath(SAMPLE_CONFIG, "tools.autoMine.hotkey"));
        String patched = LpctoolsCompat.updateKeysInJson(SAMPLE_CONFIG, "tools.autoMine.hotkey", "LEFT_ALT,K");
        assertNotNull(patched);
        assertEquals("LEFT_ALT,K", LpctoolsCompat.readKeysAtPath(patched, "tools.autoMine.hotkey"));
        assertEquals("Z,C", LpctoolsCompat.readKeysAtPath(patched, "configOpenGui"));
        assertTrue(patched.contains("\"activate_on\": \"press\""));
        assertTrue(patched.contains("\"enabled\": true"));
        assertTrue(patched.contains("\"unrelated\": \"hello\""));
        assertNull(LpctoolsCompat.updateKeysInJson(SAMPLE_CONFIG, "tools.missing.hotkey", "K"));
    }

    @Test
    void normalizesKeyOrderAndFormatsFallbackNames() {
        assertEquals("LEFT_CONTROL,Y", LpctoolsCompat.normalizeKeysValue("y, left_control "));
        assertEquals("", LpctoolsCompat.normalizeKeysValue("none, UNKNOWN"));
        assertEquals("Config Open Gui", LpctoolsCompat.prettyConfigName("configOpenGui"));
        assertEquals("Auto mine", LpctoolsCompat.prettyConfigName("auto_mine"));
    }
}

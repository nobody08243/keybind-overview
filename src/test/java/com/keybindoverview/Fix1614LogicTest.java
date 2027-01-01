package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class Fix1614LogicTest {

    @Test
    void stickyGroupRgbNeverDriftsAcrossViewsReshufflesOrGroupChanges() {
        KeybindColors.resetStickyGroupColors();
        KeybindColors.assignGroupColors(List.of("Minecraft"));
        int mc1 = KeybindColors.colorFor("Minecraft", 0);

        List<String> all25 = new ArrayList<>();
        for (int i = 0; i < 12; i++) all25.add("A_group_" + i);
        for (int i = 0; i < 12; i++) all25.add("B_group_" + i);
        all25.add("Minecraft");

        KeybindColors.assignGroupColors(all25);
        assertEquals(mc1, KeybindColors.colorFor("Minecraft", 0), "Minecraft RGB must not change after 25-group full set");

        Map<String, Integer> snapshot = new HashMap<>();
        for (String k : all25) snapshot.put(k, KeybindColors.colorFor(k, 3));

        // Simulate view switches and group list shrink/reorder/re-add
        List<String> reordered = new ArrayList<>(all25);
        Collections.reverse(reordered);
        KeybindColors.assignGroupColors(reordered);
        KeybindColors.assignGroupColors(List.of("Minecraft", "A_group_0"));
        KeybindColors.assignGroupColors(all25);
        for (Map.Entry<String, Integer> e : snapshot.entrySet()) {
            assertEquals(e.getValue().intValue(), KeybindColors.colorFor(e.getKey(), 99),
                    "RGB drifted for " + e.getKey());
        }
    }

    @Test
    void pureStickyRgbAppendOnlyAnd25Distinct() {
        int[] pal = new int[20];
        for (int i = 0; i < 20; i++) pal[i] = 0xFF000000 | (0x110000 * (i + 1) & 0xFFFF00) + (i * 13);
        pal = new int[]{0xE05A47, 0x4A90D9, 0x5FBF6B, 0xE0B84A, 0x9B6BCE, 0xD9689E, 0x4AB8B8, 0xC97A3D, 0x7D8BE0, 0x6BAE46};
        Map<String, Integer> assigned = new HashMap<>();
        KeybindColors.assignStickyRgbPure(pal, assigned, List.of("Minecraft"), new HashSet<>());
        Integer rgb1 = assigned.get("Minecraft");
        List<String> all = new ArrayList<>();
        for (int i = 0; i < 24; i++) all.add("A" + String.format("%02d", i));
        all.add("Minecraft");
        KeybindColors.assignStickyRgbPure(pal, assigned, all, new HashSet<>());
        assertEquals(rgb1, assigned.get("Minecraft"));
        assertEquals(25, new HashSet<>(assigned.values()).size(), "25 keys must get 25 distinct RGB values");
        Map<String, Integer> copy = new HashMap<>(assigned);
        KeybindColors.assignStickyRgbPure(pal, assigned, all, new HashSet<>());
        assertEquals(copy, assigned, "repeat queries must be stable");
    }

    @Test
    void groupPickerMarkerRefreshesImmediatelyOnModelChange() {
        List<String> keys = new ArrayList<>(List.of("custom1", "vanilla"));
        List<List<String>> ids = new ArrayList<>(List.of(List.of("k1"), List.of("k1", "k2")));
        // Old manual group still present before restore
        assertEquals("custom1", GroupPickerModel.currentGroupKey(keys, ids, "k1"));
        // After restore auto-group: override cleared, entry moves back to vanilla
        keys = List.of("vanilla");
        ids = List.of(List.of("k1", "k2"));
        String cur = GroupPickerModel.currentGroupKey(keys, ids, "k1");
        assertEquals("vanilla", cur);
        assertEquals(0, GroupPickerModel.selectedIndex(keys, cur));
    }

    @Test
    void oversizedAndBrokenConfigSalvagesTopLevelDpiButtonAndColors() throws Exception {
        Path tmp = Files.createTempFile("kbo-dpi-", ".json");
        try {
            String head = "{\"dpiButton\":true,\"colorblind\":true,\"nested\":{\"dpiButton\":false},\"colorOverrides\":{\"minecraft\":\"#ff0000\"},\"groupOverrides\":{\"k1\":\"custom\"},\"pad\":\"";
            StringBuilder sb = new StringBuilder(head);
            while (sb.length() < JsonFileLimits.DEFAULT_MAX_BYTES + 4096) sb.append('a');
            sb.append("\"}");
            Files.writeString(tmp, sb.toString());
            JsonObject scal = KeybindConfigParser.salvageTopLevelScalarsFromFile(tmp);
            assertEquals(Boolean.TRUE, KeybindConfigParser.topBool(scal, "dpiButton"));
            assertEquals(Boolean.TRUE, KeybindConfigParser.topBool(scal, "colorblind"));
            JsonObject onlyNested = KeybindConfigParser.salvageTopLevelScalars("{\"a\":{\"dpiButton\":true}}");
            assertFalse(onlyNested.has("dpiButton"), "must not pick dpiButton from nested object");

            Map<String, Integer> colors = new HashMap<>();
            colors.put("minecraft", 0xFF0000);
            Map<String, String> groups = new HashMap<>();
            groups.put("k1", "custom");
            String saved = KeybindConfigParser.buildConfigJson(new JsonObject(), false, false, false, colors, groups, true, tmp);
            JsonObject savedObj = JsonParser.parseString(saved).getAsJsonObject();
            assertFalse(savedObj.get("dpiButton").getAsBoolean(), "save writes in-memory dpiButton without disk backfill");
            assertFalse(savedObj.get("colorblind").getAsBoolean(), "save writes in-memory colorblind");
            assertFalse(savedObj.has("pad"), "unknown pad field must be dropped");
            assertTrue(saved.length() < 2048, "saved config returns to small size");
            assertEquals("ff0000", savedObj.getAsJsonObject("colorOverrides").get("minecraft").getAsString());
            assertEquals("custom", savedObj.getAsJsonObject("groupOverrides").get("k1").getAsString());

            // Broken syntax with top-level dpiButton true
            String broken = "{\"dpiButton\":true,\"colorOverrides\":{\"minecraft\":\"#00ff00\"},";
            assertEquals(Boolean.TRUE, KeybindConfigParser.topBool(KeybindConfigParser.salvageTopLevelScalars(broken), "dpiButton"));
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    @Test
    void depthAndSizeFailuresHaveNonBlankReasonsAndSpecificCodes() throws Exception {
        blockLabel: {
            StringBuilder deep = new StringBuilder();
            for (int i = 0; i < 300; i++) deep.append('[');
            for (int i = 0; i < 300; i++) deep.append(']');
            try {
                JsonFileLimits.checkNestingDepth(deep.toString(), JsonFileLimits.MAX_NESTING_DEPTH);
                fail("expected depth limit exception");
            } catch (JsonFileLimits.DepthLimitException e) {
                assertNotNull(e.getMessage());
                assertFalse(e.getMessage().isBlank());
                assertTrue(e.getMessage().toLowerCase().contains("depth"));
            }
        }
        Path big = Files.createTempFile("kbo-big-", ".json");
        Path deepF = Files.createTempFile("kbo-deep-", ".json");
        try {
            byte[] bytes = new byte[(int) JsonFileLimits.DEFAULT_MAX_BYTES + 64];
            Arrays.fill(bytes, (byte) ' ');
            bytes[0] = '{';
            bytes[bytes.length - 1] = '}';
            Files.write(big, bytes);
            try {
                JsonFileLimits.readJsonWithLimit(big);
                fail("expected size limit exception");
            } catch (Throwable e) {
                assertNotNull(e.getMessage());
                assertTrue(e.getMessage().toLowerCase().contains("size"));
                assertEquals("too_large", KeybindSnapshots.errorCodeForFailure(e));
            }
            StringBuilder deepJson = new StringBuilder("{\"a\":");
            for (int i = 0; i < 300; i++) deepJson.append('[');
            for (int i = 0; i < 300; i++) deepJson.append(']');
            Files.writeString(deepF, deepJson.toString());
            try {
                JsonFileLimits.readJsonWithLimit(deepF);
                fail("expected depth exception from readJsonWithLimit");
            } catch (Throwable e) {
                assertEquals("too_deep", KeybindSnapshots.errorCodeForFailure(e));
            }
            assertFalse(KeybindConfigParser.salvageTopLevelScalars("{").toString().isEmpty());
        } finally {
            Files.deleteIfExists(big);
            Files.deleteIfExists(deepF);
        }
    }

    @Test
    void pairsLevelFilterModesKeepExpectedCounts() {
        String[] samples = { "HARD", "HARD", "POTENTIAL", "SOFT", "NONE", "" };
        int[] expectedAll = { 6, 2, 1, 1 };
        int all = 0, hard = 0, pot = 0, soft = 0;
        for (String s : samples) {
            if (CoexistenceFilter.matchesLevelFilter(s, 0)) all++;
            if (CoexistenceFilter.matchesLevelFilter(s, 1)) hard++;
            if (CoexistenceFilter.matchesLevelFilter(s, 2)) pot++;
            if (CoexistenceFilter.matchesLevelFilter(s, 3)) soft++;
        }
        assertEquals(6, all);
        assertEquals(2, hard);
        assertEquals(1, pot);
        assertEquals(1, soft);
        assertEquals(expectedAll.length, 4);
    }
}
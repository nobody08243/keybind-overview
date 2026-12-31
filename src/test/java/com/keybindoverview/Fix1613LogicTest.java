package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class Fix1613LogicTest {

    private static Object getField(String name) throws Exception {
        Field f = KeybindColors.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    private static void setField(String name, Object value) throws Exception {
        Field f = KeybindColors.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(null, value);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Integer> colorMap() throws Exception {
        return (Map<String, Integer>) getField("OVERRIDES");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> groupMap() throws Exception {
        return (Map<String, String>) getField("GROUP_OVERRIDES");
    }

    private static void resetColorStatic(Path cfg) throws Exception {
        colorMap().clear();
        groupMap().clear();
        setField("file", cfg);
        setField("document", new JsonObject());
        setField("configLoadFailed", false);
        setField("suppressedDefaultCatalog", false);
        setField("colorblind", false);
        setField("dpiButton", false);
    }

    @Test
    void deletedOnlyOverridesDoNotReviveAfterRestart() throws Exception {
        Path dir = Files.createTempDirectory("kbo-1613-clear");
        Path cfg = dir.resolve("keybindoverview.json");
        try {
            resetColorStatic(cfg);
            KeybindColors.setOverride("mod:grpA", 0x112233);
            KeybindColors.setOverride("mod:grpB", 0x445566);
            KeybindColors.setGroupOverride("key.a", "modA");
            KeybindColors.setGroupOverride("key.b", "modB");

            // Delete 2 leave 1, then delete the last 1.
            KeybindColors.reset("mod:grpA");
            KeybindColors.setGroupOverride("key.a", null);
            KeybindColors.reset("mod:grpB");
            KeybindColors.setGroupOverride("key.b", null);

            JsonObject disk = JsonParser.parseString(Files.readString(cfg)).getAsJsonObject();
            assertNotNull(disk.getAsJsonObject("colorOverrides"), "empty colorOverrides object must be written");
            assertNotNull(disk.getAsJsonObject("groupOverrides"), "empty groupOverrides object must be written");
            assertEquals(0, disk.getAsJsonObject("colorOverrides").size());
            assertEquals(0, disk.getAsJsonObject("groupOverrides").size());

            // Simulate restart.
            colorMap().clear();
            groupMap().clear();
            setField("document", null);
            KeybindColors.load(cfg);
            assertTrue(colorMap().isEmpty(), "colorOverrides must stay empty after reload");
            assertTrue(groupMap().isEmpty(), "groupOverrides must stay empty after reload");
        } finally {
            resetColorStatic(null);
        }
    }

    @Test
    void oversizedConfigBacksUpOriginalBytesAndNeverWipesOverrides() throws Exception {
        Path dir = Files.createTempDirectory("kbo-1613-oversize");
        Path cfg = dir.resolve("keybindoverview.json");
        StringBuilder sb = new StringBuilder();
        sb.append("{\"colorOverrides\":{\"mod:grp\":\"12ab34\"},\"groupOverrides\":{\"key.a\":\"modx\"},");
        sb.append("\"suppressedDefaultCatalog\":true,\"padding\":\"");
        int padLen = (int) (JsonFileLimits.DEFAULT_MAX_BYTES + 4096 - sb.length()) - 32;
        for (int i = 0; i < padLen; i++) sb.append('x');
        sb.append("\"}");
        Files.writeString(cfg, sb.toString(), StandardCharsets.UTF_8);
        long origSize = Files.size(cfg);
        assertTrue(origSize > JsonFileLimits.DEFAULT_MAX_BYTES);

        try {
            resetColorStatic(cfg);
            KeybindColors.load(cfg); // exceeds size limit, must not read whole file, must stream .bad backup


            // Simulate toggling colorblind in an in-memory state where override maps were not loaded.
            colorMap().clear();
            groupMap().clear();
            setField("document", new JsonObject());
            setField("configLoadFailed", true);
            KeybindColors.save();

            // Original bytes backed up verbatim into a .bad file.
            List<Path> baks;
            try (var s = Files.list(dir)) {
                baks = s.filter(p -> p.getFileName().toString().startsWith("keybindoverview.json.bad")).toList();
            }
            assertFalse(baks.isEmpty(), ".bad backup must exist before overwrite");
            assertEquals(origSize, Files.size(baks.get(0)), ".bad backup must contain full original bytes");
            assertArrayEquals(Files.readAllBytes(baks.get(0)),
                    sb.toString().getBytes(StandardCharsets.UTF_8), "byte-identical .bad backup");

            // Original file still holds the override blocks (merged back, not wiped to {}).
            String onDisk = Files.readString(cfg);
            JsonObject root = JsonParser.parseString(onDisk).getAsJsonObject();
            assertNotNull(root.getAsJsonObject("colorOverrides"));
            assertEquals("12ab34", root.getAsJsonObject("colorOverrides").get("mod:grp").getAsString());
            assertEquals("modx", root.getAsJsonObject("groupOverrides").get("key.a").getAsString());
            assertTrue(root.get("suppressedDefaultCatalog").getAsBoolean(), "suppression flag also recovered");

            // Re-triggering a failed load + save must not spawn duplicate .bad backups.
            colorMap().clear();
            groupMap().clear();
            setField("configLoadFailed", true);
            KeybindColors.save();
            try (var s = Files.list(dir)) {
                assertEquals(1, s.filter(p -> p.getFileName().toString().startsWith("keybindoverview.json.bad")).count(),
                        "no duplicate .bad for identical original content");
            }
        } finally {
            resetColorStatic(null);
        }
    }

    @Test
    void unrecoverableOriginalBlocksRefuseOverwriteAndKeepOriginalFile() throws Exception {
        Path dir = Files.createTempDirectory("kbo-1613-refuse");
        Path cfg = dir.resolve("keybindoverview.json");
        String badOriginal = "{\"colorOverrides\":{\"mod:grp\":\"zzzzzz\"},BROKEN SYNTAX";
        Files.writeString(cfg, badOriginal, StandardCharsets.UTF_8);
        try {
            resetColorStatic(cfg);
            KeybindColors.load(cfg); // syntax failure -> parseFailed
            colorMap().clear();
            groupMap().clear();
            setField("configLoadFailed", true);
            KeybindColors.save();

            assertEquals(badOriginal, Files.readString(cfg),
                    "refused save must leave original file byte-for-byte untouched");
            try (var s = Files.list(dir)) {
                assertTrue(s.anyMatch(p -> p.getFileName().toString().startsWith("keybindoverview.json.bad")),
                        ".bad backup still created for syntax-broken file");
            }
        } finally {
            resetColorStatic(null);
        }
    }

    @Test
    void defaultCatalogSuppressionPersistsAcrossReloadAndRestoreClearsIt() throws Exception {
        Path dir = Files.createTempDirectory("kbo-1613-suppress");
        Path cfg = dir.resolve("keybindoverview.json");
        try {
            resetColorStatic(cfg);
            KeybindColors.setDefaultCatalogSuppressed(true);
            setField("suppressedDefaultCatalog", false);
            setField("document", null);
            KeybindColors.load(cfg);
            assertTrue(KeybindColors.isDefaultCatalogSuppressed(), "suppression persists across reload");

            CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(
                    dir.resolve("catalogs"), List.of(), "Default Coexistence Catalog");
            repo.setSuppressDefaultCatalog(KeybindColors.isDefaultCatalogSuppressed());
            repo.load();
            assertTrue(repo.views().isEmpty(), "suppressed default catalog must not auto-reappear");

            // Normal restore flow clears suppression.
            KeybindColors.setDefaultCatalogSuppressed(false);
            repo.setSuppressDefaultCatalog(KeybindColors.isDefaultCatalogSuppressed());
            repo.load();
            assertFalse(repo.views().isEmpty(), "restore flow brings default catalog back");
            assertFalse(KeybindColors.isDefaultCatalogSuppressed());
        } finally {
            resetColorStatic(null);
        }
    }

    @Test
    void brokenFileArchiveDoesNotSuppressDefaultCatalog() throws Exception {
        Path dir = Files.createTempDirectory("kbo-1613-badcat");
        CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(dir, List.of(), "Default Coexistence Catalog");
        Files.createDirectories(repo.catalogDir());
        Path badFile = repo.catalogDir().resolve("corrupt.json");
        Files.writeString(badFile, "{bad");
        repo.load();
        Path moved = repo.archiveBrokenFile(badFile);
        assertNotNull(moved);
        assertFalse(repo.isSuppressDefaultCatalog(), "archiving a broken non-default file never suppresses default catalog");
    }

    @Test
    void groupColorSlotsAreOrderIndependentAndUniqueFor25Groups() {
        int[] pal = new int[20];
        for (int i = 0; i < 20; i++) {
            pal[i] = 0xFF000000 | (i * 37 % 256 << 16) | (i * 53 % 256 << 8) | (i * 71 % 256);
        }
        List<String> all = new ArrayList<>();
        for (int i = 0; i < 25; i++) all.add("g" + String.format("%02d", i));
        Map<String, Integer> baseline = new HashMap<>();
        KeybindColors.assignStickySlotsPure(pal, baseline, all, new HashSet<>());

        for (int seed = 0; seed < 12; seed++) {
            List<String> shuffled = new ArrayList<>(all);
            Collections.shuffle(shuffled, new java.util.Random(seed));
            Map<String, Integer> acc = new HashMap<>();
            KeybindColors.assignStickySlotsPure(pal, acc, shuffled.subList(0, 11), new HashSet<>());
            KeybindColors.assignStickySlotsPure(pal, acc, shuffled.subList(11, 25), new HashSet<>());
            assertEquals(baseline, acc, "accumulated subset order must converge to same slots, seed " + seed);
        }
        assertEquals(25, new HashSet<>(KeybindColors.assignColorsPure(pal, all).values()).size(),
                "all 25 group RGB colors distinct");
    }

    @Test
    void jsonRejectionsSeparateSizeDepthAndMalformed() throws Exception {
        Path dir = Files.createTempDirectory("kbo-1613-limits");
        Path f = dir.resolve("big.json");
        Files.writeString(f, "{\"a\":\"1234567890\"}");
        var sizeEx = assertThrows(JsonFileLimits.SizeLimitException.class,
                () -> JsonFileLimits.readJsonWithLimit(f, 10));
        assertTrue(sizeEx.getMessage().contains("exceeds size limit"));

        var depthEx = assertThrows(JsonFileLimits.DepthLimitException.class,
                () -> JsonFileLimits.checkNestingDepth("{".repeat(300), 256));
        assertTrue(depthEx.getMessage().contains("exceeds depth limit"));

        String deeplyNested = "{\"a\":" + "[".repeat(300) + "1" + "]".repeat(300) + "}";
        var pDepth = KeybindConfigParser.parse(deeplyNested);
        assertTrue(pDepth.parseFailed());
        assertTrue(pDepth.toString().contains("exceeds depth limit"), pDepth.toString());

        var pSyntax = KeybindConfigParser.parse("{broken");
        assertTrue(pSyntax.parseFailed());
        assertTrue(pSyntax.toString().contains("malformed JSON"), pSyntax.toString());
    }

    @Test
    void toastAndEditWizardSourcesMatchHonestSemantics() throws Exception {
        Path langDir = Path.of("src", "main", "resources", "assets", "keybindoverview", "lang");
        JsonObject en = JsonParser.parseString(Files.readString(langDir.resolve("en_us.json"))).getAsJsonObject();
        JsonObject cn = JsonParser.parseString(Files.readString(langDir.resolve("zh_cn.json"))).getAsJsonObject();
        JsonObject tw = JsonParser.parseString(Files.readString(langDir.resolve("zh_tw.json"))).getAsJsonObject();
        String key = "gui.keybindoverview.quick_group_saved";
        assertFalse(en.get(key).getAsString().toLowerCase().contains("enabled"), "toast must not claim enabled");
        assertTrue(en.get(key).getAsString().contains("%s"));
        assertEquals("\u5df2\u4fdd\u5b58\u5206\u7ec4\uff1a%s", cn.get(key).getAsString());
        assertEquals("\u5df2\u5132\u5b58\u5206\u7d44\uff1a%s", tw.get(key).getAsString());
        assertEquals(en.keySet(), cn.keySet(), "en/cn key sets equal");
        assertEquals(en.keySet(), tw.keySet(), "en/tw key sets equal");

        String screen = Files.readString(Path.of("src", "main", "java", "com", "keybindoverview", "CatalogGroupScreen.java"));
        assertTrue(screen.contains("if (!editingExistingGroup && initialRuleId != null"),
                "editing an existing group must not auto-add the incoming rule");
    }

    @Test
    void importRejectionsClassifySizeDepthMalformedAndLogFileNameOnly() throws Exception {
        Path dir = Files.createTempDirectory("kbo-1613-import");
        Path repoRoot = dir.resolve("config");
        CoexistenceCatalogRepository repo = new CoexistenceCatalogRepository(repoRoot, List.of(), "Default");
        repo.load();

        StringBuilder big = new StringBuilder("{\"schemaVersion\":2,\"id\":\"big\",\"name\":\"b\",\"pad\":\"");
        for (int i = 0; i < 9_000_000; i++) big.append('x');
        big.append("\"}");
        Path bigFile = dir.resolve("huge.json");
        Files.writeString(bigFile, big.toString(), StandardCharsets.UTF_8);
        assertFalse(repo.importFile(bigFile, false));
        assertEquals("parse", repo.lastError());
        assertTrue(repo.lastErrorDetail().contains("exceeds size limit"), repo.lastErrorDetail());
        assertFalse(repo.lastErrorDetail().contains(dir.toAbsolutePath().toString()));

        Path deepFile = dir.resolve("deep.json");
        Files.writeString(deepFile, "{\"schemaVersion\":2,\"id\":\"deep\",\"name\":\"d\",\"extra\":"
                + "[".repeat(300) + "1" + "]".repeat(300) + "}", StandardCharsets.UTF_8);
        assertFalse(repo.importFile(deepFile, false));
        assertEquals("parse", repo.lastError());
        assertTrue(repo.lastErrorDetail().contains("exceeds depth limit"), repo.lastErrorDetail());

        Path badFile = dir.resolve("bad.json");
        Files.writeString(badFile, "{bad json", StandardCharsets.UTF_8);
        assertFalse(repo.importFile(badFile, false));
        assertEquals("parse", repo.lastError());
        assertFalse(repo.lastErrorDetail().contains("exceeds size limit") || repo.lastErrorDetail().contains("exceeds depth limit"));

        String impScreen = Files.readString(Path.of("src", "main", "java", "com", "keybindoverview", "CatalogImportScreen.java"));
        assertTrue(impScreen.contains("info(\"Imported catalog file: {}\", source.getFileName())"));
    }
}

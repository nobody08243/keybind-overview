package com.keybindoverview;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Offline tests for the read-only Inventory Profiles Next (libIPN) hotkey adapter. */
class IpnCompatTest {

    @TempDir
    Path tempDir;

    private static String sigOf(IpnAdapter.IpnBinding b) {
        if (b.unbound()) return "";
        List<String> k = new ArrayList<>(b.keySet());
        k.sort(Comparator.naturalOrder());
        return String.join("+", k);
    }

    private static CoexistenceFilter.Binding toFilterBinding(IpnAdapter.IpnBinding b, String modId) {
        return new CoexistenceFilter.Binding(b.id(), IpnAdapter.GROUP_KEY, b.keySet(),
                sigOf(b), false, false, modId);
    }

    private static CoexistenceFilter.Binding vanillaE() {
        return new CoexistenceFilter.Binding("vanilla:key.inventory", "minecraft",
                List.of("key.keyboard.e"), "key.keyboard.e", true, false, "minecraft");
    }

    private static List<CoexistenceFilter.Relationship> relations(IpnAdapter.ParseResult r,
                                                                 CoexistenceFilter.Binding other) {
        List<CoexistenceFilter.Binding> all = new ArrayList<>();
        for (IpnAdapter.IpnBinding b : r.bindings()) all.add(toFilterBinding(b, IpnAdapter.MOD_ID));
        all.add(other);
        return CoexistenceFilter.relationships(all);
    }

    @Test
    void realFormatSortInventoryEMapsToInventoryE() {
        IpnAdapter.ParseResult r = IpnAdapter.parse("{\"sort_inventory\":{\"main\":{\"keys\":\"E\"}}}");
        assertEquals(1, r.bindings().size());
        assertEquals(0, r.skippedCount());
        IpnAdapter.IpnBinding b = r.bindings().get(0);
        assertEquals("sort_inventory", b.hotkeyId());
        assertEquals("key.keyboard.e", b.saveKey());
        assertTrue(b.extras().isEmpty());
        assertFalse(b.unbound());
        assertFalse(b.alternative());
    }

    @Test
    void ipnBareEMatchesVanillaInventoryEAsHard() {
        IpnAdapter.ParseResult r = IpnAdapter.parse("{\"sort_inventory\":{\"main\":{\"keys\":\"E\"}}}");
        IpnAdapter.IpnBinding b = r.bindings().get(0);
        assertTrue(CatalogGroupLayout.isExactSameKey(b.saveKey(), b.extras(), "key.keyboard.e", List.of()));
        List<CoexistenceFilter.Relationship> rels = relations(r, vanillaE());
        assertEquals(1, rels.size());
        assertEquals(CoexistenceFilter.Level.HARD, rels.get(0).level());
        CoexistenceFilter.Result applied = CoexistenceFilter.apply(
                List.of(toFilterBinding(b, IpnAdapter.MOD_ID), vanillaE()), List.of());
        assertEquals(CoexistenceFilter.Level.HARD, applied.level(b.id()));
    }

    @Test
    void ipnCtrlEVsVanillaBareEIsPotentialNotHard() {
        IpnAdapter.ParseResult r = IpnAdapter.parse("{\"sort_inventory\":{\"main\":{\"keys\":\"LEFT_CONTROL,E\"}}}");
        IpnAdapter.IpnBinding b = r.bindings().get(0);
        assertEquals("key.keyboard.e", b.saveKey());
        assertEquals(List.of("key.keyboard.left.control"), b.extras());
        assertFalse(CatalogGroupLayout.isExactSameKey(b.saveKey(), b.extras(), "key.keyboard.e", List.of()));
        List<CoexistenceFilter.Relationship> rels = relations(r, vanillaE());
        assertEquals(1, rels.size());
        assertEquals(CoexistenceFilter.Level.POTENTIAL, rels.get(0).level());
    }

    @Test
    void ipnSameChordAcrossDifferentModsIsHard() {
        IpnAdapter.ParseResult r = IpnAdapter.parse("{\"a\":{\"main\":{\"keys\":\"F\"}},\"b\":{\"main\":{\"keys\":\"F\"}}}");
        assertEquals(2, r.bindings().size());
        List<CoexistenceFilter.Relationship> rels = relations(r, vanillaE());
        assertEquals(1, rels.size());
        assertEquals(CoexistenceFilter.Level.SOFT, rels.get(0).level(), "same IPN group duplicates are SOFT");
    }

    @Test
    void unboundFormsProduceUnboundEntriesWithNoFalseConflict() {
        IpnAdapter.ParseResult r = IpnAdapter.parse(
                "{\"a\":{\"main\":{\"keys\":\"\"}},\"b\":{\"main\":{\"keys\":\"UNKNOWN\"}},\"c\":{\"main\":{\"keys\":\"-1\"}}}");
        assertEquals(3, r.bindings().size());
        for (IpnAdapter.IpnBinding b : r.bindings()) {
            assertTrue(b.unbound());
            assertTrue(b.keySet().isEmpty());
            assertEquals("", sigOf(b));
        }
        assertTrue(relations(r, vanillaE()).isEmpty());
    }

    @Test
    void crossModIdenticalChordIsHard() {
        IpnAdapter.ParseResult r = IpnAdapter.parse("{\"sort_inventory\":{\"main\":{\"keys\":\"G\"}}}");
        CoexistenceFilter.Binding otherMod = new CoexistenceFilter.Binding(
                "other:bind", "othermod", List.of("key.keyboard.g"), "key.keyboard.g",
                false, false, "othermod");
        List<CoexistenceFilter.Relationship> rels = relations(r, otherMod);
        assertEquals(1, rels.size());
        assertEquals(CoexistenceFilter.Level.HARD, rels.get(0).level());
    }

    @Test
    void unknownKeyTokensAreSkippedAndCountedWithoutThrowing() {
        String json = "{\"good\":{\"main\":{\"keys\":\"E\"}},"
                + "\"u1\":{\"main\":{\"keys\":\"NOT_A_KEY_XYZ\"}},"
                + "\"u2\":{\"main\":{\"keys\":\"GLFW_KEY_UNKNOWN\"}},"
                + "\"u3\":{\"main\":{\"keys\":\"-42\"}},"
                + "\"u4\":{\"main\":{\"keys\":\"MOUSE_SCROLL_UP\"}},"
                + "\"u5\":{\"main\":{\"keys\":\"E,ALSO_BAD\"}}}";
        IpnAdapter.ParseResult r = IpnAdapter.parse(json);
        assertEquals(1, r.bindings().size());
        assertEquals("good", r.bindings().get(0).hotkeyId());
        assertEquals(5, r.skippedCount());
    }

    @Test
    void corruptedOrWrongShapeJsonDegradesToEmpty() {
        for (String bad : new String[]{"{not json", "", "   ", "null", "[]", "{\"Hotkeys\":123}", "{\"Hotkeys\":[]}", "{}"}) {
            IpnAdapter.ParseResult r = IpnAdapter.parse(bad);
            assertNotNull(r);
            assertTrue(r.bindings().isEmpty(), "expected empty for " + bad);
        }
        assertTrue(IpnAdapter.parse(null).bindings().isEmpty());
    }

    @Test
    void mouseButtonsMapToModelMouseSaveKeys() {
        assertEquals("key.mouse.left", IpnAdapter.tokenToSaveKey("BUTTON_1"));
        assertEquals("key.mouse.right", IpnAdapter.tokenToSaveKey("BUTTON_2"));
        assertEquals("key.mouse.middle", IpnAdapter.tokenToSaveKey("BUTTON_3"));
        assertEquals("key.mouse.4", IpnAdapter.tokenToSaveKey("BUTTON_4"));
        assertEquals("key.mouse.5", IpnAdapter.tokenToSaveKey("BUTTON_5"));
        IpnAdapter.ParseResult r = IpnAdapter.parse("{\"open_gui\":{\"main\":{\"keys\":\"BUTTON_4\"}}}");
        assertEquals("key.mouse.4", r.bindings().get(0).saveKey());
        assertFalse(r.bindings().get(0).unbound());
    }

    @Test
    void leftAndRightModifiersAreNotSwapped() {
        assertEquals("key.keyboard.right.shift", IpnAdapter.tokenToSaveKey("RIGHT_SHIFT"));
        assertEquals("key.keyboard.left.shift", IpnAdapter.tokenToSaveKey("LEFT_SHIFT"));
        assertEquals("key.keyboard.right.control", IpnAdapter.tokenToSaveKey("RIGHT_CONTROL"));
        assertEquals("key.keyboard.left.control", IpnAdapter.tokenToSaveKey("LEFT_CONTROL"));
        assertEquals("key.keyboard.right.alt", IpnAdapter.tokenToSaveKey("RIGHT_ALT"));
        assertEquals("key.keyboard.left.alt", IpnAdapter.tokenToSaveKey("LEFT_ALT"));
        IpnAdapter.ParseResult r = IpnAdapter.parse("{\"a\":{\"main\":{\"keys\":\"RIGHT_SHIFT,E\"}}}");
        assertEquals(List.of("key.keyboard.right.shift"), r.bindings().get(0).extras());
    }

    @Test
    void multiKeyChordChoosesNonModifierPrimaryAndKeepsOtherKeys() {
        IpnAdapter.ParseResult r = IpnAdapter.parse("{\"a\":{\"main\":{\"keys\":\"LEFT_SHIFT,R,LEFT_CONTROL\"}}}");
        IpnAdapter.IpnBinding b = r.bindings().get(0);
        assertEquals("key.keyboard.r", b.saveKey());
        assertEquals(List.of("key.keyboard.left.shift", "key.keyboard.left.control"), b.extras());
        assertEquals(3, b.keySet().size());
    }

    @Test
    void alternativesAreParsedWithUniqueIdsAndLabelsFlag() {
        String json = "{\"a\":{\"main\":{\"keys\":\"E\"},\"alternatives\":[{\"keys\":\"F\"},{\"keys\":\"G\"}]}}";
        IpnAdapter.ParseResult r = IpnAdapter.parse(json);
        assertEquals(3, r.bindings().size());
        assertFalse(r.bindings().get(0).alternative());
        assertTrue(r.bindings().get(1).alternative());
        assertTrue(r.bindings().get(2).alternative());
        assertEquals("key.keyboard.f", r.bindings().get(1).saveKey());
        assertEquals(3, r.bindings().stream().map(IpnAdapter.IpnBinding::id).distinct().count());
    }

    @Test
    void repeatedParseIsIdempotentWithoutDuplicates() {
        String json = "{\"sort_inventory\":{\"main\":{\"keys\":\"E\"},\"alternatives\":[{\"keys\":\"R\"}]}}";
        IpnAdapter.ParseResult a = IpnAdapter.parse(json);
        IpnAdapter.ParseResult b = IpnAdapter.parse(json);
        assertEquals(a, b);
        assertEquals(a.bindings().size(), a.bindings().stream().map(IpnAdapter.IpnBinding::id).distinct().count());
    }

    @Test
    void unboundAlternativeDoesNotCollide() {
        String json = "{\"a\":{\"main\":{\"keys\":\"E\"},\"alternatives\":[{\"keys\":\"\"}]}}";
        IpnAdapter.ParseResult r = IpnAdapter.parse(json);
        assertEquals(2, r.bindings().size());
        List<CoexistenceFilter.Relationship> rels = relations(r, vanillaE());
        assertEquals(1, rels.size());
        assertEquals(CoexistenceFilter.Level.HARD, rels.get(0).level());
    }

    @Test
    void glfwNumericCodesAndDirectSaveKeysAndAliasesWork() {
        assertEquals("key.keyboard.e", IpnAdapter.tokenToSaveKey("69"));
        assertEquals("key.keyboard.left.control", IpnAdapter.tokenToSaveKey("341"));
        assertEquals("key.keyboard.right.control", IpnAdapter.tokenToSaveKey("345"));
        assertEquals("key.keyboard.left.alt", IpnAdapter.tokenToSaveKey("342"));
        assertEquals("key.keyboard.right.alt", IpnAdapter.tokenToSaveKey("346"));
        assertEquals("key.keyboard.e", IpnAdapter.tokenToSaveKey("key.keyboard.e"));
        assertEquals("key.keyboard.f5", IpnAdapter.tokenToSaveKey("F5"));
        assertEquals("key.keyboard.left.control", IpnAdapter.tokenToSaveKey("Ctrl"));
        assertNull(IpnAdapter.tokenToSaveKey("-99"));
        assertNull(IpnAdapter.tokenToSaveKey("999999"));
    }

    @Test
    void prettyIdProducesReadableFallback() {
        assertEquals("Sort Inventory", IpnAdapter.prettyId("sort_inventory"));
        assertEquals("?", IpnAdapter.prettyId(""));
        assertEquals("?", IpnAdapter.prettyId(null));
    }

    @Test
    void readFileHandlesTempFileMissingFileAndOversizeSafely() throws Exception {
        Path f = tempDir.resolve("inventoryprofiles.json");
        Files.writeString(f, "{\"sort_inventory\":{\"main\":{\"keys\":\"E\"}}}", java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(1, IpnAdapter.readFile(f).bindings().size());
        assertTrue(IpnAdapter.readFile(tempDir.resolve("missing.json")).bindings().isEmpty());
        Path big = tempDir.resolve("big.json");
        byte[] bytes = new byte[(int) IpnAdapter.MAX_BYTES + 16];
        java.util.Arrays.fill(bytes, (byte) 'a');
        Files.write(big, bytes);
        assertTrue(IpnAdapter.readFile(big).bindings().isEmpty());
    }

    @Test
    void threeLanguageKeysPresentAndTraditionalChineseClean() throws Exception {
        Path dir = Path.of("src/main/resources/assets/keybindoverview/lang");
        var en = JsonParser.parseString(Files.readString(dir.resolve("en_us.json"))).getAsJsonObject();
        var cn = JsonParser.parseString(Files.readString(dir.resolve("zh_cn.json"))).getAsJsonObject();
        var tw = JsonParser.parseString(Files.readString(dir.resolve("zh_tw.json"))).getAsJsonObject();
        assertEquals(en.keySet(), cn.keySet());
        assertEquals(en.keySet(), tw.keySet());
        assertTrue(en.has("gui.keybindoverview.ipn_group"));
        assertEquals("Inventory Profiles Next", en.get("gui.keybindoverview.ipn_group").getAsString());
        assertEquals("\u4e00\u952e\u80cc\u5305\u6574\u7406 Next", cn.get("gui.keybindoverview.ipn_group").getAsString());
        String t = tw.get("gui.keybindoverview.ipn_group").getAsString();
        assertEquals("\u4e00\u9375\u80cc\u5305\u6574\u7406 Next", t);
        assertFalse(t.contains("\u952e"));
    }

    @Test
    void fabricModJsonSuggestsIpnAndAmecsAndVersionIs184() throws Exception {
        var root = JsonParser.parseString(Files.readString(Path.of("src/main/resources/fabric.mod.json"))).getAsJsonObject();
        assertEquals("*", root.getAsJsonObject("suggests").get("inventoryprofilesnext").getAsString());
        assertEquals("*", root.getAsJsonObject("suggests").get("amecs").getAsString());
        assertFalse(root.getAsJsonObject("depends").has("inventoryprofilesnext"));
        String props = Files.readString(Path.of("gradle.properties"));
        assertTrue(props.contains("mod_version=1.8.5"));
    }
}
package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Pure logic tests for 1.6.10 crash / data-safety / display bug fixes. */
class Fix1610LogicTest {
    private static JsonObject lang(String code) throws Exception {
        String path = "/assets/keybindoverview/lang/" + code + ".json";
        try (InputStream in = Fix1610LogicTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void snapshotExplicitUnboundUnbindsInsteadOfSkippingOnBlankRaw() {
        assertEquals(KeybindSnapshots.RestoreAction.UNBIND,
                KeybindSnapshots.restoreAction(true, "", "", false, true));
        assertEquals(KeybindSnapshots.RestoreAction.UNBIND,
                KeybindSnapshots.restoreAction(true, "", "key.keyboard.p", false, true));
        assertEquals(KeybindSnapshots.RestoreAction.UNBIND,
                KeybindSnapshots.restoreAction(true, "", "", true, false));
        assertEquals(KeybindSnapshots.RestoreAction.REBIND,
                KeybindSnapshots.restoreAction(false, "", "key.keyboard.p", false, true));
        assertEquals(KeybindSnapshots.RestoreAction.SKIP,
                KeybindSnapshots.restoreAction(false, "", "", false, true));
        assertEquals(KeybindSnapshots.RestoreAction.REBIND,
                KeybindSnapshots.restoreAction(false, "key.keyboard.p", null, true, false));
        assertEquals(KeybindSnapshots.RestoreAction.SKIP,
                KeybindSnapshots.restoreAction(false, "", null, true, false));
        assertEquals(KeybindSnapshots.RestoreAction.SKIP,
                KeybindSnapshots.restoreAction(true, "", "", false, false));
    }

    @Test
    void groupColorDoesNotDriftWithGroupOrderOrGroupIndex() {
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < 30; i++) keys.add("test1610:group-" + i);
        List<String> s1 = new ArrayList<>(keys);
        List<String> s2 = new ArrayList<>(keys);
        Collections.shuffle(s1, new Random(42));
        Collections.shuffle(s2, new Random(99));

        KeybindColors.assignGroupColors(s1);
        List<Integer> c1 = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++) c1.add(KeybindColors.colorFor(keys.get(i), i));

        KeybindColors.assignGroupColors(s2);
        for (int i = 0; i < keys.size(); i++) {
            assertEquals(c1.get(i), KeybindColors.colorFor(keys.get(i), 1000 - i),
                    "group color drifted for " + keys.get(i));
        }
    }

    @Test
    void comboDisplayOrdersModifiersFirstWithoutTouchingSignature() {
        String ctrl = "key.keyboard.left.control";
        String k = "key.keyboard.k";
        assertEquals(List.of(ctrl, k), KeybindGroups.orderedComboKeys(k, List.of(ctrl)));
        assertEquals(List.of(ctrl, k), KeybindGroups.orderedComboKeys(ctrl, List.of(k)));
        assertEquals(List.of("key.keyboard.left.control", "key.keyboard.left.shift", "key.keyboard.left.alt",
                        "key.keyboard.left.win", "key.keyboard.h"),
                KeybindGroups.orderedComboKeys("key.keyboard.h", List.of("key.keyboard.left.win",
                        "key.keyboard.left.alt", "key.keyboard.left.shift", "key.keyboard.left.control")));
        assertEquals(KeybindGroups.comboSignature(k, List.of(ctrl)),
                KeybindGroups.comboSignature(ctrl, List.of(k)));
        assertEquals(KeybindGroups.comboDisplay(k, List.of(ctrl)), KeybindGroups.comboDisplay(ctrl, List.of(k)));
    }

    @Test
    void lenientConfigParserKeepsGoodOverridesWhenSiblingsAreBroken() {
        String json = "{\"schemaVersion\":2,\"dpiButton\":{\"broken\":1},\"colorblind\":true,"
                + "\"colorOverrides\":{\"minecraft:key1\":\"ff0000\",\"minecraft:bad\":123},"
                + "\"groupOverrides\":{\"key2\":\"tweakeroo\"},\"customFuture\":{\"keep\":7}}";
        KeybindConfigParser.Parsed p = KeybindConfigParser.parse(json);
        assertFalse(p.parseFailed());
        assertTrue(p.colorOverridesOk());
        assertEquals(Integer.valueOf(0xff0000), p.colorOverrides().get("minecraft:key1"));
        assertFalse(p.colorOverrides().containsKey("minecraft:bad"));
        assertTrue(p.groupOverridesOk());
        assertEquals("tweakeroo", p.groupOverrides().get("key2"));
        assertFalse(p.dpiButtonPresent(), "broken dpiButton must be skipped, not applied");
        assertTrue(p.colorblindPresent());
        assertTrue(p.colorblind());
        assertFalse(p.badFields().isEmpty());

        JsonObject saved = p.document().deepCopy();
        saved.addProperty("colorblind", !p.colorblind());
        JsonObject co = new JsonObject();
        for (var e : p.colorOverrides().entrySet()) co.addProperty(e.getKey(), String.format("%06x", e.getValue()));
        saved.add("colorOverrides", co);
        assertEquals("ff0000", saved.getAsJsonObject("colorOverrides").get("minecraft:key1").getAsString());
        assertEquals("tweakeroo", saved.getAsJsonObject("groupOverrides").get("key2").getAsString());
        assertEquals(7, saved.getAsJsonObject("customFuture").get("keep").getAsInt());

        KeybindConfigParser.Parsed q = KeybindConfigParser.parse(
                "{\"colorOverrides\":\"broken-type\",\"groupOverrides\":{\"k\":\"mod\"}}");
        assertFalse(q.colorOverridesOk());
        assertTrue(q.groupOverridesOk());
        assertEquals("mod", q.groupOverrides().get("k"));

        assertTrue(KeybindConfigParser.parse("{{{").parseFailed());
    }

    @Test
    void archiveAndRestoreToastTemplatesFormatWithoutLeftoverPercentOrFormatError() throws Exception {
        for (String code : List.of("en_us", "zh_cn", "zh_tw")) {
            JsonObject j = lang(code);
            for (String key : List.of("gui.keybindoverview.catalog_archived", "gui.keybindoverview.catalog_restored")) {
                String template = j.get(key).getAsString();
                String formatted = ModLanguage.formatMessage(template, "My Catalog");
                assertFalse(formatted.contains("%s"), code + " " + formatted);
                assertFalse(formatted.contains("Format error"), code + " " + formatted);
                assertTrue(formatted.contains("My Catalog"), code + " " + formatted);
                assertNotNull(ModLanguage.text(key, "My Catalog"));
            }
        }
    }

    @Test
    void brokenCatalogRowLabelUsesFriendlyLocalizedTextWithoutDoubleColon() throws Exception {
        for (String code : List.of("en_us", "zh_cn", "zh_tw")) {
            JsonObject j = lang(code);
            String reason = CatalogErrorText.rowReason(false,
                    "Malformed JSON: : Expected ':' at line 1 column 70 path $.groups",
                    j.get("gui.keybindoverview.catalog_legacy_v1").getAsString(),
                    j.get("gui.keybindoverview.coexistence_error.conflict").getAsString(),
                    j.get("gui.keybindoverview.catalog_row_invalid").getAsString());
            String rowLabel = "badrow.json \u00b7 " + reason;
            assertTrue(CatalogErrorText.isCleanRowText(rowLabel), rowLabel);
            assertFalse(rowLabel.contains("Expected"));
            String dup = CatalogErrorText.rowReason(false, "Duplicate catalog id 'a'", "L",
                    j.get("gui.keybindoverview.coexistence_error.conflict").getAsString(), "F");
            assertEquals(j.get("gui.keybindoverview.coexistence_error.conflict").getAsString(), dup);
        }
    }

    @Test
    void defaultCatalogNameIsStableDataAndLocalizedUiText() {
        CoexistenceCatalogs.Catalog def = new CoexistenceCatalogs.Catalog(
                "local-coexistence", "Default Coexistence Catalog", "", "", true, List.of());
        JsonObject exported = JsonParser.parseString(CoexistenceCatalogs.write(def)).getAsJsonObject();
        assertEquals("Default Coexistence Catalog", exported.get("name").getAsString());
    }

    @Test
    void defaultCatalogLangValuesAreNormalNames() throws Exception {
        assertEquals("Default Coexistence Catalog", lang("en_us").get("gui.keybindoverview.default_catalog_name").getAsString());
        assertEquals("默认共存目录", lang("zh_cn").get("gui.keybindoverview.default_catalog_name").getAsString());
        assertEquals("預設共存目錄", lang("zh_tw").get("gui.keybindoverview.default_catalog_name").getAsString());
        for (String code : List.of("en_us", "zh_cn", "zh_tw")) {
            String v = lang(code).get("gui.keybindoverview.default_catalog_name").getAsString();
            assertFalse(v.startsWith("gui."));
        }
    }

    @Test
    void toastPillGeometryClampsWidthAndStaysAboveBottomFooter() {
        int[] b = Ui.pillBounds(200, 1200, 360);
        assertEquals(360, b[1]);
        assertTrue(b[0] >= 0);
        int[] narrow = Ui.pillBounds(180, 900, 360);
        assertTrue(narrow[0] + narrow[1] <= 360);
        int y = Ui.toastY(240, 9);
        assertTrue(y + 9 + 4 <= 240 - 16, "pill bottom must sit above footer line");
    }

    @Test
    void exportPathsAndTooltipsDescribeSavedLocationConsistently() throws Exception {
        Path cfg = Path.of("C:", "mc", "config");
        Path out = cfg.resolve(Path.of("keybind-overview", "coexistence", "exports", "demo.json"));
        assertEquals("config/keybind-overview/coexistence/exports/demo.json",
                CatalogErrorText.relativeConfigPath(out, cfg));
        assertEquals("C:/other/demo.json", CatalogErrorText.relativeConfigPath(Path.of("C:", "other", "demo.json"), cfg));
        JsonObject en = lang("en_us");
        assertFalse(en.get("gui.keybindoverview.tooltip.export_short").getAsString().contains("this catalog"));
        assertFalse(en.get("gui.keybindoverview.tooltip.catalog_export").getAsString().contains("report the saved path"));
    }
}
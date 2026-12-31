package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class Bugfix167Test {
    private static final Path LANG_DIR = Path.of("src", "main", "resources", "assets", "keybindoverview", "lang");

    private static Map<String, String> loadLocale(String file) throws Exception {
        String raw = Files.readString(LANG_DIR.resolve(file), StandardCharsets.UTF_8);
        JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
        Map<String, String> out = new TreeMap<>();
        for (var entry : obj.entrySet()) out.put(entry.getKey(), entry.getValue().getAsString());
        return out;
    }

    private static int placeholders(String s) {
        String t = s.replace("%%", "");
        int count = 0;
        for (int i = 0; i < t.length() - 1; i++) {
            if (t.charAt(i) == '%' && (t.charAt(i + 1) == 's' || t.charAt(i + 1) == 'd')) {
                count++;
                i++;
            }
        }
        return count;
    }

    @Test
    void langLocalesHaveIdenticalKeysAndPlaceholderCounts() throws Exception {
        Map<String, String> en = loadLocale("en_us.json");
        Map<String, String> cn = loadLocale("zh_cn.json");
        Map<String, String> tw = loadLocale("zh_tw.json");
        assertEquals(en.keySet(), cn.keySet(), "zh_cn key set differs from en_us");
        assertEquals(en.keySet(), tw.keySet(), "zh_tw key set differs from en_us");
        for (String key : en.keySet()) {
            assertEquals(placeholders(en.get(key)), placeholders(cn.get(key)), "placeholder mismatch zh_cn: " + key);
            assertEquals(placeholders(en.get(key)), placeholders(tw.get(key)), "placeholder mismatch zh_tw: " + key);
        }
    }

    @Test
    void newButtonKeysAndFixedParamKeysMatchExpectedPlaceholders() throws Exception {
        Map<String, String> en = loadLocale("en_us.json");
        String prefix = "gui.keybindoverview.";
        for (String k : List.of("catalog_reload", "catalog_toggle", "catalog_export", "catalog_archive")) {
            assertTrue(en.containsKey(prefix + k), "missing key " + k);
            assertTrue(en.get(prefix + k).length() <= 8);
        }
        assertEquals("Reload", en.get(prefix + "catalog_reload"));
        assertEquals("Toggle", en.get(prefix + "catalog_toggle"));
        assertEquals("Export", en.get(prefix + "catalog_export"));
        assertEquals("Archive", en.get(prefix + "catalog_archive"));
        assertEquals(0, placeholders(en.get(prefix + "catalog_io")));
        assertEquals(0, placeholders(en.get(prefix + "catalog_list")));
        assertEquals(1, placeholders(en.get(prefix + "catalog_saved")));
        assertEquals(2, placeholders(en.get(prefix + "quick_selected_need")));
        assertEquals(2, placeholders(en.get(prefix + "catalog_error")));
    }

    @Test
    void modifierAwareSkipRequiresBothSidesAndRealModSource() {
        String k = "key.keyboard.k";
        String ctrl = "key.keyboard.left.control";
        CoexistenceFilter.Binding ctrlK = new CoexistenceFilter.Binding("modA:ctrlk", "ui_grp_a",
                List.of(k, ctrl), "ctrl+k", false, true, "modA");
        CoexistenceFilter.Binding bareKVanilla = new CoexistenceFilter.Binding("vanilla:k", "ui_grp_b",
                List.of(k), "k", true, false, "minecraft");
        var rels = CoexistenceFilter.relationships(List.of(ctrlK, bareKVanilla));
        assertEquals(1, rels.size(), "Ctrl+K vs vanilla bare K must be reported when only one side is modifierAware");
        assertEquals(CoexistenceFilter.Level.POTENTIAL, rels.get(0).level());

        // Regrouping (different groupKey) must not turn cross-mod conflicts into same-mod SOFT
        CoexistenceFilter.Binding ctrlKOtherGroup = new CoexistenceFilter.Binding("modA:ctrlk", "ui_grp_z",
                List.of(k, ctrl), "ctrl+k", false, true, "modA");
        CoexistenceFilter.Binding ctrlKModB = new CoexistenceFilter.Binding("modB:ctrlk", "ui_grp_a",
                List.of(k, ctrl), "ctrl+k", false, true, "modB");
        var rels2 = CoexistenceFilter.relationships(List.of(ctrlKOtherGroup, ctrlKModB));
        assertEquals(1, rels2.size());
        assertEquals(CoexistenceFilter.Level.HARD, rels2.get(0).level(), "same modId stays SOFT, different modId stays HARD regardless of groupKey");

        CoexistenceFilter.Binding shiftKAmecs = new CoexistenceFilter.Binding("modB:shiftk", "ui_grp_b",
                List.of(k, "key.keyboard.left.shift"), "shift+k", false, true, "modB");
        assertTrue(CoexistenceFilter.relationships(List.of(ctrlK, shiftKAmecs)).isEmpty(),
                "two modifierAware chords still compare full chord signatures");
    }

    @Test
    void quickCountUsesFullChordSignaturesAndExistingRules() {
        String k = "key.keyboard.k";
        CoexistenceFilter.Binding ctrlK = new CoexistenceFilter.Binding("a:ctrlk", "g1",
                List.of(k, "key.keyboard.left.control"), "ctrl+k", false, true, "modA");
        CoexistenceFilter.Binding bareK = new CoexistenceFilter.Binding("b:k", "g2",
                List.of(k), "k", true, false, "modB");
        int count = CoexistenceFilter.countResolvedConflictPairs(List.of(ctrlK, bareK), Set.of());
        assertEquals(1, count);
        Set<CoexistencePair> existing = Set.of(CoexistencePair.of("a:ctrlk", "b:k"));
        assertEquals(0, CoexistenceFilter.countResolvedConflictPairs(List.of(ctrlK, bareK), existing));
        CoexistenceFilter.Binding sameSourceSoft = new CoexistenceFilter.Binding("a:ctrlk2", "g1",
                List.of(k, "key.keyboard.left.control"), "ctrl+k", false, true, "modA");
        assertEquals(0, CoexistenceFilter.countResolvedConflictPairs(List.of(ctrlK, sameSourceSoft), Set.of()));
    }

    @Test
    void zhTwHasNoSimplifiedResidue() throws Exception {
        Map<String, String> tw = loadLocale("zh_tw.json");
        List<String> bannedWords = List.of("静默", "空闲", "额外", "修饰", "之间", "潜在", "识別", "辅助", "影响", "原来的");
        String bannedChars = "静闲额饰间潜识辅响来暂内环两语组键开关启录读写设认尝项";
        for (var e : tw.entrySet()) {
            for (String w : bannedWords) {
                assertFalse(e.getValue().contains(w), "simplified word in zh_tw " + e.getKey() + ": " + e.getValue());
            }
            for (int i = 0; i < bannedChars.length(); i++) {
                assertFalse(e.getValue().indexOf(bannedChars.charAt(i)) >= 0,
                        "simplified char " + bannedChars.charAt(i) + " in zh_tw " + e.getKey() + ": " + e.getValue());
            }
        }
    }
}
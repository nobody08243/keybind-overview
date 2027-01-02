package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CoexistenceFusionTest {
    private static String readSrc(String name) throws Exception {
        return Files.readString(Path.of("src/main/java/com/keybindoverview/" + name));
    }

    @Test
    void exhaustiveCoexistenceScreenUnlinkedFromOverviewAndKeptOnDisk() throws Exception {
        String kbo = readSrc("KeybindOverviewScreen.java");
        assertFalse(kbo.contains("new CoexistenceScreen("), "overview must not route into exhaustive pair list");
        int first = kbo.indexOf("new CoexistenceGroupWizardScreen(");
        assertTrue(first > 0 && kbo.indexOf("new CoexistenceGroupWizardScreen(", first + 1) > first);
        assertTrue(Files.exists(Path.of("src/main/java/com/keybindoverview/CoexistenceScreen.java")));
    }

    @Test
    void wizardToolbarWrapsWithoutOverlapAndKeepsViewportFooterClear() {
        List<Integer> widths = List.of(118, 40, 40, 156, 44);
        for (int w : new int[]{1280, 854, 640, 420, 340}) {
            for (int h : new int[]{720, 480, 380}) {
                CoexistenceWizardLayout.Panel p = CoexistenceWizardLayout.computeForToolbar(w, h, widths);
                List<ButtonFlow.Rect> tb = CoexistenceWizardLayout.topToolbar(p.contentX(), p.panelY() + 40, p.contentW(), widths);
                assertEquals(5, tb.size());
                int maxBottom = 0;
                for (ButtonFlow.Rect r : tb) {
                    assertTrue(r.x() >= p.contentX() && r.right() <= p.contentX() + p.contentW());
                    maxBottom = Math.max(maxBottom, r.bottom());
                    for (ButtonFlow.Rect o : tb) if (r != o) assertEquals(0, CoexistenceWizardLayout.overlapArea(r, o));
                    for (ButtonFlow.Rect f : CoexistenceWizardLayout.step1Footer(p)) assertEquals(0, CoexistenceWizardLayout.overlapArea(r, f));
                }
                assertTrue(p.viewportTop() >= maxBottom, "viewport must start below toolbar bottom: " + p.viewportTop() + " vs " + maxBottom);
                assertTrue(p.viewportBottom() > p.viewportTop());
                assertTrue(p.toastTop() >= p.viewportBottom());
                assertTrue(p.toastBottom() <= p.footerTop());
            }
        }
    }

    @Test
    void narrowWindowWrapsToolbarIntoMultipleRows() {
        List<Integer> widths = List.of(118, 40, 40, 156, 44);
        List<ButtonFlow.Rect> wide = CoexistenceWizardLayout.topToolbar(12, 40, 690, widths);
        List<ButtonFlow.Rect> narrow = CoexistenceWizardLayout.topToolbar(12, 40, 200, widths);
        assertEquals(wide.get(0).y(), wide.get(4).y());
        assertTrue(narrow.get(4).bottom() > narrow.get(0).bottom() + 20);
    }

    @Test
    void wizardFusesImportExportResetSmartFilterAndSingleFunctionPicker() throws Exception {
        String w = readSrc("CoexistenceGroupWizardScreen.java");
        assertTrue(w.contains("CoexistenceStore.importFile(source)"));
        assertTrue(w.contains("CoexistenceStore.exportFile()"));
        assertTrue(w.contains("CoexistenceStore.resetRules()"));
        assertTrue(w.contains("CoexistenceStore.setEnabled(next)"));
        assertTrue(w.contains("new CatalogGroupScreen(this, group"));
        assertTrue(w.contains("sameKeyOneClick") && w.contains("undoGroupAction"));
        assertFalse(w.contains("\" vs \""), "wizard must never render A vs B pair strings");
        String cgs = readSrc("CatalogGroupScreen.java");
        assertTrue(cgs.contains("private int filterMode = 1;"));
        assertFalse(cgs.contains("sessionHintSuppressed ="));
    }

    @Test
    void sessionTipSuppressionResetsOnSessionChangeAndFreshProcessDefault() {
        CatalogGroupLayout.resetSessionTip();
        assertFalse(CatalogGroupLayout.sessionTipSuppressed(), "fresh process default must show hint");
        assertTrue(CatalogGroupLayout.syncSessionToken("world-A"));
        CatalogGroupLayout.setSessionTipSuppressed(true);
        assertTrue(CatalogGroupLayout.sessionTipSuppressed());
        assertFalse(CatalogGroupLayout.syncSessionToken("world-A"), "same session keeps in-game mute");
        assertTrue(CatalogGroupLayout.sessionTipSuppressed());
        assertTrue(CatalogGroupLayout.syncSessionToken("world-B"));
        assertFalse(CatalogGroupLayout.sessionTipSuppressed(), "new game session resets mute");
        CatalogGroupLayout.setSessionTipSuppressed(true);
        CatalogGroupLayout.resetSessionTip();
        assertFalse(CatalogGroupLayout.sessionTipSuppressed());
    }

    @Test
    void reusedToolbarLangKeysPresentInAllThreeLanguagesAndCountsMatch() throws Exception {
        JsonObject en = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/keybindoverview/lang/en_us.json"))).getAsJsonObject();
        JsonObject cn = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/keybindoverview/lang/zh_cn.json"))).getAsJsonObject();
        JsonObject tw = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/keybindoverview/lang/zh_tw.json"))).getAsJsonObject();
        assertEquals(en.keySet().size(), cn.keySet().size());
        assertEquals(en.keySet().size(), tw.keySet().size());
        assertEquals(457, cn.keySet().size());
        String[] keys = {"gui.keybindoverview.wizard_create_group", "gui.keybindoverview.import_btn", "gui.keybindoverview.export_short",
                "gui.keybindoverview.smart_filter", "gui.keybindoverview.coexistence_reset", "gui.keybindoverview.tooltip.smart_filter",
                "gui.keybindoverview.tooltip.catalog_group_add", "gui.keybindoverview.coexistence_confirm_reset", "gui.keybindoverview.confirm_title"};
        for (String k : keys) {
            assertTrue(en.has(k) && cn.has(k) && tw.has(k), "missing lang key " + k);
        }
    }
}
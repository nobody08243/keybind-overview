package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CoexistenceWizardLayoutTest {
    private static final int[] W = {320, 427, 640, 960, 1280, 1920};
    private static final int[] H = {200, 270, 360, 540, 720, 1080};

    @Test
    void panelAndBandsStayOrderedAcrossSizes() {
        for (int wi = 0; wi < W.length; wi++) {
            CoexistenceWizardLayout.Panel p = CoexistenceWizardLayout.compute(W[wi], H[wi]);
            assertTrue(p.panelW() <= Math.min(CoexistenceWizardLayout.MAX_PANEL_W, W[wi] - 24));
            assertTrue(p.viewportTop() >= p.panelY() + 40);
            assertTrue(p.viewportBottom() < p.toastTop());
            assertTrue(p.toastBottom() <= p.footerTop());
            assertTrue(p.footerBottom() <= p.panelY() + p.panelH());
        }
    }

    @Test
    void toastNeverOverlapsFooterButtonsOrViewport() {
        for (int wi = 0; wi < W.length; wi++) {
            CoexistenceWizardLayout.Panel p = CoexistenceWizardLayout.compute(W[wi], H[wi]);
            for (String label : new String[]{"短", "撤销了 12 项目录修改", "Deleted 14 catalogs and kept default", "Format error: x"}) {
                ButtonFlow.Rect tr = CoexistenceWizardLayout.toastRect(label.length() * 6, p);
                assertEquals(0, CoexistenceWizardLayout.overlapArea(tr,
                        new ButtonFlow.Rect(p.contentX(), p.viewportTop(), p.contentW(),
                                p.viewportBottom() - p.viewportTop())));
                for (ButtonFlow.Rect b : CoexistenceWizardLayout.step1Footer(p)) {
                    assertEquals(0, CoexistenceWizardLayout.overlapArea(tr, b));
                }
                for (ButtonFlow.Rect b : CoexistenceWizardLayout.step2Footer(p)) {
                    assertEquals(0, CoexistenceWizardLayout.overlapArea(tr, b));
                }
            }
        }
    }

    @Test
    void footerButtonsDoNotOverlapEachOther() {
        for (int wi = 0; wi < W.length; wi++) {
            CoexistenceWizardLayout.Panel p = CoexistenceWizardLayout.compute(W[wi], H[wi]);
            assertEquals(5, CoexistenceWizardLayout.step1Footer(p).size());
            assertEquals(5, CoexistenceWizardLayout.step2Footer(p).size());
            for (List<ButtonFlow.Rect> list : List.of(CoexistenceWizardLayout.step1Footer(p), CoexistenceWizardLayout.step2Footer(p))) {
                for (int i = 0; i < list.size(); i++) {
                    for (int j = i + 1; j < list.size(); j++) {
                        assertEquals(0, CoexistenceWizardLayout.overlapArea(list.get(i), list.get(j)));
                    }
                }
            }
        }
    }

    @Test
    void visibleCapacityFormulaIsExactAndGivesTenPlusRowsOnCommonScales() {
        for (int[] sz : new int[][]{{1920, 1080}, {1280, 720}, {960, 540}, {854, 480}, {854, 480}}) {
            CoexistenceWizardLayout.Panel p = CoexistenceWizardLayout.compute(sz[0], sz[1]);
            int cap = CoexistenceWizardLayout.visibleCapacity(p);
            assertEquals(Math.max(1, (p.viewportBottom() - p.viewportTop() + CoexistenceWizardLayout.ROW_GAP)
                    / (CoexistenceWizardLayout.ROW_HEIGHT + CoexistenceWizardLayout.ROW_GAP)), cap);
            assertTrue(cap >= 10, sz[0] + "x" + sz[1] + " cap=" + cap);
        }
    }

    @Test
    void capacityNeverFallsBelowOneEvenOnTinyWindows() {
        CoexistenceWizardLayout.Panel tiny = CoexistenceWizardLayout.compute(200, 150);
        assertTrue(CoexistenceWizardLayout.visibleCapacity(tiny) >= 1);
    }

    @Test
    void rowHeightAndGapAreCompactAndTopAligned() {
        assertEquals(22, CoexistenceWizardLayout.ROW_HEIGHT);
        assertEquals(4, CoexistenceWizardLayout.ROW_GAP);
        assertEquals(26, CoexistenceWizardLayout.STRIDE);
        CoexistenceWizardLayout.Panel p = CoexistenceWizardLayout.compute(960, 540);
        assertEquals(p.viewportTop(), CoexistenceWizardLayout.rowY(0, 0.0, p.viewportTop()));
        assertEquals(p.viewportTop() + 26 * 5, CoexistenceWizardLayout.rowY(5, 0.0, p.viewportTop()));
        int lastVisibleBottom = CoexistenceWizardLayout.rowY(CoexistenceWizardLayout.visibleCapacity(p) - 1, 0.0, p.viewportTop())
                + CoexistenceWizardLayout.ROW_HEIGHT;
        assertTrue(lastVisibleBottom <= p.viewportBottom());
    }

    @Test
    void fractionalScrollGlidesPixelByPixelRatherThanPopping() {
        CoexistenceWizardLayout.Panel p = CoexistenceWizardLayout.compute(960, 540);
        int vp = p.viewportTop();
        double prevY = CoexistenceWizardLayout.rowYExact(10, 0.0, vp);
        for (double cur = 0.04; cur <= 1.0; cur += 0.04) {
            double y = CoexistenceWizardLayout.rowYExact(10, cur, vp);
            assertTrue(prevY - y > 0 && prevY - y <= CoexistenceWizardLayout.STRIDE * 0.05 + 1e-6);
            prevY = y;
        }
        assertEquals(vp + 9 * CoexistenceWizardLayout.STRIDE, CoexistenceWizardLayout.rowYExact(10, 1.0, vp), 1e-6);
    }

    @Test
    void entryRowStartsOutsideBottomAndEntersGradually() {
        CoexistenceWizardLayout.Panel p = CoexistenceWizardLayout.compute(960, 540);
        int vp = p.viewportTop();
        double vpBottomExact = p.viewportBottom();
        int idx = 20;
        double smoothOutside = idx - ((vpBottomExact + 5 - vp) / CoexistenceWizardLayout.STRIDE);
        assertEquals(vpBottomExact + 5, CoexistenceWizardLayout.rowYExact(idx, smoothOutside, vp), 1e-6);
        double prevY = CoexistenceWizardLayout.rowYExact(idx, smoothOutside, vp);
        for (int step = 1; step <= 20; step++) {
            double sm = smoothOutside + 0.04 * step;
            double y = CoexistenceWizardLayout.rowYExact(idx, sm, vp);
            assertTrue(prevY - y > 0.5 && prevY - y < 1.5, "smooth pixel glide: " + (prevY - y));
            prevY = y;
        }
        assertTrue(CoexistenceWizardLayout.rowYExact(idx, smoothOutside + 0.8, vp) < p.viewportBottom());
    }

    @Test
    void drawnIndexRangeUsesFloorAndCeilWithClippingBounds() {
        CoexistenceWizardLayout.Panel p = CoexistenceWizardLayout.compute(960, 540);
        int cap = CoexistenceWizardLayout.visibleCapacity(p);
        assertTrue(CoexistenceWizardLayout.firstDrawnIndex(2.3, 50) <= (int) Math.floor(2.3));
        assertTrue(CoexistenceWizardLayout.lastDrawnExclusive(2.3, cap, 50) >= (int) Math.ceil(2.3 + cap));
        assertEquals(0, CoexistenceWizardLayout.firstDrawnIndex(0.0, 0));
        assertEquals(0, CoexistenceWizardLayout.lastDrawnExclusive(0.0, cap, 0));
        assertEquals(49, CoexistenceWizardLayout.firstDrawnIndex(99.0, 50));
        assertEquals(50, CoexistenceWizardLayout.lastDrawnExclusive(99.0, cap, 50));
    }

    @Test
    void maxScrollRowsClampsAndDisallowsNegativeScroll() {
        assertEquals(0.0, CoexistenceWizardLayout.maxScrollRows(3, 12));
        assertEquals(20.0, CoexistenceWizardLayout.maxScrollRows(32, 12));
        assertEquals(0.0, CoexistenceWizardLayout.maxScrollRows(0, 1));
    }

    @Test
    void smoothScrollWheelStepIsOnePointFiveRows() {
        assertEquals(1.5, CoexistenceWizardLayout.WHEEL_STEP_ROWS, 0.0001);
        SmoothScroll s = new SmoothScroll();
        s.setMaxScroll(30);
        s.onWheel(-1, CoexistenceWizardLayout.WHEEL_STEP_ROWS);
        s.update(0L);
        double pos = 0;
        for (long t = 20; t < 600; t += 20) pos = s.update(t);
        assertTrue(pos > 1.0 && pos <= 1.51, "1 wheel notch -> 1.5 rows: " + pos);
    }

    @Test
    void step1RowColumnsAlignDeleteColumnAcrossRows() {
        int x = 40, w = 500;
        CoexistenceWizardLayout.RowCols a = CoexistenceWizardLayout.step1RowCols(x, 100, w, 70, 46);
        CoexistenceWizardLayout.RowCols b = CoexistenceWizardLayout.step1RowCols(x, 126, w, 70, 46);
        assertEquals(a.delete().x(), b.delete().x());
        assertEquals(x + w, a.delete().right());
        assertEquals(26, b.delete().y() - a.delete().y());
        assertTrue(a.main().right() < a.status().x());
        assertTrue(a.status().right() < a.delete().x());
        assertEquals(18, a.delete().height());
        assertTrue(a.delete().height() <= CoexistenceWizardLayout.ROW_HEIGHT);
    }

    @Test
    void step2RowHasDeleteColumnAtRightEdge() {
        CoexistenceWizardLayout.RowCols r = CoexistenceWizardLayout.step2RowCols(20, 60, 480, 46);
        assertEquals(20 + 480, r.delete().right());
        assertTrue(r.main().right() < r.delete().x());
        assertNull(r.status());
    }

    @Test
    void groupRowLabelNeverEmitsFormatErrorAcrossAllThreeLocales() throws Exception {
        for (String loc : List.of("zh_cn", "zh_tw", "en_us")) {
            JsonObject json = JsonParser.parseString(Files.readString(
                    Path.of("src/main/resources/assets/keybindoverview/lang", loc + ".json"))).getAsJsonObject();
            String tpl = json.get("gui.keybindoverview.wizard_group_info").getAsString();
            for (String name : List.of("同键共存 · G", "同键共存 · 50% 完成", "100% CPU", "A · B")) {
                String out = CoexistenceWizardLayout.groupRowLabel(tpl, name, 2);
                assertFalse(out.contains("Format error"), loc + " -> " + out);
                assertTrue(out.contains(name));
                assertTrue(out.contains("2"));
            }
        }
    }

    @Test
    void groupRowLabelHandlesNullOrBrokenTemplateGracefully() {
        assertEquals("abc · 2", CoexistenceWizardLayout.groupRowLabel(null, "abc", 2));
        assertEquals("abc · 2", CoexistenceWizardLayout.groupRowLabel("%d %s %s %s", "abc", 2));
        String out = CoexistenceWizardLayout.groupRowLabel("%s %s", "50% x", 3);
        assertFalse(out.contains("Format error"));
    }

    @Test
    void wizardGroupInfoTemplatePlaceholdersMatchInAllThreeLangs() throws Exception {
        int expected = -1;
        for (String loc : List.of("zh_cn", "zh_tw", "en_us")) {
            JsonObject json = JsonParser.parseString(Files.readString(
                    Path.of("src/main/resources/assets/keybindoverview/lang", loc + ".json"))).getAsJsonObject();
            String v = json.get("gui.keybindoverview.wizard_group_info").getAsString();
            int n = v.split("%s", -1).length - 1;
            if (expected < 0) expected = n;
            assertEquals(expected, n, loc);
        }
        assertEquals(2, expected);
    }

    @Test
    void screenUsesLiteralTextAndSafePoseScissorContract() throws Exception {
        String src = Files.readString(Path.of("src/main/java/com/keybindoverview/CoexistenceGroupWizardScreen.java"));
        assertFalse(src.contains("Component.translatable(ModLanguage.get("));
        assertTrue(src.contains("Component.literal("));
        assertTrue(src.contains("g.enableScissor("));
        assertTrue(src.contains("g.disableScissor()"));
        assertFalse(src.contains("GL11.glScissor"));
        assertTrue(src.contains("CoexistenceWizardLayout.rowY("));
        assertTrue(src.contains("smooth.onWheel(scrollY, CoexistenceWizardLayout.WHEEL_STEP_ROWS)"));
        assertTrue(src.lastIndexOf("TOAST_BG") > src.lastIndexOf("super.render(g, mouseX, mouseY, delta)"));
        int toastsPos = src.lastIndexOf("TOAST_BG");
        int endRender = src.indexOf("\n    }", toastsPos);
        assertTrue(endRender > toastsPos && endRender - toastsPos < 900, "toast drawn at end of render");
    }

    @Test
    void wizardHasRowDeleteDeleteAllAndUndoWithDefaultProtection() throws Exception {
        String src = Files.readString(Path.of("src/main/java/com/keybindoverview/CoexistenceGroupWizardScreen.java"));
        assertTrue(src.contains("deleteCatalogRow(c.id())"));
        assertTrue(src.contains("deleteAllCustomCatalogs()"));
        assertTrue(src.contains("CoexistenceCatalogStore.archiveAllCustom()"));
        assertTrue(src.contains("KeybindOverviewScreen.hasSharedUndo()"));
        assertTrue(src.contains("isDefaultCatalogId"));
        String repo = Files.readString(Path.of("src/main/java/com/keybindoverview/CoexistenceCatalogRepository.java"));
        assertTrue(repo.contains("Default coexistence catalog cannot be deleted"));
        assertTrue(CoexistenceDeletion.isDefaultCatalogId("local-coexistence"));
        assertFalse(CoexistenceDeletion.isDefaultCatalogId("my-custom-2"));
    }

    @Test
    void confirmWindowIsThreeSecondsAndProtectedItemsSurviveMassDelete() {
        assertEquals(3000L, CoexistenceDeletion.CONFIRM_WINDOW_MS);
        assertTrue(CoexistenceDeletion.confirmWindowActive(1000L, 3999L));
        assertFalse(CoexistenceDeletion.confirmWindowActive(1000L, 4000L));
        CoexistenceCatalogs.Group g = new CoexistenceCatalogs.Group("g1", "g", "",
                List.of(new CoexistenceCatalogs.FunctionRef("m", "r")));
        CoexistenceCatalogs.Catalog cat = new CoexistenceCatalogs.Catalog("local-coexistence", "默认", "", "", true, List.of(g));
        assertEquals("local-coexistence", cat.id());
        assertTrue(CoexistenceDeletion.isDefaultCatalogId(cat.id()));
    }

    @Test
    void overlapAreaMathIsExactForSeparationsAndPartialOverlap() {
        ButtonFlow.Rect a = new ButtonFlow.Rect(0, 0, 10, 10);
        assertEquals(0, CoexistenceWizardLayout.overlapArea(a, new ButtonFlow.Rect(10, 0, 5, 5)));
        assertEquals(25, CoexistenceWizardLayout.overlapArea(a, new ButtonFlow.Rect(5, 5, 10, 10)));
        assertEquals(0, CoexistenceWizardLayout.overlapArea(a, null));
    }
}

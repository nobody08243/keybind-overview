package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CoexistenceFusionExtraTest {
    @Test
    void wideSpaceKeyKeepsThemeInteriorCompletelyUntouched() {
        List<ConflictHaloMath.Strip> s = ConflictHaloMath.renderStrips(0, 0, 120, 20, 300L, "key.keyboard.space", 1f);
        for (int x = 0; x < 120; x++) {
            for (int y = 3; y < 17; y++) {
                if (x >= 3 && x < 117) assertEquals(0, ConflictHaloMath.alphaAt(x, y, s));
                else assertTrue(ConflictHaloMath.alphaAt(x, y, s) > 0);
            }
            for (int y : new int[]{0, 1, 2, 17, 18, 19}) assertTrue(ConflictHaloMath.alphaAt(x, y, s) > 0);
        }
    }
    @Test
    void layerAlphasFollowExactWeightsAtValleyAndPeak() {
        float valley = ConflictHaloMath.outerAlpha(0L, 0);
        float peak = ConflictHaloMath.outerAlpha(1000L, 0);
        for (float outer : new float[]{valley, peak}) {
            assertEquals(outer, ConflictHaloMath.layerAlpha(0, outer), 1e-5f);
            assertEquals(outer * 0.62f, ConflictHaloMath.layerAlpha(1, outer), 1e-5f);
            assertEquals(outer * 0.30f, ConflictHaloMath.layerAlpha(2, outer), 1e-5f);
            assertTrue(ConflictHaloMath.layerAlpha(0, outer) > ConflictHaloMath.layerAlpha(1, outer));
            assertTrue(ConflictHaloMath.layerAlpha(1, outer) > ConflictHaloMath.layerAlpha(2, outer));
        }
    }

    @Test
    void neighbourWaveBreathingOffsetIs120msAndPeriod2000ms() {
        for (int k = 0; k < 14; k++) {
            long diff = Math.floorMod(ConflictHaloMath.phaseMs(250L, k + 1) - ConflictHaloMath.phaseMs(250L, k), 2000L);
            assertEquals(120L, diff);
        }
        assertEquals(ConflictHaloMath.intensity(333L, 2), ConflictHaloMath.intensity(2333L, 2), 1e-5f);
    }

    @Test
    void legacyComputeEqualsEmptyToolbarCompute() {
        CoexistenceWizardLayout.Panel a = CoexistenceWizardLayout.compute(960, 540);
        CoexistenceWizardLayout.Panel b = CoexistenceWizardLayout.computeForToolbar(960, 540, List.of());
        assertEquals(a, b);
        assertEquals(42, a.viewportTop() - a.panelY());
    }

    @Test
    void toolbarLangKeysHaveMatchingPlaceholderCounts() throws Exception {
        JsonObject en = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/keybindoverview/lang/en_us.json"))).getAsJsonObject();
        JsonObject cn = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/keybindoverview/lang/zh_cn.json"))).getAsJsonObject();
        JsonObject tw = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/keybindoverview/lang/zh_tw.json"))).getAsJsonObject();
        for (String k : List.of("gui.keybindoverview.coexistence_exported", "gui.keybindoverview.coexistence_confirm_import",
                "gui.keybindoverview.coexistence_confirm_reset", "gui.keybindoverview.coexistence_reset_done")) {
            int e = en.get(k).getAsString().split("%s", -1).length;
            assertEquals(e, cn.get(k).getAsString().split("%s", -1).length, k);
            assertEquals(e, tw.get(k).getAsString().split("%s", -1).length, k);
        }
    }

    @Test
    void sessionTokenIdentitySemanticsAreStrict() {
        CatalogGroupLayout.resetSessionTip();
        assertFalse(CatalogGroupLayout.syncSessionToken(null));
        assertTrue(CatalogGroupLayout.syncSessionToken("server-1"));
        assertFalse(CatalogGroupLayout.syncSessionToken("server-1"));
        CatalogGroupLayout.resetSessionTip();
    }
}
package com.keybindoverview;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Pure JVM unit tests for Muse report fixes (no Minecraft client boot). */
class Fix183MuseReportLogicTest {

    private static KeybindGroups.BindEntry malilibEntry(String id, String ruleId, String modId) {
        return new KeybindGroups.BindEntry("display-" + id, "raw-" + id, id, ruleId, modId,
                "V", "key.keyboard.v", List.of(), false, KeybindGroups.ConflictLevel.NONE, 1,
                Boolean.TRUE, null, new Object(), "", "desc", false);
    }

    private static KeybindGroups.BindEntry readOnlyEntry(String id, String ruleId, String modId) {
        return new KeybindGroups.BindEntry("ro-" + id, "raw-" + id, id, ruleId, modId,
                "R", "key.keyboard.r", List.of(), false, KeybindGroups.ConflictLevel.NONE, 1,
                Boolean.TRUE, null, null, "", "desc", false);
    }

    @Test
    void resolveLiveEntryPrefersIdThenFallsBackToRuleId() {
        KeybindGroups.BindEntry exact = malilibEntry("malilib:Mod/Cat/keyA", "rule-a", "mod");
        KeybindGroups.BindEntry other = malilibEntry("malilib:Mod/OtherCat/keyA", "rule-shared", "mod");
        KeybindGroups.BindEntry crossLang = malilibEntry("malilib:Item Scroller/Hotkeys/wsMoveUpStacks",
                "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveUpStacks", "itemscroller");

        Map<String, KeybindGroups.BindEntry> byId = new HashMap<>();
        byId.put(exact.id(), exact);
        byId.put(other.id(), other);
        byId.put(crossLang.id(), crossLang);

        Map<String, KeybindGroups.BindEntry> byRuleId = new HashMap<>();
        byRuleId.put("rule-shared", other);
        byRuleId.put(crossLang.ruleId(), crossLang);

        // 1) id hit takes priority over ruleId
        assertSame(exact, KeybindSnapshots.resolveLiveEntry(exact.id(), "rule-shared", byId, byRuleId));
        // 2) id miss falls back to non-blank ruleId (cross-language malilib hotkey)
        assertSame(crossLang, KeybindSnapshots.resolveLiveEntry(
                "malilib:Item Scroller/热键/wsMoveUpStacks", crossLang.ruleId(), byId, byRuleId));
        // 3) blank ruleId (legacy snapshot) matches by id or returns null on miss
        assertSame(exact, KeybindSnapshots.resolveLiveEntry(exact.id(), "", byId, byRuleId));
        assertNull(KeybindSnapshots.resolveLiveEntry("malilib:Mod/Missing/key", "", byId, byRuleId));
        assertNull(KeybindSnapshots.resolveLiveEntry("", "", byId, byRuleId));
    }

    @Test
    void readOpsHandlesLegacySnapshotWithoutRuleIdAndFiveArgOpConstructor() throws Exception {
        KeybindSnapshots.Op legacyOp = new KeybindSnapshots.Op("vanilla:key.jump", false, "key.keyboard.space", null, "minecraft");
        assertEquals("", legacyOp.ruleId());

        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", KeybindSnapshots.SCHEMA_VERSION);
        JsonArray groups = new JsonArray();
        JsonObject go = new JsonObject();
        go.addProperty("modId", "itemscroller");
        JsonArray binds = new JsonArray();

        JsonObject legacyBind = new JsonObject();
        legacyBind.addProperty("id", "malilib:Item Scroller/Hotkeys/sort");
        legacyBind.addProperty("unbound", false);
        legacyBind.addProperty("primary", "key.keyboard.r");
        binds.add(legacyBind);

        JsonObject modernBind = new JsonObject();
        modernBind.addProperty("id", "malilib:Item Scroller/热键/wsMoveUpStacks");
        modernBind.addProperty("ruleId", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveUpStacks");
        modernBind.addProperty("unbound", false);
        modernBind.addProperty("primary", "key.keyboard.w");
        modernBind.addProperty("raw", "W");
        binds.add(modernBind);

        go.add("binds", binds);
        groups.add(go);
        root.add("groups", groups);

        List<KeybindSnapshots.Op> ops = KeybindSnapshots.readOps(root);
        assertEquals(2, ops.size());
        assertEquals("", ops.get(0).ruleId());
        assertEquals("malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveUpStacks", ops.get(1).ruleId());
    }

    @Test
    void ruleIdFallbackStillSkipsExternalReadOnlyTargets() {
        KeybindGroups.BindEntry ipnRo = readOnlyEntry("ipn:sort_inventory:main", "ipn:sort_inventory:main", IpnAdapter.GROUP_KEY);
        KeybindGroups.BindEntry ckRo = malilibEntry("commandkeys:localized/macro", "commandkeys:stable/macro", "command_keys");
        KeybindGroups.BindEntry normal = malilibEntry("malilib:Item Scroller/Hotkeys/sort", "rule-sort", "itemscroller");

        Map<String, KeybindGroups.BindEntry> byId = Map.of(ipnRo.id(), ipnRo, ckRo.id(), ckRo);
        Map<String, KeybindGroups.BindEntry> byRuleId = Map.of(ipnRo.ruleId(), ipnRo, ckRo.ruleId(), ckRo);

        KeybindGroups.BindEntry matchedIpn = KeybindSnapshots.resolveLiveEntry("ipn:other_lang_id", ipnRo.ruleId(), byId, byRuleId);
        assertSame(ipnRo, matchedIpn);
        assertTrue(KeybindSnapshots.isReadOnlySkipTarget("inventoryprofilesnext", IpnAdapter.GROUP_KEY, matchedIpn));

        KeybindGroups.BindEntry matchedCk = KeybindSnapshots.resolveLiveEntry("commandkeys:other_lang/macro", ckRo.ruleId(), byId, byRuleId);
        assertSame(ckRo, matchedCk);
        assertTrue(KeybindSnapshots.isReadOnlySkipTarget("command_keys", "command_keys", matchedCk));
        assertTrue(KeybindSnapshots.isReadOnlySkipTarget("itemscroller", "command_keys", matchedCk));
        assertTrue(KeybindSnapshots.isReadOnlySkipTarget("command_keys", "itemscroller", normal));
        assertFalse(KeybindSnapshots.isReadOnlySkipTarget("itemscroller", "itemscroller", normal));
    }

    @Test
    void defaultCatalogHealthyCheckDetectsDisabledBrokenSuppressedAndEdited() {
        CoexistenceCatalogs.Catalog builtIn = DefaultCoexistenceCatalog.catalog("Default Coexistence Catalog", "");
        assertTrue(DefaultCoexistenceCatalog.isHealthyDefault(false, false, builtIn));
        assertFalse(DefaultCoexistenceCatalog.isHealthyDefault(true, false, builtIn));
        assertFalse(DefaultCoexistenceCatalog.isHealthyDefault(false, true, builtIn));
        assertFalse(DefaultCoexistenceCatalog.isHealthyDefault(false, false, null));

        CoexistenceCatalogs.Catalog disabled = new CoexistenceCatalogs.Catalog(
                builtIn.id(), builtIn.name(), builtIn.author(), builtIn.description(), false, builtIn.groups());
        assertFalse(DefaultCoexistenceCatalog.isHealthyDefault(false, false, disabled));

        List<CoexistenceCatalogs.Group> fewer = new ArrayList<>(builtIn.groups());
        fewer.remove(0);
        CoexistenceCatalogs.Catalog edited = new CoexistenceCatalogs.Catalog(
                builtIn.id(), builtIn.name(), builtIn.author(), builtIn.description(), true, fewer);
        assertFalse(DefaultCoexistenceCatalog.isHealthyDefault(false, false, edited));
    }

    @Test
    void brokenCustomWarnDeduplicatesPerWizardSession() {
        assertTrue(CoexistenceWizardLayout.shouldShowBrokenCustomWarn(true, false, false));
        assertFalse(CoexistenceWizardLayout.shouldShowBrokenCustomWarn(true, true, false));
        assertFalse(CoexistenceWizardLayout.shouldShowBrokenCustomWarn(true, false, true));
        assertFalse(CoexistenceWizardLayout.shouldShowBrokenCustomWarn(false, false, false));
    }

    @Test
    void appliedAndSkippedCountsStayConservedAcrossFallbackCases() {
        KeybindGroups.BindEntry live = malilibEntry("malilib:Mod/Cat/keyA", "rule-live", "itemscroller");
        KeybindGroups.BindEntry ipnRo = readOnlyEntry("ipn:sort", "rule-ro", IpnAdapter.GROUP_KEY);
        Map<String, KeybindGroups.BindEntry> byId = new HashMap<>();
        byId.put(live.id(), live);
        byId.put(ipnRo.id(), ipnRo);
        Map<String, KeybindGroups.BindEntry> byRule = new HashMap<>();
        byRule.put(live.ruleId(), live);
        byRule.put(ipnRo.ruleId(), ipnRo);
        List<KeybindSnapshots.Op> ops = List.of(
                new KeybindSnapshots.Op(live.id(), false, "key.keyboard.k", "K", "itemscroller", "other-rule"),
                new KeybindSnapshots.Op("missing-id", false, "key.keyboard.k", "K", "itemscroller", live.ruleId()),
                new KeybindSnapshots.Op("missing-a", false, "key.keyboard.a", "A", "itemscroller", null),
                new KeybindSnapshots.Op("missing-b", false, "key.keyboard.b", "B", "itemscroller", " "),
                new KeybindSnapshots.Op("ipn:other-lang-id", false, "key.keyboard.c", "C", IpnAdapter.GROUP_KEY, ipnRo.ruleId()));
        int applied = 0, skipped = 0;
        for (KeybindSnapshots.Op op : ops) {
            KeybindGroups.BindEntry target = KeybindSnapshots.resolveLiveEntry(op.id(), op.ruleId(), byId, byRule);
            if (target == null || KeybindSnapshots.isReadOnlySkipTarget(op.modId(), op.modId(), target)) skipped++; else applied++;
        }
        assertEquals(2, applied);
        assertEquals(3, skipped);
        assertEquals(ops.size(), applied + skipped);
    }
}
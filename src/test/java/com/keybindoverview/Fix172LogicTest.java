package com.keybindoverview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Fix172LogicTest {
    private static CoexistenceCatalogs.Group group(String id, String name) {
        return new CoexistenceCatalogs.Group(id, name, "", List.of(
                new CoexistenceCatalogs.FunctionRef("moda", "a"),
                new CoexistenceCatalogs.FunctionRef("moda", "b")));
    }

    private static CoexistenceCatalogs.Catalog catalog(CoexistenceCatalogs.Group... gs) {
        return new CoexistenceCatalogs.Catalog("cat", "Cat", "", "", true, List.of(gs));
    }

    @Test void temporaryPathHasRandomSuffixPerCall() {
        Path target = Path.of("config", "keybindoverview.json");
        Path a = JsonFileLimits.temporaryPathFor(target);
        Path b = JsonFileLimits.temporaryPathFor(target);
        assertNotEquals(a, b);
        assertEquals(target.getParent(), a.getParent());
        assertTrue(a.getFileName().toString().startsWith("keybindoverview.json."));
        assertTrue(a.getFileName().toString().endsWith(".tmp"));
    }

    @Test void externalResetOnlyWhenPreviouslyLoadedFileDisappears() {
        assertTrue(KeybindConfigParser.isExternalReset(true, false));
        assertFalse(KeybindConfigParser.isExternalReset(false, false));
        assertFalse(KeybindConfigParser.isExternalReset(true, true));
        assertFalse(KeybindConfigParser.isExternalReset(false, true));
    }

    @Test void unknownFieldsKeptNormallyButOversizedPadDropped() {
        JsonObject base = new JsonObject();
        base.addProperty("myNote", "keepme");
        base.addProperty("pad", "x".repeat(70000));
        String out = KeybindConfigParser.buildConfigJson(base, true, false, false, null, null, false, null);
        JsonObject parsed = JsonParser.parseString(out).getAsJsonObject();
        assertEquals("keepme", parsed.get("myNote").getAsString());
        assertFalse(parsed.has("pad"));
        String salvaged = KeybindConfigParser.buildConfigJson(base, true, false, false, null, null, true, null);
        JsonObject sp = JsonParser.parseString(salvaged).getAsJsonObject();
        assertFalse(sp.has("myNote"));
        assertFalse(sp.has("pad"));
    }

    @Test void duplicateGroupNamesDetectedAndDistinguishedUniquely() {
        CoexistenceCatalogs.Group g1 = group("aaaa1111", "Dup");
        CoexistenceCatalogs.Group g2 = group("bbbb1111", "dup");
        CoexistenceCatalogs.Group g3 = group("cccc1111", "Other");
        CoexistenceCatalogs.Catalog c = catalog(g1, g2, g3);
        assertTrue(CoexistenceGroupEdits.nameTakenByOther(c, group("zzzz9999", " DUP ")));
        assertFalse(CoexistenceGroupEdits.nameTakenByOther(catalog(g1, g3), group("aaaa1111", "Dup")));
        assertFalse(CoexistenceGroupEdits.nameTakenByOther(c, group("zzzz9999", "Fresh")));
        List<CoexistenceCatalogs.Group> all = List.of(g1, g2, g3);
        String n1 = CoexistenceGroupEdits.distinctGroupName(all, g1);
        String n2 = CoexistenceGroupEdits.distinctGroupName(all, g2);
        assertNotEquals(n1, n2);
        assertEquals("Other", CoexistenceGroupEdits.distinctGroupName(all, g3));
    }

    @Test void coexistenceLevelLabelKeysAreLocalizedKeys() {
        assertEquals("gui.keybindoverview.coexistence_level_hard", CoexistenceRules.levelLabelKey("HARD"));
        assertEquals("gui.keybindoverview.coexistence_level_potential", CoexistenceRules.levelLabelKey("potential"));
        assertEquals("gui.keybindoverview.coexistence_level_soft", CoexistenceRules.levelLabelKey("SOFT"));
    }

    @Test void toolbarRow1KeepsFilterSlotBetweenSearchAndKeyboard() {
        MainToolbarLayout.Layout l = MainToolbarLayout.compute(20, 400, 240, 20, 4, 0.44,
                new double[]{30, 90, 60}, new double[]{30, 30, 30, 30, 40, 40, 30}, 60);
        assertEquals(4, l.row1().size());
        MainToolbarLayout.Rect search = l.row1().get(0);
        MainToolbarLayout.Rect filter = l.row1().get(1);
        MainToolbarLayout.Rect keyboard = l.row1().get(2);
        assertTrue(filter.width() > 0);
        assertFalse(filter.overlaps(search));
        assertFalse(filter.overlaps(keyboard));
        assertTrue(keyboard.x() > filter.x());
    }
}
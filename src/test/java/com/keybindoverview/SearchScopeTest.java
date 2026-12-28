package com.keybindoverview;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SearchScopeTest {
    @Test
    void modSearchUsesOnlyGroupIdentityNotEntryOrKeyText() {
        KeybindGroups.Group litematica = new KeybindGroups.Group(
                "litematica", "Litematica", List.of(), false);
        KeybindGroups.Group other = new KeybindGroups.Group(
                "other", "Another Mod", List.of(), false);
        assertTrue(SearchUtil.matchesGroup("litematica", litematica));
        assertFalse(SearchUtil.matchesGroup("easyPlace", litematica),
                "an action name is not a mod name");
        assertFalse(SearchUtil.matchesGroup("key.mouse.right", other));
        assertFalse(SearchUtil.matchesGroup("use", other));
        assertTrue(SearchUtil.matchesGroup("another", other));
    }
}

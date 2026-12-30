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

    @Test
    void modMenuStyleMatchingNormalizesCaseSpacesHyphensAndUnderscores() {
        KeybindGroups.Group itemScroller = new KeybindGroups.Group(
                "itemscroller", "Item Scroller", List.of(), false);
        KeybindGroups.Group printer = new KeybindGroups.Group(
                "litematica-printer", "Litematica-Printer", List.of(), false);
        for (String query : List.of("item scroller", "ITEMSCROLLER", "item-scroller",
                "item_scroller", "Scroller", "tem scroll")) {
            assertTrue(SearchUtil.matchesGroup(query, itemScroller), query);
        }
        assertTrue(SearchUtil.matchesGroup("litematica printer", printer));
        assertTrue(SearchUtil.matchesGroup("LITEMATICA-PRINTER", printer));
        assertTrue(SearchUtil.matchesGroup("i", itemScroller), "single-letter substring search");
        assertFalse(SearchUtil.matchesGroup("easyPlace", itemScroller));
        assertFalse(SearchUtil.matchesGroup("not installed", itemScroller));
        assertFalse(SearchUtil.matchesGroup("   ", itemScroller));
    }

    @Test
    void normalizedQueryIsStillRestrictedToModIdentity() {
        KeybindGroups.Group replay = new KeybindGroups.Group(
                "replaymod", "Replay Mod", List.of(), false);
        assertTrue(SearchUtil.matchesGroup("replay-mod", replay));
        assertTrue(SearchUtil.matchesGroup("replay mod", replay));
        assertFalse(SearchUtil.matchesGroup("Alt+I", replay));
    }

    @Test
    void entrySearchHandlesFormattingCodesCommentsAndKeys() {
        KeybindGroups.BindEntry entry = new KeybindGroups.BindEntry(
                "§e轻松放置", "easyPlace", "malilib:litematica/easyPlace", "malilib:litematica/easyPlace",
                "litematica", "V", "key.keyboard.v", List.of(), false,
                KeybindGroups.ConflictLevel.NONE, 1, Boolean.TRUE, null, null, "",
                "§7快速放置投影中的方块", false);
        KeybindGroups.Group group = new KeybindGroups.Group("litematica", "Litematica", List.of(entry), false);
        assertEquals(2, SearchUtil.entryQuality("轻松放置", entry, group));
        assertEquals(2, SearchUtil.entryQuality("qsfz", entry, group));
        assertEquals(2, SearchUtil.entryQuality("投影", entry, group));
        assertEquals(2, SearchUtil.entryQuality("v", entry, group));
        assertEquals(0, SearchUtil.entryQuality("不相关词", entry, group));
        assertTrue(SearchUtil.matchesGroup("§eLitematica", new KeybindGroups.Group("litematica", "§eLitematica", List.of(), false)));
    }
}

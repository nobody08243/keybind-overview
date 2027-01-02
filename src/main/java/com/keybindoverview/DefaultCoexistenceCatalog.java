package com.keybindoverview;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Built-in default coexistence catalog content (29 low-risk coexistence pairs). */
public final class DefaultCoexistenceCatalog {
    public static final String DEFAULT_ID = "local-coexistence";
    private DefaultCoexistenceCatalog() {}

    public static List<CoexistenceCatalogs.Group> groups() {
        List<CoexistenceCatalogs.Group> list = new ArrayList<>();
        add(list, "vanilla-debug-overlay", "F3调试屏与修饰键", "同为F3同一按压", "minecraft", "vanilla:key.debug.overlay", "minecraft", "vanilla:key.debug.modifier");
        add(list, "vanilla-debug-chat", "F3+T与聊天", "F3+T不开聊天", "minecraft", "vanilla:key.debug.reloadResourcePacks", "minecraft", "vanilla:key.chat");
        add(list, "vanilla-debug-advancements", "F3+L与进度", "F3+L不开进度", "minecraft", "vanilla:key.debug.profiling", "minecraft", "vanilla:key.advancements");
        add(list, "vanilla-debug-social", "F3+P与社交", "F3+P不开社交", "minecraft", "vanilla:key.debug.focusPause", "minecraft", "vanilla:key.socialInteractions");
        add(list, "vanilla-debug-quickactions", "F3+G与快捷操作", "F3+G不开快捷操作", "minecraft", "vanilla:key.debug.showChunkBorders", "minecraft", "vanilla:key.quickActions");
        add(list, "vanilla-debug-crash-copy", "F3+C复制与崩溃", "短按复制长按崩溃原版同键", "minecraft", "vanilla:key.debug.crash", "minecraft", "vanilla:key.debug.copyLocation");
        add(list, "vanilla-gamemode-spectator-shader", "F3+F4与旁观着色器", "模式切换需权限", "minecraft", "vanilla:key.debug.switchGameMode", "minecraft", "vanilla:key.toggleSpectatorShaderEffects");
        add(list, "creative-save-spectator-outline", "创造保存工具栏与旁观高亮", "创造/旁观互斥", "minecraft", "vanilla:key.saveToolbarActivator", "minecraft", "vanilla:key.spectatorOutlines");
        add(list, "creative-load-spectator-outline", "创造加载工具栏与旁观高亮", "创造/旁观互斥", "minecraft", "vanilla:key.loadToolbarActivator", "minecraft", "vanilla:key.spectatorOutlines");
        add(list, "creative-save-spectator-shader", "创造保存工具栏与旁观着色器", "创造/旁观互斥", "minecraft", "vanilla:key.saveToolbarActivator", "minecraft", "vanilla:key.toggleSpectatorShaderEffects");
        add(list, "creative-load-spectator-shader", "创造加载工具栏与旁观着色器", "创造/旁观互斥", "minecraft", "vanilla:key.loadToolbarActivator", "minecraft", "vanilla:key.toggleSpectatorShaderEffects");
        add(list, "itemscroller-wsmoveupstacks-forward", "ItemScroller W上移整组与前进", "容器GUI vs 游戏内移动", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveUpStacks", "minecraft", "vanilla:key.forward");
        add(list, "itemscroller-wsmoveupmatching-forward", "ItemScroller W上移匹配与前进", "容器GUI vs 游戏内移动", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveUpMatching", "minecraft", "vanilla:key.forward");
        add(list, "itemscroller-wsmoveupleaveone-forward", "ItemScroller W上移留一与前进", "容器GUI vs 游戏内移动", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveUpLeaveOne", "minecraft", "vanilla:key.forward");
        add(list, "itemscroller-wsmoveupsingle-forward", "ItemScroller W上移单个与前进", "容器GUI vs 游戏内移动", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveUpSingle", "minecraft", "vanilla:key.forward");
        add(list, "itemscroller-wsmovedownstacks-back", "ItemScroller S下移整组与后退", "容器GUI vs 游戏内移动", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveDownStacks", "minecraft", "vanilla:key.back");
        add(list, "itemscroller-wsmovedownmatching-back", "ItemScroller S下移匹配与后退", "容器GUI vs 游戏内移动", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveDownMatching", "minecraft", "vanilla:key.back");
        add(list, "itemscroller-wsmovedownleaveone-back", "ItemScroller S下移留一与后退", "容器GUI vs 游戏内移动", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveDownLeaveOne", "minecraft", "vanilla:key.back");
        add(list, "itemscroller-wsmovedownsingle-back", "ItemScroller S下移单个与后退", "容器GUI vs 游戏内移动", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/wsMoveDownSingle", "minecraft", "vanilla:key.back");
        add(list, "itemscroller-recipeview-left", "配方界面与左移", "合成GUI vs 游戏内", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/recipeView", "minecraft", "vanilla:key.left");
        add(list, "itemscroller-sort-forward", "整理背包与前进", "容器GUI vs 游戏内（默认R无同键，预置豁免）", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/sortInventory", "minecraft", "vanilla:key.forward");
        add(list, "itemscroller-slotdebug-f3i", "槽位调试与F3+I", "GUI vs 游戏内调试", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/slotDebug", "minecraft", "vanilla:key.debug.copyRecreateCommand");
        add(list, "itemscroller-crafteverything-f3c", "正常合成与F3+C", "合成GUI vs 游戏内", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/craftEverything", "minecraft", "vanilla:key.debug.copyLocation");
        add(list, "itemscroller-masscraft-f3c", "喷射合成与F3+C", "合成GUI vs 游戏内", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/massCraft", "minecraft", "vanilla:key.debug.copyLocation");
        add(list, "itemscroller-masscrafttoggle-masscraft", "喷射开关与喷射触发", "游戏内开关 vs GUI执行", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/massCraftToggle", "itemscroller", "malilib:Item Scroller/itemscroller.hotkeys.category.hotkeys/massCraft");
        add(list, "ipn-sort-tweakermore-autoclean", "IPN整理与Tweakermore自动清空", "GUI整理 vs 游戏内开关", "inventoryprofilesnext", "ipn:sort_inventory:main", "tweakermore", "malilib:TweakerMore/tweakermore.hotkeys.category.main/autoCleanContainer");
        add(list, "ipn-moveall-prevprofile", "IPN移动全部与上一档案", "GUI vs 游戏内", "inventoryprofilesnext", "ipn:move_all_items:main", "inventoryprofilesnext", "ipn:prev_profile:main");
        add(list, "ipn-sortcolumns-nextprofile", "IPN按列整理与下一档案", "GUI vs 游戏内", "inventoryprofilesnext", "ipn:sort_inventory_in_columns:main", "inventoryprofilesnext", "ipn:next_profile:main");
        add(list, "tweakermore-copydata-ipn-applyprofile", "Tweakermore复制数据与IPN应用档案", "GUI复制 vs 游戏内", "tweakermore", "malilib:TweakerMore/tweakermore.hotkeys.category.main/copyItemDataToClipBoard", "inventoryprofilesnext", "ipn:apply_profile:main");
        return List.copyOf(list);
    }

    private static void add(List<CoexistenceCatalogs.Group> list, String id, String name, String desc,
                            String modA, String kbA, String modB, String kbB) {
        list.add(new CoexistenceCatalogs.Group(id, name, desc, List.of(
                new CoexistenceCatalogs.FunctionRef(modA, kbA),
                new CoexistenceCatalogs.FunctionRef(modB, kbB))));
    }

    public static CoexistenceCatalogs.Catalog catalog(String name, String description) {
        return new CoexistenceCatalogs.Catalog(DEFAULT_ID, name, "Keybind Overview", description, true, groups());
    }

    public static CoexistenceCatalogs.Catalog catalog() {
        return catalog(ModLanguage.get("gui.keybindoverview.default_catalog_name"),
                "");
    }

    public static String defaultJson() {
        return CoexistenceCatalogs.write(catalog());
    }

    private static final Map<String, String[]> GROUP_NAME_I18N = new LinkedHashMap<>();
    static {
        // Order matches groups(); each entry is {zh_tw, en_us} (zh_cn comes from groups()).
        String[][] t = {
            {"F3調試屏與修飾鍵", "F3 Debug Screen & Modifiers"},
            {"F3+T與聊天", "F3+T & Chat"},
            {"F3+L與進度", "F3+L & Advancements"},
            {"F3+P與社交", "F3+P & Social Interactions"},
            {"F3+G與快捷操作", "F3+G & Quick Actions"},
            {"F3+C複製與崩潰", "F3+C Copy & Crash"},
            {"F3+F4與旁觀著色器", "F3+F4 & Spectator Shader"},
            {"創造保存工具欄與旁觀高亮", "Creative Save Toolbar & Spectator Outlines"},
            {"創造載入工具欄與旁觀高亮", "Creative Load Toolbar & Spectator Outlines"},
            {"創造保存工具欄與旁觀著色器", "Creative Save Toolbar & Spectator Shader"},
            {"創造載入工具欄與旁觀著色器", "Creative Load Toolbar & Spectator Shader"},
            {"ItemScroller W上移整組與前進", "ItemScroller W Move Up Stacks & Forward"},
            {"ItemScroller W上移匹配與前進", "ItemScroller W Move Up Matching & Forward"},
            {"ItemScroller W上移留一與前進", "ItemScroller W Move Up Leave One & Forward"},
            {"ItemScroller W上移單個與前進", "ItemScroller W Move Up Single & Forward"},
            {"ItemScroller S下移整組與後退", "ItemScroller S Move Down Stacks & Back"},
            {"ItemScroller S下移匹配與後退", "ItemScroller S Move Down Matching & Back"},
            {"ItemScroller S下移留一與後退", "ItemScroller S Move Down Leave One & Back"},
            {"ItemScroller S下移單個與後退", "ItemScroller S Move Down Single & Back"},
            {"配方介面與左移", "Recipe View & Move Left"},
            {"整理背包與前進", "Sort Inventory & Move Forward"},
            {"槽位調試與F3+I", "Slot Debug & F3+I"},
            {"正常合成與F3+C", "Craft Everything & F3+C"},
            {"噴射合成與F3+C", "Mass Craft & F3+C"},
            {"噴射開關與噴射觸發", "Mass Craft Toggle & Mass Craft"},
            {"IPN整理與Tweakermore自動清空", "IPN Sort & TweakerMore Auto Clean"},
            {"IPN移動全部與上一檔案", "IPN Move All & Previous Profile"},
            {"IPN按列整理與下一檔案", "IPN Sort Columns & Next Profile"},
            {"Tweakermore複製數據與IPN應用檔案", "Tweakermore Copy Data & IPN Apply Profile"}
        };
        List<CoexistenceCatalogs.Group> base = groups();
        for (int i = 0; i < base.size() && i < t.length; i++) {
            GROUP_NAME_I18N.put(base.get(i).id(), t[i]);
        }
    }

    public static String defaultGroupLangKey(String groupId) {
        return groupId != null && GROUP_NAME_I18N.containsKey(groupId)
                ? "gui.keybindoverview.default_group." + groupId : null;
    }

    /** True only when name equals the built-in initial name in any of the three bundled languages. */
    public static boolean isDefaultName(String groupId, String name) {
        if (groupId == null || name == null || !GROUP_NAME_I18N.containsKey(groupId)) return false;
        String[] tr = GROUP_NAME_I18N.get(groupId);
        if (name.equals(tr[0]) || name.equals(tr[1])) return true;
        for (CoexistenceCatalogs.Group g : groups()) {
            if (g.id().equals(groupId) && name.equals(g.name())) return true;
        }
        String key = defaultGroupLangKey(groupId);
        try {
            String loc = ModLanguage.get(key);
            if (loc != null && !loc.isBlank() && !loc.equals(key) && name.equals(loc)) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    /** Display-only localization: custom player names pass through unchanged; nothing is written to disk. */
    public static String displayName(String groupId, String currentName) {
        String locale = "zh_cn";
        try { locale = ModLanguage.currentId(); } catch (Throwable ignored) { }
        return displayName(groupId, currentName, locale, key -> {
            try { return ModLanguage.get(key); } catch (Throwable t) { return null; }
        });
    }

    public static String displayName(String groupId, String currentName, String locale, Function<String, String> translator) {
        if (!isDefaultName(groupId, currentName)) return currentName;
        String key = defaultGroupLangKey(groupId);
        if (translator != null) {
            try {
                String v = translator.apply(key);
                if (v != null && !v.isBlank() && !v.equals(key)) return v;
            } catch (Throwable ignored) { }
        }
        String[] tr = GROUP_NAME_I18N.get(groupId);
        String loc = locale == null ? "zh_cn" : locale.toLowerCase(java.util.Locale.ROOT);
        if (loc.startsWith("en")) return tr[1];
        if (loc.startsWith("zh_tw") || loc.startsWith("zh_hk")) return tr[0];
        for (CoexistenceCatalogs.Group g : groups()) {
            if (g.id().equals(groupId)) return g.name();
        }
        return currentName;
    }

    /** True when two names for the same built-in group are both bundled default names (or identical). */
    public static boolean sameDefaultGroupName(String groupId, String a, String b) {
        if (java.util.Objects.equals(a, b)) return true;
        return isDefaultName(groupId, a) && isDefaultName(groupId, b);
    }

    /** Content equality for reset idempotency (ignores translated catalog metadata). */
    public static boolean sameGroups(List<CoexistenceCatalogs.Group> a) {
        List<CoexistenceCatalogs.Group> b = groups();
        if (a == null || a.size() != b.size()) return false;
        for (int i = 0; i < b.size(); i++) {
            CoexistenceCatalogs.Group x = a.get(i), y = b.get(i);
            if (!x.id().equals(y.id()) || !sameDefaultGroupName(x.id(), x.name(), y.name()) || !x.functions().equals(y.functions())) return false;
        }
        return true;
    }

    /** True only when the default catalog is intact, unsuppressed, enabled, and matches built-in groups. */
    public static boolean isHealthyDefault(boolean broken, boolean suppressed, CoexistenceCatalogs.Catalog current) {
        return !broken && !suppressed && current != null && current.enabled() && sameGroups(current.groups());
    }
}

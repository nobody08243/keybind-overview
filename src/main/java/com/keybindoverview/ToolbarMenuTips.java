package com.keybindoverview;

import java.util.List;

/** Pure mapping and hover lifecycle for per-item toolbar dropdown tooltips. */
public final class ToolbarMenuTips {
    private ToolbarMenuTips() {}

    public static final String TIP_EXPORT_SNAPSHOT = "gui.keybindoverview.tooltip.export";
    public static final String TIP_PRESETS = "gui.keybindoverview.tooltip.profiles";
    public static final String TIP_COLORBLIND = "gui.keybindoverview.tooltip.colorblind";
    public static final String TIP_GROUP_WIZARD = "gui.keybindoverview.tooltip.menu_coexistence_item";
    public static final String TIP_GROUP_CUSTOM = "gui.keybindoverview.tooltip.custom_group";
    public static final String TIP_COEXISTENCE = "gui.keybindoverview.tooltip.menu_coexistence_item";

    public static List<String> menuIds() {
        return List.of("io", "groups");
    }

    public static List<String> labelKeysForMenu(String menuId) {
        if ("io".equals(menuId)) {
            return List.of("gui.keybindoverview.export_snapshot",
                    "gui.keybindoverview.presets_short",
                    "gui.keybindoverview.colorblind_short");
        }
        if ("groups".equals(menuId)) {
            return List.of("gui.keybindoverview.menu_coexistence", "gui.keybindoverview.menu_custom_group");
        }
        return List.of();
    }

    public static List<String> tooltipKeysForMenu(String menuId) {
        if ("io".equals(menuId)) return List.of(TIP_EXPORT_SNAPSHOT, TIP_PRESETS, TIP_COLORBLIND);
        if ("groups".equals(menuId)) return List.of(TIP_COEXISTENCE, TIP_GROUP_CUSTOM);
        return List.of();
    }

    public static String tooltipKeyForLabel(String labelKey) {
        for (String menu : menuIds()) {
            List<String> labels = labelKeysForMenu(menu);
            int i = labels.indexOf(labelKey);
            if (i >= 0) return tooltipKeysForMenu(menu).get(i);
        }
        return null;
    }

    /** Tracks the single active row tooltip; cleared on menu close, outside move, or row switch. */
    public static final class HoverState {
        private int hoveredIndex = -1;
        private String tooltipKey;

        public int hoveredIndex() { return hoveredIndex; }
        public String tooltipKey() { return tooltipKey; }

        public void update(boolean menuOpen, List<MainToolbarLayout.Rect> rects,
                           List<String> tipKeys, double mx, double my) {
            clear();
            if (!menuOpen || rects == null || tipKeys == null) return;
            int idx = MainToolbarLayout.itemIndexAt(rects, mx, my);
            if (idx >= 0 && idx < tipKeys.size() && tipKeys.get(idx) != null && !tipKeys.get(idx).isBlank()) {
                hoveredIndex = idx;
                tooltipKey = tipKeys.get(idx);
            }
        }

        public void clear() {
            hoveredIndex = -1;
            tooltipKey = null;
        }
    }
}

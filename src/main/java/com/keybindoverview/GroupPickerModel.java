package com.keybindoverview;

import java.util.List;

/** Pure helpers for GroupPickerScreen current-group marker and selected row index. */
public final class GroupPickerModel {
    private GroupPickerModel() {}

    public static String currentGroupKey(List<String> groupKeys, List<List<String>> idsPerGroup, String entryId) {
        if (entryId == null || groupKeys == null || idsPerGroup == null) return null;
        for (int i = 0; i < groupKeys.size() && i < idsPerGroup.size(); i++) {
            List<String> ids = idsPerGroup.get(i);
            if (ids != null && ids.contains(entryId)) return groupKeys.get(i);
        }
        return null;
    }

    public static int selectedIndex(List<String> groupKeys, String currentGroupKey) {
        if (groupKeys != null && currentGroupKey != null) {
            for (int i = 0; i < groupKeys.size(); i++) if (currentGroupKey.equals(groupKeys.get(i))) return i;
        }
        return -1;
    }
}
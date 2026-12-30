package com.keybindoverview;

import java.util.HashSet;
import java.util.Set;

/**
 * Session-scoped UI state so closing and reopening Keybind Overview keeps the user's
 * search query, filter mode, hide-unbound toggle, collapsed groups and keyboard layout.
 */
public final class SessionState {

    public static String searchQuery = "";
    /** 0 = all, 1 = default, 2 = modified, 3 = conflicts. */
    public static int filterMode = 0;
    /**
     * Off by default: hiding unbound entries silently removed ~2/3 of every mod's list
     * (and made whole all-unbound groups unreachable even when searching the mod name).
     */
    public static boolean hideUnbound = false;
    public static final Set<String> collapsed = new HashSet<>();
    public static KeybindLayout.LayoutMode layoutMode = KeybindLayout.LayoutMode.FULL;
    /** Runtime-only mouse signals; never persisted as a claim about physical hardware. */
    public static final MouseButtonState mouseButtons = new MouseButtonState();
    public static boolean freeKeysOnly = false;
    /**
     * Entry ids that must stay visible even while "hide unbound" is on - an entry that was
     * just unbound should not vanish under the cursor.
     */
    public static final Set<String> forceShow = new HashSet<>();
    /**
     * Entry ids that must stay in the result regardless of query/filters - used after a
     * regroup so the moved entry does not silently drop out of the current search.
     */
    public static final Set<String> pinned = new HashSet<>();

    /** Keyboard-legend locks survive view switches and resizes for this game session. */
    private static final Set<String> keyboardGroupLocks = new HashSet<>();

    /** Toggles one group only and returns its new locked state. */
    public static boolean toggleKeyboardGroupLock(String groupKey) {
        if (groupKey == null || groupKey.isBlank()) return false;
        if (!keyboardGroupLocks.add(groupKey)) {
            keyboardGroupLocks.remove(groupKey);
            return false;
        }
        return true;
    }

    public static boolean isKeyboardGroupLocked(String groupKey) {
        return groupKey != null && keyboardGroupLocks.contains(groupKey);
    }

    public static Set<String> keyboardGroupLocks() {
        return Set.copyOf(keyboardGroupLocks);
    }

    /** Drops only locks for mods that are no longer present; other locks stay independent. */
    public static void retainKeyboardGroupLocks(Set<String> presentGroups) {
        keyboardGroupLocks.retainAll(presentGroups);
    }

    private SessionState() {}
}

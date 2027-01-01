package com.keybindoverview;

/**
 * Pure Esc layering policy: one Esc press resolves only the highest active layer.
 * Order: toolbar dropdown > modal tip overlay > key capture > key-find filter > screen back.
 * Final back targets the screen real parent (Mod Menu parent, or null for the game).
 */
public final class EscNavigation {
    public enum Step { CLOSE_MENU, CLOSE_TIP, CANCEL_CAPTURE, EXIT_FIND, CLOSE_SCREEN }

    private EscNavigation() {}

    public static Step resolve(boolean menuOpen, boolean tipShowing, boolean capturing,
                               boolean findMode, boolean searchFocused) {
        if (menuOpen) return Step.CLOSE_MENU;
        if (tipShowing) return Step.CLOSE_TIP;
        if (capturing) return Step.CANCEL_CAPTURE;
        if (findMode && !searchFocused) return Step.EXIT_FIND;
        return Step.CLOSE_SCREEN;
    }
}
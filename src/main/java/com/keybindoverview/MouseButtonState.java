package com.keybindoverview;

import java.util.HashSet;
import java.util.Set;

/**
 * Session-latched mouse capabilities from reliable runtime signals only: an actual GLFW
 * button event or an existing binding. No OS/hardware enumeration and no fabricated input.
 */
public final class MouseButtonState {
    private final Set<Integer> knownButtons = new HashSet<>();
    private boolean sideButtonsDetected;

    public void noteButton(int buttonCode) {
        if (buttonCode < 0) return;
        knownButtons.add(buttonCode);
        if (isSideButton(buttonCode)) sideButtonsDetected = true;
    }

    public void noteBindings(Iterable<String> saveKeys) {
        if (saveKeys == null) return;
        for (String saveKey : saveKeys) {
            int button = buttonCode(saveKey);
            if (button >= 0) noteButton(button);
        }
    }

    public boolean hasSideButtons() {
        return sideButtonsDetected;
    }

    public boolean isKnown(int buttonCode) {
        return knownButtons.contains(buttonCode);
    }

    /** GLFW codes 3..7 correspond to Minecraft key.mouse.4 through key.mouse.8. */
    public static boolean isSideButton(int buttonCode) {
        return buttonCode >= 3 && buttonCode <= 7;
    }

    /** Numeric Minecraft mouse names use buttonCode + 1; left/right/middle are named. */
    public static int buttonCode(String saveKey) {
        if (saveKey == null) return -1;
        return switch (saveKey) {
            case "key.mouse.left" -> 0;
            case "key.mouse.right" -> 1;
            case "key.mouse.middle" -> 2;
            default -> {
                if (!saveKey.startsWith("key.mouse.")) yield -1;
                try {
                    int number = Integer.parseInt(saveKey.substring("key.mouse.".length()));
                    yield number >= 4 ? number - 1 : -1;
                } catch (NumberFormatException ignored) {
                    yield -1;
                }
            }
        };
    }
}

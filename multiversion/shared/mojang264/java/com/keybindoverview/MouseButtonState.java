package com.keybindoverview;

/**
 * Session-latched standard side-button presence from reliable runtime signals only: an
 * actual GLFW M4/M5 event or an existing M4/M5 binding. No OS/hardware enumeration.
 */
public final class MouseButtonState {
    private boolean sideButtonsDetected;

    public void noteButton(int buttonCode) {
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

    /** Only GLFW codes 3 and 4 are the standard Back (M4) and Forward (M5) buttons. */
    public static boolean isSideButton(int buttonCode) {
        return buttonCode == 3 || buttonCode == 4;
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

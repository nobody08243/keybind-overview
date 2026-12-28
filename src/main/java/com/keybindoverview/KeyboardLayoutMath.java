package com.keybindoverview;

/** Pure geometry for the keyboard screen, kept separate so resizing rules can be unit-tested. */
final class KeyboardLayoutMath {
    static final int CONTENT_MAX_W = Ui.WIDE + 120;
    static final int MOUSE_BODY_W = 52;
    static final int MOUSE_BODY_H = 84;
    /** Compact body-only and body-plus-thumb-rest reservations. */
    static final int PLAIN_MOUSE_AREA_W = 56;
    static final int SIDE_MOUSE_AREA_W = 68;

    private KeyboardLayoutMath() {}

    static int contentWidth(int screenWidth) {
        return Math.max(160, Math.min(CONTENT_MAX_W, screenWidth - 2 * Ui.S8));
    }

    static int legendHeight(int rows, int screenHeight) {
        int rowStep = rows >= 3 ? 12 : 14;
        int visibleRowLimit = screenHeight >= 260 ? 3 : 2;
        int wanted = 18 + Math.max(1, rows) * rowStep;
        int maximum = 18 + visibleRowLimit * rowStep;
        return Math.max(46, Math.min(maximum, wanted));
    }

    static int mouseAreaWidth(boolean sideButtons) {
        return sideButtons ? SIDE_MOUSE_AREA_W : PLAIN_MOUSE_AREA_W;
    }

    static int keyUnit(int contentWidth, int availableHeight, double maxUnits, int rowCount,
                       boolean sideButtons) {
        double byWidth = (contentWidth - 24 - mouseAreaWidth(sideButtons)) / Math.max(1.0, maxUnits);
        double byHeight = availableHeight / (double) Math.max(1, rowCount);
        return (int) Math.max(8, Math.min(48, Math.min(byWidth, byHeight)));
    }

    static int mouseX(int contentX, int contentWidth) {
        return contentX + contentWidth - MOUSE_BODY_W;
    }

    static int sideButtonX(int mouseX) {
        return mouseX - Math.round(MOUSE_BODY_W * 0.28f);
    }
}

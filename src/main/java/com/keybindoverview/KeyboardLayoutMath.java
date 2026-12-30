package com.keybindoverview;

/** Pure geometry for the keyboard screen, kept separate so resizing rules can be unit-tested. */
final class KeyboardLayoutMath {
    static final int CONTENT_MAX_W = Ui.WIDE + 180;
    static final int MOUSE_BODY_W = 52;
    static final int MOUSE_BODY_H = 84;
    /** Compact body-only and body-plus-thumb-rest reservations. */
    static final int PLAIN_MOUSE_AREA_W = 56;
    static final int SIDE_MOUSE_AREA_W = 68;

    /** Stable logical rectangle used for both rendering and mouse hit testing. */
    record Rect(int x0, int y0, int x1, int y1) {}

    static Rect keyRect(int boardX, int boardY, int unit, int rowHeight, int rowIndex,
                        double unitX, KeybindLayout.Key key) {
        int x = (int) (boardX + unitX * unit);
        int y = boardY + rowIndex * rowHeight;
        int width = Math.max(4, (int) (key.widthUnits() * unit) - 2);
        int height = Math.max(4, (int) (key.heightUnits() * rowHeight) - 2);
        return new Rect(x, y, x + width, y + height);
    }

    /** Only the keyboard entrance clock is scaled; press/hover/exit channels are independent. */
    static long entranceTime(long originalMs) {
        return Math.round(originalMs * 0.8);
    }

    private KeyboardLayoutMath() {}

    static int contentWidth(int screenWidth) {
        return Math.max(160, Math.min(CONTENT_MAX_W, screenWidth - 2 * Ui.S8));
    }

    static int legendHeight(int rows, int availableHeight) {
        int rowStep = rows >= 3 ? 12 : 14;
        int wanted = 18 + Math.max(1, rows) * rowStep;
        int visibleRows = Math.max(1, (availableHeight - 18) / rowStep);
        int maximum = 18 + visibleRows * rowStep;
        return Math.max(30, Math.min(wanted, Math.min(Math.max(30, availableHeight), maximum)));
    }


    /** Fits measured button labels without overlap; the returned positions use these widths. */
    static int[] fitButtonWidths(int[] desired, int totalWidth, int gap, int preferredMinimum) {
        int[] widths = desired.clone();
        int available = Math.max(widths.length, totalWidth - gap * Math.max(0, widths.length - 1));
        int sum = 0;
        for (int width : desired) sum += Math.max(1, width);
        if (sum <= available) return widths;
        int minimum = Math.max(1, Math.min(preferredMinimum, available / Math.max(1, widths.length)));
        int assigned = 0;
        for (int i = 0; i < widths.length; i++) {
            widths[i] = Math.max(minimum, (int) ((long) Math.max(1, desired[i]) * available / sum));
            assigned += widths[i];
        }
        while (assigned > available) {
            int widest = 0;
            for (int i = 1; i < widths.length; i++) if (widths[i] > widths[widest]) widest = i;
            if (widths[widest] <= 1) break;
            widths[widest]--;
            assigned--;
        }
        for (int i = 0; assigned < available; i = (i + 1) % widths.length) {
            widths[i]++;
            assigned++;
        }
        return widths;
    }

    static int mouseAreaWidth(boolean sideButtons) {
        return sideButtons ? SIDE_MOUSE_AREA_W : PLAIN_MOUSE_AREA_W;
    }

    static int keyUnit(int contentWidth, int availableHeight, double maxUnits, int rowCount,
                       boolean sideButtons) {
        double byWidth = (contentWidth - 16 - mouseAreaWidth(sideButtons)) / Math.max(1.0, maxUnits);
        double byHeight = availableHeight / (double) Math.max(1, rowCount);
        return (int) Math.max(8, Math.min(52, Math.min(byWidth, byHeight)));
    }

    static int mouseX(int contentX, int contentWidth) {
        return contentX + contentWidth - MOUSE_BODY_W;
    }

    static int sideButtonX(int mouseX) {
        return mouseX - Math.round(MOUSE_BODY_W * 0.28f);
    }

    /** Topmost hit box index for a point, or -1; boxes are {x0,y0,x1,y1}. */
    public static int hitBoxIndex(java.util.List<int[]> boxes, double mx, double my) {
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (b.length >= 4 && mx >= b[0] && mx < b[2] && my >= b[1] && my < b[3]) return i;
        }
        return -1;
    }
}

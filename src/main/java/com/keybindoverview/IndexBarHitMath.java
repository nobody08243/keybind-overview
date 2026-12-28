package com.keybindoverview;

/** Exact hit testing for the mod index, with a separate narrow mod-name tooltip target. */
public final class IndexBarHitMath {
    private static final double NAME_TOOLTIP_WIDTH_FRACTION = 0.60;
    private static final double NAME_TOOLTIP_VERTICAL_PADDING = 1.0;

    private IndexBarHitMath() {}

    /** Whole visible item target used by clicking; intentionally independent of tooltip hover. */
    public static int indexAt(double mouseX, double mouseY,
                              int left, int right, int top, int rowHeight,
                              int visibleRows, int scroll, int itemCount) {
        if (rowHeight <= 0 || visibleRows <= 0 || itemCount <= 0) return -1;
        if (mouseX < left || mouseX >= right || mouseY < top) return -1;
        int row = (int) ((mouseY - top) / rowHeight);
        if (row < 0 || row >= visibleRows) return -1;
        int index = scroll + row;
        return index >= 0 && index < itemCount ? index : -1;
    }

    /**
     * Tooltip target for the fixed, visible name viewport. Long names use the whole clipping
     * viewport before narrowing to its middle 60%; short names use their actual centered text
     * width. Neither target follows the marquee's moving glyphs.
     */
    public static boolean nameTextAt(double mouseX, double mouseY,
                                     int left, int right, int textWidth,
                                     int rowTop, int rowHeight, int fontHeight) {
        int viewportWidth = right - left;
        if (viewportWidth <= 0 || textWidth <= 0 || rowHeight <= 0 || fontHeight <= 0) return false;
        int visibleTextWidth = Math.min(viewportWidth, textWidth);
        double centerX = left + viewportWidth / 2.0;
        double halfWidth = Math.max(0.5, visibleTextWidth * NAME_TOOLTIP_WIDTH_FRACTION / 2.0);
        if (mouseX < centerX - halfWidth || mouseX >= centerX + halfWidth) return false;
        double textTop = rowTop + (rowHeight - fontHeight) / 2.0;
        double textBottom = textTop + fontHeight;
        return mouseY >= textTop - NAME_TOOLTIP_VERTICAL_PADDING
                && mouseY < textBottom + NAME_TOOLTIP_VERTICAL_PADDING;
    }
}

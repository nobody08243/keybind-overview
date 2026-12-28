package com.keybindoverview;

/** Exact hit testing for the mod index: only visible, existing label rows are interactive. */
public final class IndexBarHitMath {
    private IndexBarHitMath() {}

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
}

package com.keybindoverview;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/** Pure geometry contract for row-end delete buttons and coexistence bottom bars. */
public final class CoexistenceFooterLayout {
    private CoexistenceFooterLayout() {}

    /** Bottom gap leaves room for hotbar hints and the transient status pill. */
    public static final int FOOTER_BOTTOM_MARGIN = 56;

    /** Top Y of a two-row footer (btnH height, gap between rows) sitting above the bottom margin. */
    public static int twoRowFooterTop(int screenHeight, int btnH, int gap) {
        return screenHeight - FOOTER_BOTTOM_MARGIN - (2 * btnH + gap);
    }

    /**
     * Five wizard step-2 footer buttons in fixed order:
     * [prev, createGroup, sameKey] on row 1 and [undo, deleteAll] on row 2.
     */
    public static List<ButtonFlow.Rect> wizardStep2Footer(int x, int contentW, int topY, int btnH, int gap) {
        int w = Math.max(60, contentW);
        List<ButtonFlow.Rect> out = new ArrayList<>();
        out.addAll(rowRects(x, w, topY, btnH, gap, 3));
        out.addAll(rowRects(x, w, topY + btnH + gap, btnH, gap, 2));
        return out;
    }

    /** Equal-width row of n buttons spanning the exact content width. */
    public static List<ButtonFlow.Rect> rowRects(int x, int contentW, int topY, int btnH, int gap, int count) {
        List<ButtonFlow.Rect> out = new ArrayList<>();
        if (count <= 0) return out;
        int w = Math.max(20, contentW);
        int unit = Math.max(1, (w - gap * (count - 1)) / count);
        int cx = x;
        for (int i = 0; i < count; i++) {
            int bw = i == count - 1 ? Math.max(1, x + w - cx) : Math.min(unit, Math.max(1, x + w - cx));
            out.add(new ButtonFlow.Rect(cx, topY, bw, btnH));
            cx += bw + gap;
        }
        return out;
    }

    /** Row-end delete button pinned to the right inside the row rectangle. */
    public static ButtonFlow.Rect rowDeleteRect(int rowX, int rowY, int rowW, int rowH, int btnW, int rightPad) {
        int delH = Math.max(12, Math.min(18, rowH - 2));
        int bw = Math.max(4, Math.min(btnW, rowW - Math.max(0, rightPad)));
        int x = Math.max(rowX, rowX + rowW - Math.max(0, rightPad) - bw);
        return new ButtonFlow.Rect(x, rowY + (rowH - delH) / 2, bw, delH);
    }

    /** Remaining width available for row text after reserving the delete column and extras. */
    public static int textMaxWidth(int rowW, int btnW, int rightPad, int extraReserve) {
        return Math.max(12, rowW - btnW - Math.max(0, rightPad) - 6 - Math.max(0, extraReserve));
    }

    /** Picks full label when it fits, otherwise a short label plus full-name tooltip. */
    public static String fitLabel(String full, String shortLabel, int maxTextWidth, ToIntFunction<String> widthOf) {
        if (full == null) return shortLabel == null ? "" : shortLabel;
        if (shortLabel == null || shortLabel.isBlank()) return full;
        return widthOf.applyAsInt(full) <= Math.max(0, maxTextWidth) ? full : shortLabel;
    }
}

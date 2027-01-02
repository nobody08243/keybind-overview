package com.keybindoverview;

import java.util.ArrayList;
import java.util.List;

/** Pure two-row toolbar geometry for the overview screen (unit-tested). */
public final class MainToolbarLayout {
    public record Rect(int x, int y, int width, int height) {
        public int right() { return x + width; }
        public int bottom() { return y + height; }
        public boolean overlaps(Rect o) {
            return x < o.right() && right() > o.x && y < o.bottom() && bottom() > o.y;
        }
    }

    public record Layout(List<Rect> row1, List<Rect> row2, int listTop, int listBottom,
                         Rect hintButton, int bodyHeight, int row2SplitX) {
        public Layout(List<Rect> row1, List<Rect> row2, int listTop, int listBottom,
                      Rect hintButton, int bodyHeight) {
            this(row1, row2, listTop, listBottom, hintButton, bodyHeight, -1);
        }

        public List<Rect> all() {
            List<Rect> all = new ArrayList<>(row1);
            all.addAll(row2);
            return all;
        }
    }

    /** Backwards-compatible two-row computation (no split cluster gap, hint anchored on row 2 end). */
    public static Layout compute(int contentX, int contentW, int screenH, int btnH, int gap,
                                 double searchFraction, double[] row1OtherWeights, double[] row2Weights,
                                 int hintW) {
        return computeSplit(contentX, contentW, screenH, btnH, gap, searchFraction,
                row1OtherWeights, row2Weights, -1, false, hintW);
    }

    /**
     * Clean two-row toolbar layout with optional top-right header help button and an optional
     * visual cluster divider in row 2 (splitting left controls from right tool menus).
     *
     * @param row2SplitAfter number of buttons in the left cluster of row 2 (-1 for uniform spacing)
     * @param headerHint     true to place the compact help button in the header bar top-right
     */
    public static Layout computeSplit(int contentX, int contentW, int screenH, int btnH, int gap,
                                      double searchFraction, double[] row1OtherWeights,
                                      double[] row2Weights, int row2SplitAfter,
                                      boolean headerHint, int hintW) {
        int topY = 26;
        int searchW = (int) Math.round(contentW * searchFraction);
        int maxSearch = Math.max(24, contentW - row1OtherWeights.length * gap - row1OtherWeights.length * 24);
        searchW = Math.max(Math.min(24, contentW / 4), Math.min(searchW, maxSearch));
        List<Rect> row1 = new ArrayList<>();
        row1.add(new Rect(contentX, topY, searchW, btnH));
        int restX = contentX + searchW + gap;
        int restW = Math.max(1, contentW - searchW - gap);
        row1.addAll(distribute(restX, topY, restW, btnH, gap, row1OtherWeights));

        int row2Y = topY + btnH + gap;
        List<Rect> row2 = new ArrayList<>();
        int splitX = -1;
        if (row2SplitAfter > 0 && row2SplitAfter < row2Weights.length) {
            int n = row2Weights.length;
            double leftSum = 0;
            double rightSum = 0;
            for (int i = 0; i < row2SplitAfter; i++) leftSum += Math.max(1.0, row2Weights[i]);
            for (int i = row2SplitAfter; i < n; i++) rightSum += Math.max(1.0, row2Weights[i]);
            int clusterGap = contentW >= 460 ? Math.max(gap + 8, 12) : gap;
            int minGaps = (n - 2) * gap + clusterGap;
            int availButtons = Math.max(n, contentW - minGaps);
            int totalIdeal = (int) Math.round(leftSum + rightSum);
            int leftW;
            int rightW;
            if (contentW >= 540 && totalIdeal + minGaps + 16 < contentW) {
                // Spacious screen: keep buttons sleek and proportional with calm breathing room.
                int extra = contentW - (totalIdeal + minGaps);
                int leftPad = Math.min(extra / 2, 20 * row2SplitAfter);
                int rightPad = Math.min(extra - leftPad, 20 * (n - row2SplitAfter));
                leftW = (int) Math.round(leftSum) + (row2SplitAfter - 1) * gap + leftPad;
                rightW = (int) Math.round(rightSum) + (n - row2SplitAfter - 1) * gap + rightPad;
                row2.addAll(distribute(contentX, row2Y, leftW, btnH, gap,
                        java.util.Arrays.copyOfRange(row2Weights, 0, row2SplitAfter)));
                int rightX = contentX + contentW - rightW;
                row2.addAll(distribute(rightX, row2Y, rightW, btnH, gap,
                        java.util.Arrays.copyOfRange(row2Weights, row2SplitAfter, n)));
                int leftEnd = contentX + leftW;
                splitX = (leftEnd + rightX) / 2;
            } else {
                leftW = Math.max(row2SplitAfter, (int) Math.round(availButtons * leftSum / (leftSum + rightSum)))
                        + (row2SplitAfter - 1) * gap;
                rightW = Math.max(n - row2SplitAfter, contentW - leftW - clusterGap);
                row2.addAll(distribute(contentX, row2Y, leftW, btnH, gap,
                        java.util.Arrays.copyOfRange(row2Weights, 0, row2SplitAfter)));
                int rightX = contentX + leftW + clusterGap;
                row2.addAll(distribute(rightX, row2Y, rightW, btnH, gap,
                        java.util.Arrays.copyOfRange(row2Weights, row2SplitAfter, n)));
                splitX = contentX + leftW + clusterGap / 2;
            }
        } else {
            row2.addAll(distribute(contentX, row2Y, contentW, btnH, gap, row2Weights));
        }

        int listTop = row2Y + btnH + 9;
        int hintY = screenH - btnH - 8;
        Rect hint;
        if (headerHint) {
            int hw = Math.max(18, Math.min(26, hintW));
            hint = new Rect(contentX + contentW - hw, 4, hw, 18);
        } else {
            int hw = Math.min(Math.max(24, hintW), Math.max(24, contentW / 3));
            hint = row2.isEmpty() ? new Rect(contentX + contentW - hw, hintY, hw, btnH) : row2.get(row2.size() - 1);
        }
        int listBottom = hintY - 6;
        return new Layout(row1, row2, listTop, listBottom, hint, Math.max(20, listBottom - listTop), splitX);
    }

    private static List<Rect> distribute(int startX, int y, int totalW, int h, int gap, double[] weights) {
        List<Rect> out = new ArrayList<>();
        int n = weights.length;
        if (n == 0) return out;
        int availW = Math.max(n, totalW - (n - 1) * gap);
        double sum = 0;
        for (double w : weights) sum += Math.max(1.0, w);
        int x = startX;
        double acc = 0;
        for (int i = 0; i < n; i++) {
            acc += Math.max(1.0, weights[i]);
            int endX = i == n - 1
                    ? startX + availW + (n - 1) * gap
                    : startX + (int) Math.round(availW * acc / sum) + i * gap;
            int w = Math.max(1, endX - x);
            out.add(new Rect(x, y, w, h));
            x = endX + gap;
        }
        return out;
    }

    /** Dropdown item rectangles directly under a toolbar anchor; clamped inside screen and non-overlapping. */
    public static List<Rect> popupItems(Rect anchor, int count, int itemH, int minW, int gap, int screenW, int screenH) {
        return popupItems(anchor, count, itemH, minW, gap, screenW, screenH, screenW - 2);
    }

    /** Dropdown items clamped to both the panel right edge and the screen width. */
    public static List<Rect> popupItems(Rect anchor, int count, int itemH, int minW, int gap, int screenW, int screenH, int panelRight) {
        List<Rect> out = new java.util.ArrayList<>();
        if (anchor == null || count <= 0) return out;
        int maxRight = Math.min(screenW - 2, Math.max(2, panelRight));
        int w = Math.min(Math.max(1, minW), Math.max(1, maxRight - 2));
        int x = Math.max(2, Math.min(anchor.x(), maxRight - w));
        int y = anchor.bottom() + 2;
        for (int i = 0; i < count; i++) {
            if (y + itemH > screenH - 2) y = Math.max(2, screenH - 2 - (count - i) * (itemH + gap));
            out.add(new Rect(x, y, w, itemH));
            y += itemH + gap;
        }
        return out;
    }

    /** Hit index of an open menu row under the point (-1 in gaps or outside rows). */
    public static int itemIndexAt(List<Rect> rects, double mx, double my) {
        if (rects == null) return -1;
        for (int i = 0; i < rects.size(); i++) {
            Rect r = rects.get(i);
            if (mx >= r.x() && mx < r.right() && my >= r.y() && my < r.bottom()) return i;
        }
        return -1;
    }

    /** Tooltip rectangle to the right (fallback below/above) of the hovered row, clamped in screen. */
    public static Rect itemTooltipRect(int screenW, int screenH, int tipW, int tipH, Rect row) {
        return itemTooltipRect(screenW, screenH, tipW, tipH, row, null);
    }

    /** Tooltip rectangle that avoids the entire dropdown menu rectangle as well as the hovered item. */
    public static Rect itemTooltipRect(int screenW, int screenH, int tipW, int tipH, Rect row, Rect menuRect) {
        int w = Math.max(1, Math.min(tipW, Math.max(1, screenW - 8)));
        int h = Math.max(1, Math.min(tipH, Math.max(1, screenH - 8)));
        if (row == null) {
            int x = Math.max(4, (screenW - w) / 2), y = Math.max(4, (screenH - h) / 2);
            return placeAvoiding(new Rect(x, y, w, h), row, menuRect, screenW, screenH, w, h);
        }
        // Place tooltip to the right and slightly below the hovered item so it never covers it.
        int rx = row.right() + 8;
        if (rx + w <= screenW - 4) {
            int ry = Math.max(4, Math.min(row.y(), screenH - h - 4));
            Rect r = new Rect(rx, ry, w, h);
            if (!r.overlaps(row) && !overlaps(r, menuRect)) return r;
        }
        int by = row.bottom() + 4;
        if (by + h <= screenH - 4) {
            int bx = Math.max(4, Math.min(row.x(), Math.max(4, screenW - w - 4)));
            Rect r = new Rect(bx, by, w, h);
            if (!r.overlaps(row) && !overlaps(r, menuRect)) return r;
        }
        int ax = Math.max(4, Math.min(row.x() - 4, Math.max(4, screenW - w - 4)));
        int ay = row.y() - h - 4;
        if (ay >= 4) {
            Rect r = new Rect(ax, ay, w, h);
            if (!r.overlaps(row) && !overlaps(r, menuRect)) return r;
        }
        return placeAvoiding(new Rect(Math.max(4, Math.min(rx, screenW - w - 4)), Math.max(4, Math.min(by, screenH - h - 4)), w, h),
                row, menuRect, screenW, screenH, w, h);
    }

    private static boolean overlaps(Rect a, Rect b) { return b != null && a.overlaps(b); }

    /** Fallback that searches the whole screen for a spot overlapping neither the row nor the dropdown menu. */
    private static Rect placeAvoiding(Rect seed, Rect row, Rect menuRect, int screenW, int screenH, int w, int h) {
        int maxX = Math.max(4, screenW - w - 4);
        int maxY = Math.max(4, screenH - h - 4);
        int[] xs = {4, Math.max(4, screenW - w - 4), Math.min(maxX, row != null ? Math.max(4, row.x() - w - 4) : 4),
                Math.max(4, Math.min(maxX, seed.x()))};
        int[] ys = {4, Math.max(4, screenH - h - 4), Math.max(4, Math.min(maxY, seed.y()))};
        for (int i = 0; i < ys.length; i++) {
            for (int j = 0; j < xs.length; j++) {
                Rect cand = new Rect(xs[j], ys[i], w, h);
                if (!cand.overlaps(row) && !overlaps(cand, menuRect)) return cand;
            }
        }
        for (int y = 4; y <= maxY; y += Math.max(4, h / 4)) {
            for (int x = 4; x <= maxX; x += Math.max(8, w / 6)) {
                Rect cand = new Rect(x, y, w, h);
                if (!cand.overlaps(row) && !overlaps(cand, menuRect)) return cand;
            }
        }
        return seed;
    }
}

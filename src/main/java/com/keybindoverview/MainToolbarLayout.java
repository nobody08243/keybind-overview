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
                         Rect hintButton, int bodyHeight) {
        public List<Rect> all() {
            List<Rect> all = new ArrayList<>(row1);
            all.addAll(row2);
            return all;
        }
    }

    public static Layout compute(int contentX, int contentW, int screenH, int btnH, int gap,
                                 double searchFraction, double[] row1OtherWeights, double[] row2Weights,
                                 int hintW) {
        int topY = 24;
        int searchW = (int) Math.round(contentW * searchFraction);
        int maxSearch = Math.max(24, contentW - row1OtherWeights.length * gap - row1OtherWeights.length * 24);
        searchW = Math.max(Math.min(24, contentW / 4), Math.min(searchW, maxSearch));
        List<Rect> row1 = new ArrayList<>();
        row1.add(new Rect(contentX, topY, searchW, btnH));
        int restX = contentX + searchW + gap;
        int restW = Math.max(1, contentW - searchW - gap);
        row1.addAll(distribute(restX, topY, restW, btnH, gap, row1OtherWeights));

        int row2Y = topY + btnH + gap;
        List<Rect> row2 = distribute(contentX, row2Y, contentW, btnH, gap, row2Weights);
        int listTop = row2Y + btnH + 8;
        int hintY = screenH - btnH - 8;
        int hw = Math.min(Math.max(24, hintW), Math.max(24, contentW / 3));
        Rect hint = row2.isEmpty() ? (new Rect(contentX + contentW - hw, hintY, hw, btnH)) : row2.get(row2.size() - 1);
        int listBottom = hintY - 6;
        return new Layout(row1, row2, listTop, listBottom, hint, Math.max(20, listBottom - listTop));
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
        List<Rect> out = new java.util.ArrayList<>();
        if (anchor == null || count <= 0) return out;
        int w = Math.max(40, Math.min(minW, screenW - 4));
        int x = Math.max(2, Math.min(anchor.x(), screenW - w - 2));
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
        int w = Math.max(1, Math.min(tipW, Math.max(1, screenW - 8)));
        int h = Math.max(1, Math.min(tipH, Math.max(1, screenH - 8)));
        if (row == null) return new Rect(Math.max(4, (screenW - w) / 2), Math.max(4, (screenH - h) / 2), w, h);
        // Place tooltip to the right and slightly below the hovered item so it never covers it.
        int rx = row.right() + 8;
        if (rx + w <= screenW - 4) {
            int ry = Math.max(4, Math.min(row.y(), screenH - h - 4));
            Rect r = new Rect(rx, ry, w, h);
            if (!r.overlaps(row)) return r;
        }
        int by = row.bottom() + 4;
        if (by + h <= screenH - 4) {
            int bx = Math.max(4, Math.min(row.x(), Math.max(4, screenW - w - 4)));
            Rect r = new Rect(bx, by, w, h);
            if (!r.overlaps(row)) return r;
        }
        int ax = Math.max(4, Math.min(row.x(), Math.max(4, screenW - w - 4)));
        int ay = row.y() - h - 4;
        if (ay >= 4) {
            Rect r = new Rect(ax, ay, w, h);
            if (!r.overlaps(row)) return r;
        }
        int fx = Math.max(4, Math.min(Math.max(4, screenW - w - 4), row.right() + 2));
        int fy = Math.max(4, Math.min(row.y() - h - 1, Math.max(4, screenH - h - 4)));
        return new Rect(fx, fy, w, h);
    }
}

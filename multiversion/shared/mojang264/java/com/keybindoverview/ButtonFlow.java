package com.keybindoverview;

import java.util.ArrayList;
import java.util.List;

/** Text-measured wrapping layout. Render and click code share these exact rectangles. */
public final class ButtonFlow {
    private ButtonFlow() {}

    public record Rect(int x, int y, int width, int height) {
        public int right() { return x + width; }
        public int bottom() { return y + height; }
        public boolean contains(double px, double py) {
            return px >= x && px < right() && py >= y && py < bottom();
        }
    }

    public record Result(List<Rect> rects, int bottom) {}

    public static Result flow(List<Integer> desiredWidths, int x, int y, int maxWidth,
                              int gap, int height) {
        if (maxWidth <= 0 || height <= 0) throw new IllegalArgumentException("Invalid flow bounds");
        List<Rect> out = new ArrayList<>();
        int cx = x;
        int cy = y;
        for (int desired : desiredWidths) {
            int width = Math.max(1, Math.min(maxWidth, Math.max(28, desired)));
            if (cx > x && cx + width > x + maxWidth) {
                cx = x;
                cy += height + gap;
            }
            out.add(new Rect(cx, cy, width, height));
            cx += width + gap;
        }
        int bottom = out.isEmpty() ? y : out.get(out.size() - 1).bottom();
        return new Result(List.copyOf(out), bottom);
    }

    public static boolean inside(List<Rect> rects, int x, int y, int width, int height) {
        for (Rect r : rects) {
            if (r.x() < x || r.y() < y || r.right() > x + width || r.bottom() > y + height) return false;
        }
        for (int i = 0; i < rects.size(); i++) for (int j = i + 1; j < rects.size(); j++) {
            Rect a = rects.get(i), b = rects.get(j);
            if (a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom()) {
                return false;
            }
        }
        return true;
    }
}

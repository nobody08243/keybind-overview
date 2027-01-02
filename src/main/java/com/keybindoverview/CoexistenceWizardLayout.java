package com.keybindoverview;

import java.util.List;
import java.util.Locale;

/**
 * Pure geometry and label helpers for CoexistenceGroupWizardScreen (steps 1 and 2).
 * Full opaque background + centred width-capped panel, compact top-aligned rows,
 * a dedicated toast band between viewport bottom and footer top, and fractional scroll math.
 */
public final class CoexistenceWizardLayout {
    public static final int MAX_PANEL_W = 720;
    public static final int ROW_HEIGHT = 22;
    public static final int ROW_GAP = 4;
    public static final int STRIDE = ROW_HEIGHT + ROW_GAP;
    public static final double WHEEL_STEP_ROWS = 1.5;
    public static final int BTN_H = 20;
    public static final int BTN_GAP = 6;
    public static final int TOAST_BAND_H = 18;

    private CoexistenceWizardLayout() {}

    public record Panel(int panelX, int panelY, int panelW, int panelH,
                        int contentX, int contentW, int titleY, int hintY,
                        int viewportTop, int viewportBottom,
                        int toastTop, int toastBottom,
                        int footerTop, int btnH, int gap) {
        public int viewportHeight() { return Math.max(1, viewportBottom - viewportTop); }
        public int footerBottom() { return footerTop + 2 * btnH + gap; }
    }

    public static Panel compute(int width, int height) {
        return computeForToolbar(width, height, List.of());
    }

    /** Top toolbar flow shared by init buttons and viewport bounds (never overlaps rows/footer). */
    public static List<ButtonFlow.Rect> topToolbar(int contentX, int topY, int contentW, List<Integer> widths) {
        return ButtonFlow.flow(widths, contentX, topY, contentW, BTN_GAP, BTN_H).rects();
    }

    public static Panel computeForToolbar(int width, int height, List<Integer> toolbarWidths) {
        int pw = Math.max(120, Math.min(MAX_PANEL_W, width - 24));
        int px = (width - pw) / 2;
        int marginY = Math.max(8, Math.min(24, height / 22));
        int py = marginY;
        int ph = Math.max(110, height - 2 * marginY);
        int titleY = py + 11;
        int hintY = titleY + 15;
        int footerTop = py + ph - 10 - (2 * BTN_H + BTN_GAP);
        int toastBottom = footerTop - 4;
        int toastTop = toastBottom - TOAST_BAND_H;
        int viewportTop = py + 40;
        if (toolbarWidths != null && !toolbarWidths.isEmpty()) {
            int flowBottom = topToolbar(px + 12, py + 40, pw - 24, toolbarWidths)
                    .stream().mapToInt(ButtonFlow.Rect::bottom).max().orElse(py + 60);
            viewportTop = Math.min(toastTop - 22, flowBottom + 6);
        }
        int viewportBottom = Math.max(viewportTop + 1, toastTop - 4);
        return new Panel(px, py, pw, ph, px + 12, pw - 24, titleY, hintY,
                viewportTop, viewportBottom, toastTop, toastBottom, footerTop, BTN_H, BTN_GAP);
    }
    /** visibleCapacity = max(1, (viewportBottom - viewportTop + rowGap) / (rowHeight + rowGap)). */
    public static int visibleCapacity(Panel p) {
        return Math.max(1, (p.viewportBottom() - p.viewportTop() + ROW_GAP) / (ROW_HEIGHT + ROW_GAP));
    }

    /** Exact fractional row top: viewportTop + (index - smoothCurrent) * stride. */
    public static double rowYExact(int index, double smoothCurrent, int viewportTop) {
        return viewportTop + (index - smoothCurrent) * STRIDE;
    }

    public static int rowY(int index, double smoothCurrent, int viewportTop) {
        return (int) Math.round(rowYExact(index, smoothCurrent, viewportTop));
    }

    public static int firstDrawnIndex(double smoothCurrent, int count) {
        if (count <= 0) return 0;
        return Math.max(0, Math.min(count - 1, (int) Math.floor(smoothCurrent) - 1));
    }

    public static int lastDrawnExclusive(double smoothCurrent, int capacity, int count) {
        if (count <= 0) return 0;
        return Math.max(0, Math.min(count, (int) Math.ceil(smoothCurrent + capacity) + 1));
    }

    /** Max scroll in row units: data refresh clamps cleanly without jumping past the last page. */
    public static double maxScrollRows(int itemCount, int capacity) {
        return Math.max(0, itemCount - Math.max(1, capacity));
    }

    /** Step-1 bottom bar: [back, newCatalog, next] on row 1 and [undo, deleteAll] on row 2. */
    public static List<ButtonFlow.Rect> step1Footer(Panel p) {
        List<ButtonFlow.Rect> out = new java.util.ArrayList<>();
        out.addAll(CoexistenceFooterLayout.rowRects(p.contentX(), p.contentW(), p.footerTop(), p.btnH(), p.gap(), 3));
        out.addAll(CoexistenceFooterLayout.rowRects(p.contentX(), p.contentW(),
                p.footerTop() + p.btnH() + p.gap(), p.btnH(), p.gap(), 2));
        return out;
    }

    public static List<ButtonFlow.Rect> step2Footer(Panel p) {
        return CoexistenceFooterLayout.wizardStep2Footer(p.contentX(), p.contentW(), p.footerTop(), p.btnH(), p.gap());
    }

    /** Toast box centred in its reserved band; guaranteed disjoint from rows and footer buttons. */
    public static ButtonFlow.Rect toastRect(int textWidth, Panel p) {
        int w = Math.min(p.contentW(), Math.max(90, textWidth + 22));
        int x = p.contentX() + (p.contentW() - w) / 2;
        int h = Math.max(12, p.toastBottom() - p.toastTop());
        return new ButtonFlow.Rect(x, p.toastTop(), w, h);
    }

    public static int overlapArea(ButtonFlow.Rect a, ButtonFlow.Rect b) {
        if (a == null || b == null) return 0;
        int left = Math.max(a.x(), b.x());
        int top = Math.max(a.y(), b.y());
        int right = Math.min(a.right(), b.right());
        int bottom = Math.min(a.bottom(), b.bottom());
        if (right <= left || bottom <= top) return 0;
        return (right - left) * (bottom - top);
    }

    public record RowCols(ButtonFlow.Rect main, ButtonFlow.Rect status, ButtonFlow.Rect delete) {}

    /** Step-1 row columns: [main label] [status button] [delete button], flush-aligned across rows. */
    public static RowCols step1RowCols(int rowX, int rowY, int contentW, int statusW, int delW) {
        ButtonFlow.Rect del = CoexistenceFooterLayout.rowDeleteRect(rowX, rowY, contentW, ROW_HEIGHT, delW, 0);
        int sw = Math.min(Math.max(44, statusW), Math.max(24, contentW - delW - 40));
        int sx = del.x() - 4 - sw;
        ButtonFlow.Rect status = new ButtonFlow.Rect(sx, rowY, sw, ROW_HEIGHT);
        ButtonFlow.Rect main = new ButtonFlow.Rect(rowX, rowY, Math.max(8, sx - 4 - rowX), ROW_HEIGHT);
        return new RowCols(main, status, del);
    }

    /** Step-2 row columns: [group label] [delete button]. */
    public static RowCols step2RowCols(int rowX, int rowY, int contentW, int delW) {
        ButtonFlow.Rect del = CoexistenceFooterLayout.rowDeleteRect(rowX, rowY, contentW, ROW_HEIGHT, delW, 0);
        ButtonFlow.Rect main = new ButtonFlow.Rect(rowX, rowY, Math.max(8, del.x() - 4 - rowX), ROW_HEIGHT);
        return new RowCols(main, null, del);
    }

    /**
     * Formats group row text from a template without ever going through a second format pass:
     * groupName is passed as a %s argument so '%' inside names stays literal.
     */
    public static String groupRowLabel(String template, String groupName, int count) {
        String name = groupName == null ? "" : groupName;
        String tpl = (template == null || template.isBlank()) ? "%s · %s" : template;
        String out;
        try {
            out = String.format(Locale.ROOT, tpl, name, String.valueOf(count));
        } catch (RuntimeException ex) {
            out = name + " · " + count;
        }
        out = out.replace("Format error: ", "");
        if (out.contains("Format error")) out = name + " · " + count;
        return out;
    }

    /** Deduplicates the broken-custom-catalog warning toast within a single wizard screen session. */
    static boolean shouldShowBrokenCustomWarn(boolean hasBrokenFile, boolean alreadyShown, boolean toastActive) {
        return hasBrokenFile && !alreadyShown && !toastActive;
    }
}

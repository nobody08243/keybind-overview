package com.keybindoverview;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pure geometry and hint state for the coexistence group editor. No Minecraft classes. */
public final class CatalogGroupLayout {
    public static final long TIP_DURATION_MS = 8000L;
    public static final int SEARCH_MIN_W = 110;
    public static final int CHIP_ROW_H = 15;
    public static final int CHIP_MAX_W = 200;
    public static final int CHIP_GROUP_GAP = 10;

    private CatalogGroupLayout() {}

    public enum TipMouseRoute { PASSTHROUGH, TIP_CONSUME, TIP_CLOSE, TIP_TOGGLE_CHECK }

    public static Rect tipCheckRect(Rect box, int labelW) {
        int checkW = Math.max(1, Math.min(box.width() - 20, labelW + 26));
        return new Rect(box.x() + 10, box.bottom() - 23, checkW, 18);
    }

    /** 1.7.3 semantics plus 1.7.4 inner widgets: outside clicks/wheel pass through; inside X/check/box are consumed. */
    public static TipMouseRoute tipMouseRoute(boolean tipShowing, Rect box, Rect closeRect, Rect checkRect,
                                              double mx, double my, boolean leftButton) {
        if (!tipShowing || box == null || !box.contains(mx, my)) return TipMouseRoute.PASSTHROUGH;
        if (!leftButton) return TipMouseRoute.TIP_CONSUME;
        if (closeRect != null && closeRect.contains(mx, my)) return TipMouseRoute.TIP_CLOSE;
        if (checkRect != null && checkRect.contains(mx, my)) return TipMouseRoute.TIP_TOGGLE_CHECK;
        return TipMouseRoute.TIP_CONSUME;
    }

    /** Bottom hover tooltip is suppressed only while the cursor is inside the floating tip rectangle. */
    public static boolean tipSuppressesHover(boolean tipShowing, Rect box, double mx, double my) {
        return tipShowing && box != null && box.contains(mx, my);
    }
    public record Rect(int x, int y, int width, int height) {
        public int right() { return x + width; }
        public int bottom() { return y + height; }
        public boolean contains(double px, double py) { return px >= x && px < right() && py >= y && py < bottom(); }
        public boolean overlaps(Rect o) { return x < o.right() && o.x < right() && y < o.bottom() && o.y < bottom(); }
        public boolean overlapsY(Rect o) { return y < o.bottom() && o.y < bottom(); }
    }

    public record Layout(Rect nameLabel, Rect descLabel, Rect nameBox, Rect descBox,
                         Rect searchBox, Rect filterButton, Rect saveButton, Rect clearButton, Rect cancelButton,
                         Rect leftPane, Rect statusRow, Rect chipArea, int searchMinW, int chipRowH) {}

    public static Layout compute(int screenW, int screenH, int filterBtnW,
                                 int saveW, int clearW, int cancelW, int btnH) {
        int w = Math.max(200, Math.min(860, screenW - 16));
        int x = (screenW - w) / 2;
        boolean compact = screenH < 320;
        int labelH = 10;
        int topY = compact ? 22 : 28;
        int nameW = (w - 8) * 45 / 100;
        int descW = w - 8 - nameW;
        Rect nameLabel = new Rect(x, topY, nameW, labelH);
        Rect descLabel = new Rect(x + nameW + 8, topY, descW, labelH);
        int boxY = topY + labelH;
        Rect nameBox = new Rect(x, boxY, nameW, btnH);
        Rect descBox = new Rect(x + nameW + 8, boxY, descW, btnH);

        // Player flow left to right: search + filter tools | clear, cancel (safety buffer), save (primary right).
        int gap = 5;
        int fbW = Math.max(40, filterBtnW);
        int cW = Math.max(40, clearW), xW = Math.max(40, cancelW), sW = Math.max(40, saveW);
        int nonSearch = fbW + cW + xW + sW + 3 * gap + CHIP_GROUP_GAP;
        if (nonSearch + 30 > w) {
            int shrink = Math.min(fbW - 36, nonSearch + 30 - w);
            if (shrink > 0) { fbW -= shrink; nonSearch -= shrink; }
        }
        int searchMinW = Math.min(SEARCH_MIN_W, Math.max(30, w - nonSearch));
        int searchW = Math.max(30, w - nonSearch);
        int searchY = boxY + btnH + (compact ? 4 : 6);
        Rect searchBox = new Rect(x, searchY, searchW, btnH);
        Rect filterButton = new Rect(searchBox.right() + gap, searchY, fbW, btnH);
        int afterFilter = filterButton.right() + CHIP_GROUP_GAP;
        Rect clearButton = new Rect(afterFilter, searchY, cW, btnH);
        Rect cancelButton = new Rect(clearButton.right() + gap, searchY, xW, btnH);
        Rect saveButton = new Rect(cancelButton.right() + gap, searchY, sW, btnH);

        int paneTop = searchY + btnH + (compact ? 4 : 6);
        int bottomMargin = compact ? 4 : 8;
        int chipRowH = CHIP_ROW_H;
        int chipRows = screenH >= 340 ? 3 : 2;
        int chipAreaH = chipRows * chipRowH + 4;
        int chipBottom = screenH - bottomMargin;
        Rect chipArea = new Rect(x, chipBottom - chipAreaH, w, chipAreaH);

        int statusH = 11;
        int statusY = chipArea.y() - 3 - statusH;
        Rect statusRow = new Rect(x, statusY, w, statusH);
        Rect leftPane = new Rect(x, paneTop, w, Math.max(1, statusY - 3 - paneTop));
        return new Layout(nameLabel, descLabel, nameBox, descBox, searchBox, filterButton,
                saveButton, clearButton, cancelButton, leftPane, statusRow, chipArea, searchMinW, chipRowH);
    }
    public static Rect centerRect(int screenW, int screenH, int boxW, int boxH) {
        int w = Math.min(Math.max(40, boxW), Math.max(40, screenW - 8));
        int h = Math.min(Math.max(20, boxH), Math.max(20, screenH - 8));
        return new Rect((screenW - w) / 2, (screenH - h) / 2, w, h);
    }

    /** Tip overlay box capped to 340px and 86% of screen width, and 85% of screen height. */
    public static Rect tipRect(int screenW, int screenH, int maxTextW, int wantedH) {
        int maxW = Math.min(340, Math.max(40, (int) (screenW * 0.86)));
        int maxH = Math.max(40, (int) (screenH * 0.85));
        int w = Math.min(Math.max(80, maxTextW + 32), maxW);
        int h = Math.min(Math.max(40, wantedH), maxH);
        return centerRect(screenW, screenH, w, h);
    }

    /** Close hit box: 22x20 top-right, inside the overlay box. */
    public static Rect tipCloseRect(Rect box) {
        return new Rect(box.right() - 27, box.y() + 5, 22, 20);
    }

    public static String formatFilterLabel(String localized) {
        return localized == null ? "" : localized;
    }

    public static boolean initialTipVisible(boolean sessionSuppressed) {
        return !sessionSuppressed;
    }

    public static boolean tipActive(long openedAt, long nowMs, boolean dismissed) {
        return !dismissed && nowMs >= openedAt && nowMs - openedAt < TIP_DURATION_MS;
    }

    public static long tipRemainingSeconds(long openedAt, long nowMs) {
        long rem = TIP_DURATION_MS - Math.max(0L, nowMs - openedAt);
        if (rem <= 0L) return 0L;
        return (rem + 999L) / 1000L;
    }

    /** Unbound sentinel keys never count as a shared binding. */
    public static boolean isUnboundKey(String key) {
        if (key == null || key.isBlank()) return true;
        String k = key.trim().toLowerCase(java.util.Locale.ROOT);
        return k.equals("none") || k.equals("key.keyboard.unknown") || k.equals("key.mouse.unknown")
                || k.equals("unknown") || k.endsWith(".unknown");
    }

    /** Strict full-binding match: same physical primary key and the exact same modifier set. */
    public static boolean isExactSameKey(String aKey, List<String> aMods, String bKey, List<String> bMods) {
        if (isUnboundKey(aKey) || isUnboundKey(bKey)) return false;
        if (!aKey.trim().equals(bKey.trim())) return false;
        return modifierSet(aMods).equals(modifierSet(bMods));
    }

    private static Set<String> modifierSet(List<String> mods) {
        Set<String> out = new HashSet<>();
        if (mods != null) {
            for (String m : mods) if (!isUnboundKey(m)) out.add(m.trim());
        }
        return out;
    }

    /** Full chip rows actually visible inside chipArea (2px top/bottom inset, chipRowH row pitch). */
    public static int visibleChipRows(Rect chipArea, int chipRowH) {
        if (chipArea == null || chipRowH <= 0) return 0;
        return Math.max(0, (chipArea.height() - 4) / chipRowH);
    }

    /** Compact chip width: text + horizontal padding + close glyph, capped at CHIP_MAX_W. */
    public static int chipWidth(int textPixelWidth, int areaWidth) {
        int cap = Math.max(30, Math.min(CHIP_MAX_W, areaWidth - 8));
        int wanted = textPixelWidth + 12 + 12;
        return Math.min(cap, Math.max(32, wanted));
    }

    /** Tooltip above pointer, never covering hovered chip nor the status row when space permits. */
    public static Rect hoverChipTipRect(int screenW, int screenH, int tipW, int tipH, int mx, int my,
                                        Rect hoveredChip, Rect statusRow) {
        int w = Math.min(Math.max(40, tipW), Math.max(40, screenW - 8));
        int h = Math.min(Math.max(20, tipH), Math.max(20, screenH - 8));
        int maxX = Math.max(4, screenW - w - 4);
        int tx = Math.max(4, Math.min(maxX, mx - w / 2));
        int statusTop = statusRow != null ? statusRow.y() : my - 4;
        int limitBottom = Math.min(my - 4, statusTop - 2);
        int ty = limitBottom - h;
        if (ty < 4) {
            int altBottom = hoveredChip != null ? hoveredChip.y() - 3 : my - 4;
            ty = altBottom - h;
        }
        if (ty < 4) {
            ty = Math.max(4, Math.min(Math.max(4, screenH - h - 4), my - h - 4));
        }
        return new Rect(tx, ty, w, h);
    }

    private static boolean sessionTipSuppressed = false;
    private static Object sessionToken = null;

    public static synchronized boolean sessionTipSuppressed() { return sessionTipSuppressed; }

    public static synchronized void setSessionTipSuppressed(boolean suppressed) { sessionTipSuppressed = suppressed; }

    public static synchronized void resetSessionTip() { sessionTipSuppressed = false; sessionToken = null; }

    /** New world/server session (or fresh JVM default null -> non-null level) clears the hint mute. */
    public static synchronized boolean syncSessionToken(Object token) {
        if (token != sessionToken) {
            sessionToken = token;
            sessionTipSuppressed = false;
            return true;
        }
        return false;
    }
}
package com.keybindoverview;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Complete ANSI-104 physical keyboard layout (main block + nav cluster + numpad, 6 rows),
 * as {saveKey, label, width-in-units} sequences. Spacers have a null saveKey. Save keys
 * use the exact InputConstants KEYSYM names ("key.keyboard.*"), digits are
 * key.keyboard.0-9 (NOT "one"/"zero"), keypad is key.keyboard.keypad.*.
 */
public final class KeybindLayout {

    public record Key(String saveKey, String label, double widthUnits, double heightUnits) {
        public Key(String saveKey, String label, double widthUnits) {
            this(saveKey, label, widthUnits, 1);
        }

        public boolean isSpacer() {
            return saveKey == null;
        }
    }

    private static Key k(String saveKey, String label, double w) {
        return new Key(saveKey, label, w, 1);
    }

    private static Key k(String saveKey, String label, double w, double h) {
        return new Key(saveKey, label, w, h);
    }

    private static Key k(String saveKey, double w) {
        String label = saveKey.substring("key.keyboard.".length()).toUpperCase(Locale.ROOT);
        return new Key(saveKey, label, w);
    }

    private static Key gap(double w) {
        return new Key(null, "", w);
    }

    private static Key k1(String saveKey, String label) {
        return k(saveKey, label, 1);
    }

    private static Key letter(char c) {
        String s = "key.keyboard." + c;
        return k(s, String.valueOf(c).toUpperCase(Locale.ROOT), 1);
    }

    private static Key digitRow(String name, String label) {
        return k("key.keyboard." + name, label, 1);
    }

    private static Key f(int n) {
        return k("key.keyboard.f" + n, "F" + n, 1);
    }

    private static Key keypad(String suffix, String label) {
        return k("key.keyboard.keypad." + suffix, label, 1);
    }

    public static final List<List<Key>> ROWS = List.of(
            // Esc + F row + PrtSc/ScrLk/Pause
            List.of(
                    k("key.keyboard.escape", "Esc", 1), gap(1),
                    f(1), f(2), f(3), f(4), gap(0.5),
                    f(5), f(6), f(7), f(8), gap(0.5),
                    f(9), f(10), f(11), f(12), gap(0.5),
                    k("key.keyboard.print.screen", "PrtSc", 1),
                    k("key.keyboard.scroll.lock", "ScrLk", 1),
                    k("key.keyboard.pause", "Pause", 1)),
            // digits row + Ins/Home/PgUp + numpad
            List.of(
                    k("key.keyboard.grave.accent", "`", 1),
                    digitRow("1", "1"), digitRow("2", "2"), digitRow("3", "3"), digitRow("4", "4"),
                    digitRow("5", "5"), digitRow("6", "6"), digitRow("7", "7"), digitRow("8", "8"),
                    digitRow("9", "9"), digitRow("0", "0"),
                    k("key.keyboard.minus", "-", 1), k("key.keyboard.equal", "=", 1),
                    k("key.keyboard.backspace", "\u232B", 2), gap(0.5),
                    k("key.keyboard.insert", "Ins", 1), k("key.keyboard.home", "Home", 1),
                    k("key.keyboard.page.up", "PgUp", 1), gap(0.5),
                    keypad("num.lock", "Num"), keypad("divide", "KP/"), keypad("multiply", "KP*"),
                    keypad("subtract", "KP-")),
            // Tab row + Del/End/PgDn + numpad (+ spans rows 2-3)
            List.of(
                    k("key.keyboard.tab", "Tab", 1.5),
                    letter('q'), letter('w'), letter('e'), letter('r'), letter('t'), letter('y'),
                    letter('u'), letter('i'), letter('o'), letter('p'),
                    k("key.keyboard.left.bracket", "[", 1), k("key.keyboard.right.bracket", "]", 1),
                    k("key.keyboard.backslash", "\\", 1.5), gap(0.5),
                    k("key.keyboard.delete", "Del", 1), k("key.keyboard.end", "End", 1),
                    k("key.keyboard.page.down", "PgDn", 1), gap(0.5),
                    keypad("7", "KP7"), keypad("8", "KP8"), keypad("9", "KP9"),
                    k("key.keyboard.keypad.add", "KP+", 1, 2)),
            // Caps row + Up + numpad
            List.of(
                    k("key.keyboard.caps.lock", "Caps", 1.75),
                    letter('a'), letter('s'), letter('d'), letter('f'), letter('g'), letter('h'),
                    letter('j'), letter('k'), letter('l'),
                    k("key.keyboard.semicolon", ";", 1), k("key.keyboard.apostrophe", "'", 1),
                    k("key.keyboard.enter", "Enter", 2.25),
                    // Reserve both outer nav columns: Up is centred over Down, while keypad 4/5/6
                    // starts at exactly the same unit as 7/8/9 above and 1/2/3 below.
                    gap(0.5), gap(1), k("key.keyboard.up", "\u2191", 1), gap(1), gap(0.5),
                    keypad("4", "KP4"), keypad("5", "KP5"), keypad("6", "KP6")),
            // Shift row + arrows + numpad (keypad.enter spans rows 4-5)
            List.of(
                    k("key.keyboard.left.shift", "LShift", 2.25),
                    letter('z'), letter('x'), letter('c'), letter('v'), letter('b'), letter('n'), letter('m'),
                    k("key.keyboard.comma", ",", 1), k("key.keyboard.period", ".", 1),
                    k("key.keyboard.slash", "/", 1),
                    k("key.keyboard.right.shift", "RShift", 2.75), gap(0.5),
                    k("key.keyboard.left", "\u2190", 1), k("key.keyboard.down", "\u2193", 1),
                    k("key.keyboard.right", "\u2192", 1), gap(0.5),
                    keypad("1", "KP1"), keypad("2", "KP2"), keypad("3", "KP3"),
                    k("key.keyboard.keypad.enter", "KPEnt", 1, 2)),
            // bottom row + numpad
            List.of(
                    k("key.keyboard.left.control", "LCtrl", 1.25),
                    k("key.keyboard.left.win", "LWin", 1.25),
                    k("key.keyboard.left.alt", "LAlt", 1.25),
                    k("key.keyboard.space", "Space", 6.25),
                    k("key.keyboard.right.alt", "RAlt", 1.25),
                    k("key.keyboard.right.win", "RWin", 1.25),
                    k("key.keyboard.menu", "Menu", 1.25),
                    k("key.keyboard.right.control", "RCtrl", 1.25),
                    gap(0.5), gap(3.5),
                    k("key.keyboard.keypad.0", "KP0", 2), keypad("decimal", "KP.")));

    public enum LayoutMode {
        FULL, TKL, SIXTY
    }

    /** Returns the subset of rows for the selected physical keyboard layout. */
    public static List<List<Key>> rowsFor(LayoutMode mode) {
        if (mode == null || mode == LayoutMode.FULL) return ROWS;
        if (mode == LayoutMode.TKL) {
            // Trim numpad (keep up to 18.5u main block + nav cluster)
            List<List<Key>> out = new ArrayList<>();
            for (List<Key> row : ROWS) {
                List<Key> trimmed = new ArrayList<>();
                double w = 0;
                for (Key k : row) {
                    if (w + k.widthUnits() > 19.01) break;
                    trimmed.add(k);
                    w += k.widthUnits();
                }
                out.add(trimmed);
            }
            return out;
        }
        // SIXTY: drop the F-row and keep the 15u main block (grave included - it used to be
        // replaced by Esc, which silently hid every binding on `). Esc gets its own key to the
        // left of the top row, the way a 60% board exposes it on a Fn layer.
        List<List<Key>> out = new ArrayList<>();
        for (int i = 1; i < ROWS.size(); i++) {
            List<Key> trimmed = new ArrayList<>();
            double w = 0;
            if (i == 1) {
                trimmed.add(k("key.keyboard.escape", "Esc", 1));
                w = 1;
            }
            for (Key k : ROWS.get(i)) {
                if (w + k.widthUnits() > 16.01) break;
                trimmed.add(k);
                w += k.widthUnits();
            }
            out.add(trimmed);
        }
        return out;
    }

    /** Modifier key save-names usable for the combo filter row. */
    public static final List<String> MODIFIER_KEYS = List.of(
            "key.keyboard.left.control", "key.keyboard.left.alt", "key.keyboard.left.shift",
            "key.keyboard.right.control", "key.keyboard.right.alt", "key.keyboard.right.shift");

    /** One drawable part of the mouse: coordinates are fractions of the mouse body box
     *  (may be negative for side buttons, which stick out on the left edge). */
    public record MousePart(String saveKey, String label, double fx0, double fy0, double fx1, double fy1) {}

    /**
     * Mouse parts in body-relative coordinates. The five-button view has a fused thumb
     * rest and exactly two standard side buttons. GLFW 4 = M5/Forward is nearer the front
     * (above); GLFW 3 = M4/Back is nearer the rear (below), matching the physical IN9 layout.
     */
    public static List<MousePart> mouseParts(boolean fiveButton) {
        List<MousePart> parts = new ArrayList<>();
        parts.add(new MousePart("key.mouse.left", "", 0.08, 0.04, 0.47, 0.45));
        parts.add(new MousePart("key.mouse.right", "", 0.53, 0.04, 0.92, 0.45));
        parts.add(new MousePart("key.mouse.middle", "", 0.40, 0.10, 0.60, 0.32));
        if (fiveButton) {
            parts.add(new MousePart("key.mouse.5", "M5", -0.28, 0.44, -0.02, 0.54));
            parts.add(new MousePart("key.mouse.4", "M4", -0.28, 0.61, -0.02, 0.71));
        }
        return parts;
    }

    /** Standard GLFW 3/4 semantics; labels and hit testing both use the same save keys. */
    public static String mouseSideLabelKey(String saveKey) {
        return switch (saveKey) {
            case "key.mouse.4" -> "gui.keybindoverview.mouse_back";
            case "key.mouse.5" -> "gui.keybindoverview.mouse_forward";
            default -> null;
        };
    }

    /** Shared renderer/hit-test rectangle: x0, y0, x1 (exclusive), y1 (exclusive). */
    public static int[] mousePartBounds(MousePart part, int bodyX, int bodyY, int bodyW, int bodyH) {
        int px = (int) (bodyX + part.fx0() * bodyW);
        int py = (int) (bodyY + part.fy0() * bodyH);
        int pw = Math.max(3, (int) ((part.fx1() - part.fx0()) * bodyW));
        int ph = Math.max(3, (int) ((part.fy1() - part.fy0()) * bodyH));
        return new int[]{px, py, px + pw, py + ph};
    }

    /** Hit only a part that is actually present in the selected three/five-button diagram. */
    public static MousePart mousePartAt(List<MousePart> parts, int bodyX, int bodyY,
                                        int bodyW, int bodyH, int x, int y) {
        for (MousePart part : parts) {
            int[] b = mousePartBounds(part, bodyX, bodyY, bodyW, bodyH);
            if (x >= b[0] && x < b[2] && y >= b[1] && y < b[3]) return part;
        }
        return null;
    }

    public static boolean isModifier(String saveKey) {
        return MODIFIER_KEYS.contains(saveKey);
    }

    /**
     * Pure compact keycap label for diagram rendering (does not alter {@code keyDisplay}
     * or tooltips). Distinguishes numpad keys ({@code KP0}..{@code KP9}) and left/right
     * modifiers ({@code LCtrl}/{@code RCtrl}, etc.).
     */
    public static String shortKeyLabel(String saveKey, String fallback) {
        if (saveKey == null) return fallback == null ? "" : fallback;
        if (saveKey.startsWith("key.keyboard.keypad.")) {
            String suffix = saveKey.substring("key.keyboard.keypad.".length());
            if (suffix.length() == 1 && suffix.charAt(0) >= '0' && suffix.charAt(0) <= '9') {
                return "KP" + suffix;
            }
            return switch (suffix) {
                case "decimal" -> "KP.";
                case "enter" -> "KPEnt";
                case "add" -> "KP+";
                case "subtract" -> "KP-";
                case "multiply" -> "KP*";
                case "divide" -> "KP/";
                case "num.lock" -> "Num";
                default -> fallback == null ? suffix : fallback;
            };
        }
        return switch (saveKey) {
            case "key.keyboard.left.control" -> "LCtrl";
            case "key.keyboard.right.control" -> "RCtrl";
            case "key.keyboard.left.alt" -> "LAlt";
            case "key.keyboard.right.alt" -> "RAlt";
            case "key.keyboard.left.shift" -> "LShift";
            case "key.keyboard.right.shift" -> "RShift";
            case "key.keyboard.left.win" -> "LWin";
            case "key.keyboard.right.win" -> "RWin";
            default -> fallback == null ? saveKey : fallback;
        };
    }

    public static String modifierLabel(String saveKey) {
        return switch (saveKey) {
            case "key.keyboard.left.control" -> "LCtrl";
            case "key.keyboard.left.alt" -> "LAlt";
            case "key.keyboard.left.shift" -> "LShift";
            case "key.keyboard.right.control" -> "RCtrl";
            case "key.keyboard.right.alt" -> "RAlt";
            case "key.keyboard.right.shift" -> "RShift";
            default -> saveKey;
        };
    }

    /** Target label rectangle for a mouse side-button label, plus font scale (always <= 1.0). */
    public record SideLabelBox(int x, int y, int w, int h, float textScale) {
        public float centerX() { return x + w / 2f; }
        public float centerY() { return y + h / 2f; }
        public boolean inside(int rx, int ry, int rw, int rh) {
            return x >= rx && y >= ry && x + w <= rx + rw && y + h <= ry + rh;
        }
    }

    /**
     * Pure geometry for M5 (index 0, upper) and M4 (index 1, lower) labels given the mouse outer rect.
     * Both boxes lie 100% inside the outer silhouette rectangle, never overlap each other, and are
     * centered on their target rectangles at normal keycap font size whenever the box is wide enough.
     */
    public static SideLabelBox[] sideLabelBoxes(int x, int y, int w, int h, float labelWidth) {
        if (w < 4 || h < 8) return new SideLabelBox[]{ new SideLabelBox(x, y, Math.max(1, w), Math.max(1, h), 0.5f), new SideLabelBox(x, y, Math.max(1, w), Math.max(1, h), 0.5f) };
        int bw = Math.max(8, Math.min(w - 2, Math.round(w * 0.32f)));
        int bh = Math.max(8, Math.min((h - 3) / 2, Math.round(h * 0.14f)));
        int bx = x + Math.max(1, Math.round(w * 0.05f));
        if (bx + bw > x + w - 1) bx = x + w - 1 - bw;
        int y5 = y + Math.round(h * 0.43f);
        int y4 = y + Math.round(h * 0.61f);
        if (y5 < y + 1) y5 = y + 1;
        if (y5 + bh > y + h - 1) y5 = y + h - 1 - bh;
        if (y4 + bh > y + h - 1) y4 = y + h - 1 - bh;
        if (y5 + bh > y4) y5 = Math.max(y + 1, y4 - bh);
        if (y5 < y) y5 = y;
        float safeW = Math.max(1f, labelWidth);
        float scale = Math.min(1.0f, (bw - 2f) / safeW);
        if (scale < 0.25f) scale = 0.25f;
        while (safeW * scale > bw && scale > 0.2f) scale -= 0.01f;
        return new SideLabelBox[]{ new SideLabelBox(bx, y5, bw, bh, scale), new SideLabelBox(bx, y4, bw, bh, scale) };
    }

    public static SideLabelBox sideLabelBox(String saveKey, int x, int y, int w, int h, float labelWidth) {
        SideLabelBox[] boxes = sideLabelBoxes(x, y, w, h, labelWidth);
        return "key.mouse.4".equals(saveKey) ? boxes[1] : boxes[0];
    }
    private KeybindLayout() {}
}

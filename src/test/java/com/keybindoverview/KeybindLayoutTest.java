package com.keybindoverview;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class KeybindLayoutTest {
    private static final Set<String> THREE_BUTTONS = Set.of(
            "key.mouse.left", "key.mouse.right", "key.mouse.middle");
    private static final Set<String> FIVE_BUTTONS = Set.of(
            "key.mouse.left", "key.mouse.right", "key.mouse.middle",
            "key.mouse.4", "key.mouse.5");

    @Test
    void arrowsFormAnInvertedTWithUpCenteredAboveDown() {
        double up = center(KeybindLayout.ROWS.get(3), "key.keyboard.up");
        double down = center(KeybindLayout.ROWS.get(4), "key.keyboard.down");
        double left = center(KeybindLayout.ROWS.get(4), "key.keyboard.left");
        double right = center(KeybindLayout.ROWS.get(4), "key.keyboard.right");
        assertEquals(up, down);
        assertEquals(down - 1, left);
        assertEquals(down + 1, right);
    }

    @Test
    void ordinaryMouseContainsExactlyLeftRightAndMiddle() {
        List<KeybindLayout.MousePart> parts = KeybindLayout.mouseParts(false);
        assertEquals(THREE_BUTTONS, keys(parts));
        assertEquals(3, parts.size());
        assertUnsupportedButtonsAbsent(parts);
    }

    @Test
    void fiveButtonMouseAddsOnlyBackAndForward() {
        List<KeybindLayout.MousePart> parts = KeybindLayout.mouseParts(true);
        assertEquals(FIVE_BUTTONS, keys(parts));
        assertEquals(5, parts.size());
        KeybindLayout.MousePart back = part(parts, "key.mouse.4");
        KeybindLayout.MousePart forward = part(parts, "key.mouse.5");
        assertEquals("M4", back.label());
        assertEquals("M5", forward.label());
        assertTrue(forward.fy1() < back.fy0());
        for (KeybindLayout.MousePart side : List.of(back, forward)) {
            assertTrue(side.fx0() < 0 && side.fx1() <= 0);
            assertTrue(side.fy0() >= 0 && side.fy1() <= 1);
        }
        assertUnsupportedButtonsAbsent(parts);
    }


    @Test
    void standardGlfwCodesMapForwardAboveBackWithoutCrossHitting() {
        assertEquals(3, MouseButtonState.buttonCode("key.mouse.4"));
        assertEquals(4, MouseButtonState.buttonCode("key.mouse.5"));
        assertEquals("gui.keybindoverview.mouse_back", KeybindLayout.mouseSideLabelKey("key.mouse.4"));
        assertEquals("gui.keybindoverview.mouse_forward", KeybindLayout.mouseSideLabelKey("key.mouse.5"));
        List<KeybindLayout.MousePart> parts = KeybindLayout.mouseParts(true);
        KeybindLayout.MousePart back = part(parts, "key.mouse.4");
        KeybindLayout.MousePart forward = part(parts, "key.mouse.5");
        assertTrue(forward.fy0() >= 0.38 && back.fy0() > 0.55, "both side keys move down");
        assertTrue(back.fy0() - forward.fy1() >= 0.06, "a clear gap separates their silhouettes");
        assertTrue(forward.fy0() >= part(parts, "key.mouse.middle").fy1());

        for (KeybindLayout.MousePart expected : List.of(back, forward)) {
            int[] b = KeybindLayout.mousePartBounds(expected, 100, 200, 52, 84);
            int left = b[0];
            int right = b[2];
            int top = b[1];
            int bottom = b[3];
            for (int y = top; y < bottom; y++) {
                for (int x = left; x < right; x++) {
                    assertEquals(expected.saveKey(),
                            KeybindLayout.mousePartAt(parts, 100, 200, 52, 84, x, y).saveKey());
                }
            }
        }
        int gapY = 200 + (int) ((forward.fy1() + back.fy0()) * 84 / 2);
        int sideX = 100 + (int) ((forward.fx0() + forward.fx1()) * 52 / 2);
        assertNull(KeybindLayout.mousePartAt(parts, 100, 200, 52, 84, sideX, gapY));
    }

    @Test
    void onlyRenderedMousePartsCanBeHit() {
        List<KeybindLayout.MousePart> plain = KeybindLayout.mouseParts(false);
        List<KeybindLayout.MousePart> five = KeybindLayout.mouseParts(true);
        for (String id : List.of("key.mouse.4", "key.mouse.5")) {
            KeybindLayout.MousePart part = part(five, id);
            int x = 100 + (int) ((part.fx0() + part.fx1()) * 52 / 2);
            int y = 200 + (int) ((part.fy0() + part.fy1()) * 84 / 2);
            assertEquals(id, KeybindLayout.mousePartAt(five, 100, 200, 52, 84, x, y).saveKey());
            assertNull(KeybindLayout.mousePartAt(plain, 100, 200, 52, 84, x, y));
        }
        for (int y = 180; y < 300; y++) {
            for (int x = 75; x < 170; x++) {
                KeybindLayout.MousePart hit = KeybindLayout.mousePartAt(five, 100, 200, 52, 84, x, y);
                if (hit != null) assertTrue(FIVE_BUTTONS.contains(hit.saveKey()));
            }
        }
    }

    @Test
    void numpadUsesOneStrictFourColumnGrid() {
        String[][] columns = {
                {"key.keyboard.keypad.7", "key.keyboard.keypad.4", "key.keyboard.keypad.1"},
                {"key.keyboard.keypad.8", "key.keyboard.keypad.5", "key.keyboard.keypad.2"},
                {"key.keyboard.keypad.9", "key.keyboard.keypad.6", "key.keyboard.keypad.3"}
        };
        for (String[] column : columns) {
            assertEquals(center(KeybindLayout.ROWS.get(2), column[0]),
                    center(KeybindLayout.ROWS.get(3), column[1]));
            assertEquals(center(KeybindLayout.ROWS.get(2), column[0]),
                    center(KeybindLayout.ROWS.get(4), column[2]));
        }
        assertEquals(center(KeybindLayout.ROWS.get(1), "key.keyboard.keypad.num.lock"),
                center(KeybindLayout.ROWS.get(2), "key.keyboard.keypad.7"));
        assertEquals(center(KeybindLayout.ROWS.get(4), "key.keyboard.keypad.3"),
                center(KeybindLayout.ROWS.get(5), "key.keyboard.keypad.decimal"));
        double zero = center(KeybindLayout.ROWS.get(5), "key.keyboard.keypad.0");
        assertEquals((center(KeybindLayout.ROWS.get(4), "key.keyboard.keypad.1")
                + center(KeybindLayout.ROWS.get(4), "key.keyboard.keypad.2")) / 2, zero);
    }

    @Test
    void allLayoutsUseSharedNonOverlappingPixelGeometry() {
        for (KeybindLayout.LayoutMode mode : KeybindLayout.LayoutMode.values()) {
            var rows = KeybindLayout.rowsFor(mode);
            for (int unit : new int[]{8, 13, 26, 40, 52}) {
                List<KeyboardLayoutMath.Rect> rects = new java.util.ArrayList<>();
                for (int ri = 0; ri < rows.size(); ri++) {
                    double ux = 0;
                    for (KeybindLayout.Key key : rows.get(ri)) {
                        if (!key.isSpacer()) {
                            rects.add(KeyboardLayoutMath.keyRect(8, 78, unit, unit, ri, ux, key));
                        }
                        ux += key.widthUnits();
                    }
                }
                for (int i = 0; i < rects.size(); i++) {
                    var a = rects.get(i);
                    assertTrue(a.x1() > a.x0() && a.y1() > a.y0());
                    for (int j = i + 1; j < rects.size(); j++) {
                        var b = rects.get(j);
                        boolean overlap = Math.max(a.x0(), b.x0()) < Math.min(a.x1(), b.x1())
                                && Math.max(a.y0(), b.y0()) < Math.min(a.y1(), b.y1());
                        assertFalse(overlap, mode + " unit=" + unit + " rects=" + a + " / " + b);
                    }
                }
            }
        }
    }

    private static Set<String> keys(List<KeybindLayout.MousePart> parts) {
        return parts.stream().map(KeybindLayout.MousePart::saveKey).collect(Collectors.toSet());
    }

    private static void assertUnsupportedButtonsAbsent(List<KeybindLayout.MousePart> parts) {
        for (int n = 6; n <= 9; n++) {
            String id = "key.mouse." + n;
            assertTrue(parts.stream().noneMatch(p -> id.equals(p.saveKey())), id);
        }
    }

    private static double center(List<KeybindLayout.Key> row, String id) {
        double x = 0;
        for (KeybindLayout.Key key : row) {
            if (id.equals(key.saveKey())) return x + key.widthUnits() / 2;
            x += key.widthUnits();
        }
        return fail("Missing " + id);
    }

    private static KeybindLayout.MousePart part(List<KeybindLayout.MousePart> parts, String id) {
        return parts.stream().filter(p -> id.equals(p.saveKey())).findFirst().orElseThrow();
    }
}

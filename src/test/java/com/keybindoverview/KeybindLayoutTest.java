package com.keybindoverview;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class KeybindLayoutTest {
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
    void integratedMouseHasFiveIndependentSideRegionsAndTopM9BelowWheel() {
        List<KeybindLayout.MousePart> parts = KeybindLayout.mouseParts(8, true);
        for (int n = 4; n <= 9; n++) {
            String id = "key.mouse." + n;
            assertEquals(1, parts.stream().filter(p -> id.equals(p.saveKey())).count(), id);
        }
        KeybindLayout.MousePart wheel = part(parts, "key.mouse.middle");
        KeybindLayout.MousePart dpi = part(parts, "key.mouse.9");
        assertTrue(dpi.fy0() >= wheel.fy1());
        assertEquals((wheel.fx0() + wheel.fx1()) / 2, (dpi.fx0() + dpi.fx1()) / 2);
        assertTrue(dpi.fx0() >= 0 && dpi.fx1() <= 1);
        for (int n = 4; n <= 8; n++) {
            KeybindLayout.MousePart side = part(parts, "key.mouse." + n);
            assertTrue(side.fx0() < 0 && side.fx1() <= 0);
            assertTrue(side.fy0() >= 0 && side.fy1() <= 1);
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

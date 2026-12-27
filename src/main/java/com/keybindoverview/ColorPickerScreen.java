package com.keybindoverview;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_11909;
import net.minecraft.class_156;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_4185;
import net.minecraft.class_437;

/** Simple palette picker (20 swatches + reset) for one mod group's keyboard color. */
public class ColorPickerScreen extends class_437 {

    private static final int SWATCH = 36;
    private static final int PER_ROW = 10;

    private final class_437 parent;
    private final String groupKey;
    private final String groupDisplay;
    private final List<int[]> swatchRects = new ArrayList<>();
    private final long openMs = class_156.method_658();
    private final Anim.Transition transition = new Anim.Transition(260, 120);
    private int selected = 0;

    public ColorPickerScreen(class_437 parent, String groupKey, String groupDisplay) {
        super(class_2561.method_43469("gui.keybindoverview.picker_title", groupDisplay));
        this.parent = parent;
        this.groupKey = groupKey;
        this.groupDisplay = groupDisplay;
    }

    @Override
    protected void method_25426() {
        int w = PER_ROW * (SWATCH + 6);
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.reset"), b -> {
            KeybindColors.reset(groupKey);
            back();
        }).method_46434(this.field_22789 / 2 - w / 2, this.field_22790 / 2 + SWATCH * 2 + 22, 70, 18).method_46431());
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.cancel"),
                b -> back()).method_46434(this.field_22789 / 2 - w / 2 + 78, this.field_22790 / 2 + SWATCH * 2 + 22, 70, 18).method_46431());
    }

    private void back() {
        if (transition.closing()) return;
        transition.startClose(() -> {
            if (this.field_22787 != null && this.field_22787.field_1755 == this) {
                this.field_22787.method_1507(parent);
            }
        });
    }

    @Override
    public void method_25419() {
        back();
    }

    @Override
    public void method_25394(class_332 g, int mouseX, int mouseY, float delta) {
        // NOTE: never call renderBackground() manually - Screen.render() already blurs once
        // per frame (double blur crashes with SmoothGUI installed).
        super.method_25394(g, mouseX, mouseY, delta);
        g.method_27534(this.field_22793, this.field_22785, this.field_22789 / 2, this.field_22790 / 2 - 70, 0xFFFFFFFF);

        swatchRects.clear();
        int[] palette = KeybindColors.palette();
        int x0 = this.field_22789 / 2 - (PER_ROW * (SWATCH + 6) - 6) / 2;
        int y0 = this.field_22790 / 2 - 44;
        for (int i = 0; i < palette.length; i++) {
            int row = i / PER_ROW;
            int col = i % PER_ROW;
            int x = x0 + col * (SWATCH + 6);
            int y = y0 + row * (SWATCH + 6);
            boolean hovered = mouseX >= x && mouseX < x + SWATCH && mouseY >= y && mouseY < y + SWATCH;
            g.method_25294(x, y, x + SWATCH, y + SWATCH, 0xFF000000 | palette[i]);
            g.method_73198(x, y, SWATCH, SWATCH,
                    hovered ? 0xFFFFFFFF : 0xFF3B3F52);
            if (KeybindColors.isOverride(groupKey)
                    && KeybindColors.overrideValue(groupKey) != null
                    && KeybindColors.overrideValue(groupKey) == palette[i]) {
                g.method_73198(x + 2, y + 2, SWATCH - 4, SWATCH - 4, 0xFF000000);
            }
            if (i == selected) {
                g.method_73198(x - 2, y - 2, SWATCH + 4, SWATCH + 4, 0xFFFFFFFF);
            }
            swatchRects.add(new int[]{x, y, x + SWATCH, y + SWATCH, palette[i]});
        }
        if (transition.tick()) return;
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.method_25294(0, 0, this.field_22789, this.field_22790, overlay);
        }
    }

    @Override
    public boolean method_25404(net.minecraft.class_11908 event) {
        if (transition.tick() || transition.closing()) return true;
        int key = event.comp_4795();
        int total = KeybindColors.palette().length;
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT) {
            selected = Math.floorMod(selected - 1, total);
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT) {
            selected = Math.floorMod(selected + 1, total);
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP) {
            selected = Math.floorMod(selected - PER_ROW, total);
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN) {
            selected = Math.floorMod(selected + PER_ROW, total);
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            KeybindColors.setOverride(groupKey, KeybindColors.palette()[selected]);
            back();
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_R) {
            KeybindColors.reset(groupKey);
            back();
            return true;
        }
        return super.method_25404(event);
    }

    @Override
    public boolean method_25402(class_11909 event, boolean doubled) {
        if (transition.closing()) return true;
        if (event.method_74245() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int[] r : swatchRects) {
                if (event.comp_4798() >= r[0] && event.comp_4798() <= r[2] && event.comp_4799() >= r[1] && event.comp_4799() <= r[3]) {
                    KeybindColors.setOverride(groupKey, r[4]);
                    back();
                    return true;
                }
            }
        }
        return super.method_25402(event, doubled);
    }
}

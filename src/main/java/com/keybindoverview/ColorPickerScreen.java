package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Simple palette picker (20 swatches + reset) for one mod group's keyboard color. */
public class ColorPickerScreen extends Screen {

    private static final int SWATCH = 36;
    private static final int PER_ROW = 10;

    private final Screen parent;
    private final String groupKey;
    private final String groupDisplay;
    private final List<int[]> swatchRects = new ArrayList<>();
    private final Anim.Transition transition = new Anim.Transition(260, 120);
    private int selected = 0;
    private long selectedAtMs = Long.MIN_VALUE / 2;
    private final Anim.Channel[] swatchHover = new Anim.Channel[20];
    private final Anim.Channel previewR = new Anim.Channel(255f);
    private final Anim.Channel previewG = new Anim.Channel(255f);
    private final Anim.Channel previewB = new Anim.Channel(255f);

    {
        for (int i = 0; i < swatchHover.length; i++) swatchHover[i] = new Anim.Channel(0f);
    }

    private void select(int value) {
        int total = KeybindColors.palette().length;
        selected = Math.floorMod(value, total);
        selectedAtMs = Util.getMillis();
    }

    public ColorPickerScreen(Screen parent, String groupKey, String groupDisplay) {
        super(ModLanguage.text("gui.keybindoverview.picker_title", groupDisplay));
        this.parent = parent;
        this.groupKey = groupKey;
        this.groupDisplay = groupDisplay;
    }

    @Override
    protected void init() {
        // start on the colour the group actually uses, not on swatch 0
        int[] pal = KeybindColors.palette();
        int cur = KeybindColors.overrideValue(groupKey) == null
                ? KeybindColors.colorFor(groupKey, 0)
                : (0xFF000000 | KeybindColors.overrideValue(groupKey));
        for (int i = 0; i < pal.length; i++) {
            if ((0xFF000000 | pal[i]) == cur) {
                selected = i;
                break;
            }
        }
        int w = gridWidth();
        // the panel bottom is height/2 + 92, so the buttons have to sit above it
        int by = this.height / 2 + 52;
        addRenderableWidget(Button.builder(ModLanguage.text("gui.keybindoverview.reset"), b -> {
            KeybindColors.reset(groupKey);
            back();
        }).bounds(this.width / 2 - w / 2, by, (w - Ui.S8) / 2, Ui.BTN_H).build());
        addRenderableWidget(Button.builder(ModLanguage.text("gui.keybindoverview.cancel"),
                b -> back()).bounds(this.width / 2 - w / 2 + (w - Ui.S8) / 2 + Ui.S8, by,
                (w - Ui.S8) / 2, Ui.BTN_H).build());
    }

    private int gridWidth() {
        return PER_ROW * (SWATCH + Ui.S4) - Ui.S4;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int w = Math.min(this.width, Math.max(gridWidth(), Ui.narrowW(this.width)) + 2 * Ui.S16);
        Ui.panel(g, (this.width - w) / 2, Math.max(Ui.S8, this.height / 2 - 84), w,
                Math.min(this.height - 2 * Ui.S8, 176), transition.visibility());
    }

    private void back() {
        if (transition.closing()) return;
        transition.startClose(() -> {
            if (this.minecraft != null && this.minecraft.screen == this) {
                this.minecraft.setScreen(parent);
            }
        });
    }

    @Override
    public void onClose() {
        back();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        transition.tick();
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 74,
                Anim.alpha(Ui.TEXT, transition.visibility()));
        Ui.accentRule(g, this.width / 2, this.height / 2 - 74 + this.font.lineHeight + 2,
                Anim.alpha(Ui.ACCENT, transition.visibility()));

        swatchRects.clear();
        int[] palette = KeybindColors.palette();
        int x0 = this.width / 2 - gridWidth() / 2;
        int y0 = this.height / 2 - 56;
        long now = Util.getMillis();
        float selectionPulse = now - selectedAtMs < 180L
                ? (float) Math.sin(Anim.progress(selectedAtMs, now, 180L) * Math.PI) : 0f;
        for (int i = 0; i < palette.length; i++) {
            int row = i / PER_ROW;
            int col = i % PER_ROW;
            int x = x0 + col * (SWATCH + Ui.S4);
            int y = y0 + row * (SWATCH + Ui.S4);
            boolean hovered = mouseX >= x && mouseX < x + SWATCH && mouseY >= y && mouseY < y + SWATCH;
            float hover = swatchHover[i].update(hovered ? 1f : 0f, now, 24f);
            float scale = 1f + hover * 0.035f;
            if (hover > 0.001f) {
                g.pose().pushMatrix();
                g.pose().translate(x + SWATCH / 2f, y + SWATCH / 2f);
                g.pose().scale(scale, scale);
                g.pose().translate(-(x + SWATCH / 2f), -(y + SWATCH / 2f));
            }
            g.fill(x, y, x + SWATCH, y + SWATCH, 0xFF000000 | palette[i]);
            g.renderOutline(x, y, SWATCH, SWATCH, Ui.mix(0xFF3B3F52, Ui.TEXT, hover));
            if (KeybindColors.isOverride(groupKey)
                    && KeybindColors.overrideValue(groupKey) != null
                    && KeybindColors.overrideValue(groupKey) == palette[i]) {
                g.renderOutline(x + 2, y + 2, SWATCH - 4, SWATCH - 4, 0xFF000000);
            }
            if (i == selected) {
                int spread = 2 + Math.round(selectionPulse);
                g.renderOutline(x - spread, y - spread, SWATCH + 2 * spread, SWATCH + 2 * spread,
                        Ui.mix(Ui.TEXT, Ui.ACCENT, selectionPulse * 0.35f));
            }
            if (hover > 0.001f) g.pose().popMatrix();
            swatchRects.add(new int[]{x, y, x + SWATCH, y + SWATCH, palette[i]});
        }

        // preview row: what the group will look like with the highlighted swatch
        int py = y0 + 2 * (SWATCH + Ui.S4) + Ui.S8;
        int targetColor = palette[Math.floorMod(selected, palette.length)];
        int previewColor = (Math.round(previewR.update((targetColor >> 16) & 0xFF, now, 18f)) << 16)
                | (Math.round(previewG.update((targetColor >> 8) & 0xFF, now, 18f)) << 8)
                | Math.round(previewB.update(targetColor & 0xFF, now, 18f));
        g.drawString(this.font, ModLanguage.get("gui.keybindoverview.picker_preview"), x0, py, Ui.TEXT_DIM, false);
        Ui.swatch(g, x0 + this.font.width(ModLanguage.get("gui.keybindoverview.picker_preview")) + Ui.S8,
                py, 10, previewColor);
        g.drawString(this.font, groupDisplay,
                x0 + this.font.width(ModLanguage.get("gui.keybindoverview.picker_preview")) + Ui.S8 + 10 + Ui.S8,
                py, Ui.TEXT, true);
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.fill(0, 0, this.width, this.height, overlay);
        }
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (transition.tick() || !transition.inputReady()) return true;
        int key = event.key();
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT) {
            select(selected - 1);
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT) {
            select(selected + 1);
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP) {
            select(selected - PER_ROW);
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN) {
            select(selected + PER_ROW);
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
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (transition.tick() || !transition.inputReady()) return true;
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int[] r : swatchRects) {
                if (event.x() >= r[0] && event.x() <= r[2] && event.y() >= r[1] && event.y() <= r[3]) {
                    KeybindColors.setOverride(groupKey, r[4]);
                    back();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubled);
    }
}

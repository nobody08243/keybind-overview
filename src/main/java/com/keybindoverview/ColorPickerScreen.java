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
        this.parent = Ui.collapseParent(parent, getClass());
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
        int by = gridY() + gridRows() * (SWATCH + Ui.S4) + 32;
        int btnRowW = Math.min(w, 220);
        int bx = this.width / 2 - btnRowW / 2;
        List<ButtonFlow.Rect> row = CoexistenceFooterLayout.rowRects(bx, btnRowW, by, Ui.BTN_H, Ui.S8, 2);
        addRenderableWidget(Ui.button(font,
                Ui.fittedLabel(font, ModLanguage.text("gui.keybindoverview.reset"), row.get(0).width()),
                "gui.keybindoverview.tooltip.color_reset",
                row.get(0).x(), row.get(0).y(), row.get(0).width(), Ui.BTN_H, b -> {
            KeybindColors.reset(groupKey);
            back();
        }));
        addRenderableWidget(Ui.button(font,
                Ui.fittedLabel(font, ModLanguage.text("gui.keybindoverview.cancel"), row.get(1).width()),
                "gui.keybindoverview.tooltip.cancel",
                row.get(1).x(), row.get(1).y(), row.get(1).width(), Ui.BTN_H, b -> back()));
    }

    private int perRow() {
        return Math.max(2, Math.min(10, (width - 2 * Ui.S16 + Ui.S4) / (SWATCH + Ui.S4)));
    }

    private int gridRows() {
        return (KeybindColors.palette().length + perRow() - 1) / perRow();
    }

    private int gridWidth() {
        return perRow() * (SWATCH + Ui.S4) - Ui.S4;
    }

    private int gridY() {
        int contentHeight = gridRows() * (SWATCH + Ui.S4) + 78;
        int minTop = 32;
        int maxTop = Math.max(minTop, height - (gridRows() * (SWATCH + Ui.S4) + 32 + Ui.BTN_H + Ui.S8) - 4);
        return Math.max(minTop, Math.min(maxTop, (height - contentHeight) / 2 + 24));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int w = Math.min(this.width, Math.max(gridWidth(), Ui.narrowW(this.width)) + 2 * Ui.S16);
        int y = Math.max(Ui.S4, gridY() - 28);
        int bottom = Math.min(this.height - Ui.S4, gridY() + gridRows() * (SWATCH + Ui.S4) + 32 + Ui.BTN_H + Ui.S8);
        Ui.panel(g, (this.width - w) / 2, y, w, Math.max(40, bottom - y), transition.visibility());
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
        g.drawCenteredString(this.font, this.title, this.width / 2, gridY() - 18,
                Anim.alpha(Ui.TEXT, transition.visibility()));
        Ui.accentRule(g, this.width / 2, gridY() - 18 + this.font.lineHeight + 2,
                Anim.alpha(Ui.ACCENT, transition.visibility()));

        swatchRects.clear();
        int[] palette = KeybindColors.palette();
        int x0 = this.width / 2 - gridWidth() / 2;
        int y0 = gridY();
        long now = Util.getMillis();
        float selectionPulse = now - selectedAtMs < 180L
                ? (float) Math.sin(Anim.progress(selectedAtMs, now, 180L) * Math.PI) : 0f;
        for (int i = 0; i < palette.length; i++) {
            int row = i / perRow();
            int col = i % perRow();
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
            if (hovered) Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.color_swatch",
                    mouseX, mouseY, String.format("#%06X", palette[i] & 0xFFFFFF));
        }

        // preview row: what the group will look like with the highlighted swatch
        int py = y0 + gridRows() * (SWATCH + Ui.S4) + Ui.S8;
        Ui.innerBox(g, x0 - 4, py - 3, gridWidth() + 8, font.lineHeight + 7, transition.visibility());
        int targetColor = palette[Math.floorMod(selected, palette.length)];
        int previewColor = (Math.round(previewR.update((targetColor >> 16) & 0xFF, now, 18f)) << 16)
                | (Math.round(previewG.update((targetColor >> 8) & 0xFF, now, 18f)) << 8)
                | Math.round(previewB.update(targetColor & 0xFF, now, 18f));
        String previewLabel = ModLanguage.get("gui.keybindoverview.picker_preview");
        int previewLabelW = this.font.width(previewLabel);
        int nameX = x0 + previewLabelW + Ui.S8 + 10 + Ui.S8;
        int nameMaxW = Math.max(20, gridWidth() - (nameX - x0));
        g.drawString(this.font, previewLabel, x0, py, Ui.TEXT_DIM, false);
        Ui.swatch(g, x0 + previewLabelW + Ui.S8, py, 10, previewColor);
        g.drawString(this.font, KeybindOverviewScreen.clip(this.font, groupDisplay, nameMaxW),
                nameX, py, Ui.TEXT, true);
        Ui.divider(g, x0, y0 + gridRows() * (SWATCH + Ui.S4) + 26, gridWidth(), transition.visibility());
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
            select(selected - perRow());
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN) {
            select(selected + perRow());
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


    Screen kbo$parent() { return parent; }
}

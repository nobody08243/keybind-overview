package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Modal help panel holding the former three footer lines plus short coexistence tips. */
public class HintsScreen extends Screen {
    private final Screen parent;
    private final List<String[]> entries = new ArrayList<>();

    public HintsScreen(Screen parent) {
        super(ModLanguage.text("gui.keybindoverview.hints_title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        entries.clear();
        List<String> internal = KeybindGroups.loadedInternalKeyMods(KeybindGroups.modContainersById());
        String ipn = internal.isEmpty() ? ModLanguage.get("gui.keybindoverview.hints_ipn_jade")
                : ModLanguage.get("gui.keybindoverview.internal_keys", String.join(", ", internal));
        entries.add(new String[]{ipn, Integer.toHexString(Ui.TEXT_DIM)});
        entries.add(new String[]{ModLanguage.get("gui.keybindoverview.legend_badges"), Integer.toHexString(Ui.TEXT)});
        entries.add(new String[]{ModLanguage.get("gui.keybindoverview.footer"), Integer.toHexString(Ui.TEXT_DIM)});
        entries.add(new String[]{ModLanguage.get("gui.keybindoverview.find_active"), Integer.toHexString(0xFFFFFFA0)});
        entries.add(new String[]{ModLanguage.get("gui.keybindoverview.hints_coexist"), Integer.toHexString(Ui.TEXT)});
        entries.add(new String[]{ModLanguage.get("gui.keybindoverview.hints_colorblind"), Integer.toHexString(Ui.TEXT)});

        int panelW = Math.min(700, this.width - 24);
        int closeW = 96;
        addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.back"),
                "gui.keybindoverview.tooltip.cancel", this.width / 2 - closeW / 2, panelBottom() - 30, closeW, Ui.BTN_H, b -> onClose()));
    }

    private int contentWidth() { return Math.min(700, this.width - 24) - Ui.S16 * 2; }

    private int contentHeight() {
        int h = 0;
        for (String[] e : entries) {
            h += this.font.split(Component.literal(e[0]), contentWidth()).size() * 11 + 7;
        }
        return h;
    }

    private int panelTop() {
        int ph = Math.min(this.height - 20, contentHeight() + 78);
        return (this.height - ph) / 2;
    }

    private int panelBottom() { return panelTop() + Math.min(this.height - 20, contentHeight() + 78); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int pw = Math.min(700, this.width - 24);
        int px = (this.width - pw) / 2;
        int py = panelTop();
        int pb = panelBottom();
        g.fill(px, py, px + pw, pb, 0xF01A1D23);
        g.fill(px, py, px + pw, py + 1, 0x6688CCFF);
        g.fill(px, pb - 1, px + pw, pb, 0x3388CCFF);
        g.drawCenteredString(this.font, this.title, this.width / 2, py + 13, 0xFFFFFFFF);
        g.fill(px + 14, py + 28, px + pw - 14, py + 29, 0x3399AAFF);

        int maxBottom = pb - 38;
        int y = py + 38;
        for (String[] e : entries) {
            int color = (int) Long.parseLong(e[1], 16);
            for (FormattedCharSequence seq : this.font.split(Component.literal(e[0]), contentWidth())) {
                if (y + 10 > maxBottom) break;
                g.drawString(this.font, seq, px + Ui.S16, y, color, false);
                y += 11;
            }
            y += 7;
        }
        super.render(g, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.key() == 256) { onClose(); return true; }
        return super.keyPressed(event);
    }
}

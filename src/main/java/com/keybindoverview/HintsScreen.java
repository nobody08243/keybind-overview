package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;

/** Modal help panel holding keybinding hints and coexistence tips with smooth scrolling. */
public class HintsScreen extends Screen {
    private final Screen parent;
    private final Anim.Transition transition = new Anim.Transition(180, 100);
    private final SmoothScroll scroll = new SmoothScroll();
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
        entries.add(new String[]{ModLanguage.get("gui.keybindoverview.hints_coexist"), Integer.toHexString(Ui.TEXT)});
        entries.add(new String[]{ModLanguage.get("gui.keybindoverview.hints_colorblind"), Integer.toHexString(Ui.TEXT)});

        int closeW = Math.min(108, Math.max(64, panelWidth() - Ui.S16 * 2));
        addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.back"),
                "gui.keybindoverview.tooltip.cancel", this.width / 2 - closeW / 2,
                panelBottom() - Ui.BTN_H - 10, closeW, Ui.BTN_H, b -> onClose()));
    }

    private int panelWidth() {
        return Math.max(160, Math.min(700, this.width - 24));
    }

    private int contentWidth() {
        return Math.max(80, panelWidth() - Ui.S16 * 2 - 10);
    }

    private int contentHeight() {
        int h = 0;
        int cw = contentWidth();
        for (String[] e : entries) {
            h += this.font.split(Component.literal(e[0]), cw).size() * 11 + 10;
        }
        return Math.max(12, h);
    }

    private int panelHeight() {
        return Math.max(96, Math.min(this.height - 20, contentHeight() + 84));
    }

    private int panelTop() {
        return Math.max(10, (this.height - panelHeight()) / 2);
    }

    private int panelBottom() {
        return panelTop() + panelHeight();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int pw = panelWidth();
        int px = (this.width - pw) / 2;
        Ui.panel(g, px, panelTop(), pw, panelHeight(), transition.visibility());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int vpH = Math.max(1, (panelBottom() - 36) - (panelTop() + 34));
        scroll.setBounds(contentHeight(), vpH);
        scroll.onWheel(scrollY, 22.0);
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        transition.tick();
        super.render(g, mouseX, mouseY, delta);
        float v = transition.visibility();
        int pw = panelWidth();
        int px = (this.width - pw) / 2;
        int py = panelTop();
        int pb = panelBottom();
        g.drawCenteredString(this.font, KeybindOverviewScreen.clip(this.font, this.title.getString(), pw - Ui.S16 * 2),
                this.width / 2, py + 11, Anim.alpha(Ui.TEXT, v));
        Ui.accentRule(g, this.width / 2, py + 11 + this.font.lineHeight + 2, Anim.alpha(Ui.ACCENT, v));

        int vpTop = py + 34;
        int vpBottom = Math.max(vpTop + 12, pb - 36);
        int vpH = vpBottom - vpTop;
        int cw = contentWidth();
        int totalH = contentHeight();
        Ui.innerBox(g, px + Ui.S12, vpTop - 2, pw - Ui.S12 * 2, vpH + 4, v);
        scroll.setBounds(totalH, vpH);
        double s = scroll.update(Util.getMillis());

        int y = vpTop + 4 - (int) Math.round(s);
        g.enableScissor(px + Ui.S12 + 1, vpTop, px + pw - Ui.S12 - 1, vpBottom);
        try {
            for (int idx = 0; idx < entries.size(); idx++) {
                String[] e = entries.get(idx);
                int color = Anim.alpha((int) Long.parseLong(e[1], 16), v);
                if (idx > 0 && y - 4 >= vpTop && y - 4 <= vpBottom) {
                    Ui.divider(g, px + Ui.S16, y - 4, cw, v * 0.65f);
                }
                for (FormattedCharSequence seq : this.font.split(Component.literal(e[0]), cw)) {
                    if (y + 11 >= vpTop && y <= vpBottom) {
                        g.drawString(this.font, seq, px + Ui.S16, y, color, false);
                    }
                    y += 11;
                }
                y += 10;
            }
        } finally {
            g.disableScissor();
        }
        Ui.scrollbar(g, px + pw - Ui.S12 - 4, vpTop, vpBottom, s, scroll.maxScroll(), totalH, vpH, false, v);

        int overlay = transition.overlayArgb();
        if (overlay != 0) g.fill(0, 0, this.width, this.height, overlay);
    }

    @Override
    public void onClose() {
        if (transition.closing()) return;
        transition.startClose(() -> {
            if (this.minecraft != null && this.minecraft.screen == this) {
                this.minecraft.setScreen(parent);
            }
        });
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.key() == 256) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }
}

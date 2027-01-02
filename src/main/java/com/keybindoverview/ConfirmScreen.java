package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Minimal yes/no confirmation used before destructive or bulk actions.
 *
 * <p>Dangerous actions (delete) start with the focus on "No" and Enter activates whatever is
 * focused, so a stray Enter can never delete anything. The dialog also fires at most once.
 */
public class ConfirmScreen extends Screen {

    private final Screen parent;
    private final Component message;
    private final Component yesLabel;
    private final Component noLabel;
    private final Runnable onConfirm;
    private final boolean danger;
    private final Anim.Transition transition = new Anim.Transition(200, 110);
    private boolean settled = false;

    public ConfirmScreen(Screen parent, Component title, Component message,
                         Component yesLabel, Component noLabel, Runnable onConfirm) {
        this(parent, title, message, yesLabel, noLabel, onConfirm, true);
    }

    public ConfirmScreen(Screen parent, Component title, Component message,
                         Component yesLabel, Component noLabel, Runnable onConfirm, boolean danger) {
        super(title);
        this.parent = Ui.collapseParent(parent, getClass());
        this.message = message;
        this.yesLabel = yesLabel;
        this.noLabel = noLabel;
        this.onConfirm = onConfirm;
        this.danger = danger;
    }

    private int panelTop() {
        return Math.max(Ui.S8, (this.height - panelHeight()) / 2);
    }

    private int panelHeight() {
        int linesH = messageLines().size() * (font.lineHeight + 2);
        int wanted = 14 + font.lineHeight + 10 + linesH + 12 + Ui.BTN_H + 14;
        return Math.min(this.height - 2 * Ui.S8, Math.max(108, wanted));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int w = Ui.dialogW(this.width);
        int x = Ui.dialogX(this.width);
        Ui.panel(g, x, panelTop(), w, panelHeight(), transition.visibility());
    }

    @Override
    protected void init() {
        int w = Ui.dialogW(this.width);
        int x = Ui.dialogX(this.width);
        List<Integer> widths = List.of(Ui.measuredWidth(font, yesLabel), Ui.measuredWidth(font, noLabel));
        int rowW = Math.min(w - 2 * Ui.S12, widths.get(0) + widths.get(1) + Ui.S4);
        int rowX = x + (w - rowW) / 2;
        ButtonFlow.Result flow = ButtonFlow.flow(widths, rowX, buttonY(), rowW, Ui.S4, Ui.BTN_H);
        Button yes = Ui.button(font, yesLabel, "gui.keybindoverview.tooltip.confirm_yes",
                flow.rects().get(0).x(), flow.rects().get(0).y(), flow.rects().get(0).width(), Ui.BTN_H, b -> confirm());
        Button no = Ui.button(font, noLabel, "gui.keybindoverview.tooltip.confirm_no",
                flow.rects().get(1).x(), flow.rects().get(1).y(), flow.rects().get(1).width(), Ui.BTN_H, b -> cancel());
        addRenderableWidget(yes);
        addRenderableWidget(no);
        setFocused(danger ? no : yes);
    }

    private List<FormattedCharSequence> messageLines() {
        return font.split(message, Math.max(80, Ui.dialogW(width) - 2 * Ui.S12));
    }

    private int buttonY() {
        return Math.min(this.height - Ui.BTN_H - Ui.S12, panelTop() + panelHeight() - Ui.BTN_H - 12);
    }

    private void confirm() {
        if (settled) return;
        settled = true;
        leave(() -> {
            try {
                if (onConfirm != null) onConfirm.run();
            } catch (Exception e) {
                LogSanitizer.warn(com.mojang.logging.LogUtils.getLogger(), "Confirm action failed", e);
            } finally {
                if (this.minecraft != null && this.minecraft.screen == this) {
                    settled = false;
                    this.minecraft.setScreen(parent);
                }
            }
        });
    }

    private void cancel() {
        if (settled) return;
        settled = true;
        leave(() -> {
            if (this.minecraft != null && this.minecraft.screen == this) {
                this.minecraft.setScreen(parent);
            }
        });
    }

    private void leave(Runnable done) {
        if (transition.closing()) return;
        transition.startClose(done);
    }

    @Override
    public void onClose() {
        cancel();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (transition.tick() || !transition.inputReady()) return true;
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (transition.tick() || !transition.inputReady()) return true;
        return super.keyPressed(event);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        transition.tick();
        super.render(g, mouseX, mouseY, delta);
        int top = panelTop();
        float v = transition.visibility();
        g.drawCenteredString(this.font, this.title, this.width / 2, top + 12, Anim.alpha(Ui.TEXT, v));
        Ui.accentRule(g, this.width / 2, top + 12 + this.font.lineHeight + 2,
                Anim.alpha(danger ? Ui.HARD : Ui.ACCENT, v));
        List<FormattedCharSequence> lines =
                this.font.split(message, Math.max(80, Ui.dialogW(this.width) - 2 * Ui.S12));
        int y = top + 14 + this.font.lineHeight + 10;
        int maxY = buttonY() - Ui.S8 - this.font.lineHeight;
        for (FormattedCharSequence line : lines) {
            if (y > maxY) break;
            g.drawCenteredString(this.font, line, this.width / 2, y, Anim.alpha(Ui.TEXT_DIM, v));
            y += this.font.lineHeight + 2;
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.fill(0, 0, this.width, this.height, overlay);
        }
    }


    Screen kbo$parent() { return parent; }
}
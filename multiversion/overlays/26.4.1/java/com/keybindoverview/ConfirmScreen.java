package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphicsExtractor;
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
        this.parent = parent;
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
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = (int) this.minecraft.mouseHandler.getScaledXPos(this.minecraft.getWindow());
        int mouseY = (int) this.minecraft.mouseHandler.getScaledYPos(this.minecraft.getWindow());
        float delta = this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);

        super.extractBackground(g);
        int w = Ui.dialogW(this.width);
        int x = Ui.dialogX(this.width);
        Ui.panel(g, x, panelTop(), w, panelHeight(), transition.visibility());
    }

    @Override
    protected void init() {
        int w = Ui.dialogW(this.width);
        int x = Ui.dialogX(this.width);
        List<Integer> widths = List.of(Ui.measuredWidth(font, yesLabel), Ui.measuredWidth(font, noLabel));
        ButtonFlow.Result flow = ButtonFlow.flow(widths, x + Ui.S12, buttonY(), w - 2 * Ui.S12, Ui.S4, Ui.BTN_H);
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
            if (onConfirm != null) onConfirm.run();
        });
    }

    private void cancel() {
        if (settled) return;
        settled = true;
        leave(() -> {
            if (this.minecraft != null && this.minecraft.gui.screen() == this) {
                this.minecraft.gui.setScreen(parent);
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
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = (int) this.minecraft.mouseHandler.getScaledXPos(this.minecraft.getWindow());
        int mouseY = (int) this.minecraft.mouseHandler.getScaledYPos(this.minecraft.getWindow());
        float delta = this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);

        if (transition.tick()) return;
        super.extractRenderState(g);
        int top = panelTop();
        g.centeredText(this.font, this.title, this.width / 2, top + 12,
                Anim.alpha(Ui.TEXT, transition.visibility()));
        Ui.accentRule(g, this.width / 2, top + 12 + this.font.lineHeight + 2,
                Anim.alpha(Ui.ACCENT, transition.visibility()));
        List<FormattedCharSequence> lines =
                this.font.split(message, Math.max(80, Ui.dialogW(this.width) - 2 * Ui.S12));
        int y = top + 14 + this.font.lineHeight + 10;
        for (FormattedCharSequence line : lines) {
            g.centeredText(this.font, line, this.width / 2, y, Ui.TEXT_DIM);
            y += this.font.lineHeight + 2;
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.fill(0, 0, this.width, this.height, overlay);
        }
    }
}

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
        this.parent = parent;
        this.message = message;
        this.yesLabel = yesLabel;
        this.noLabel = noLabel;
        this.onConfirm = onConfirm;
        this.danger = danger;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int w = Ui.dialogW(this.width);
        int x = Ui.dialogX(this.width);
        int h = Math.min(this.height - 2 * Ui.S16, 132);
        Ui.panel(g, x, Math.max(Ui.S8, this.height / 2 - h / 2 - 8), w, h, transition.visibility());
    }

    @Override
    protected void init() {
        int bw = Math.min(140, Math.max(70, (Ui.dialogW(this.width) - 3 * Ui.S8) / 2));
        int y = Math.min(this.height - 40, this.height / 2 + 20);
        Button yes = Button.builder(yesLabel, b -> confirm())
                .bounds(this.width / 2 - bw - Ui.S4, y, bw, Ui.BTN_H).build();
        Button no = Button.builder(noLabel, b -> cancel())
                .bounds(this.width / 2 + Ui.S4, y, bw, Ui.BTN_H).build();
        addRenderableWidget(yes);
        addRenderableWidget(no);
        // Enter activates the focused button; destructive dialogs start on "No".
        setFocused(danger ? no : yes);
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
        if (transition.tick()) return;
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 50,
                Anim.alpha(Ui.TEXT, transition.visibility()));
        Ui.accentRule(g, this.width / 2, this.height / 2 - 50 + this.font.lineHeight + 2,
                Anim.alpha(Ui.ACCENT, transition.visibility()));
        List<FormattedCharSequence> lines =
                this.font.split(message, Math.max(80, Ui.dialogW(this.width) - 2 * Ui.S12));
        int y = this.height / 2 - 30;
        for (FormattedCharSequence line : lines) {
            g.drawCenteredString(this.font, line, this.width / 2, y, Ui.TEXT_DIM);
            y += this.font.lineHeight + 2;
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.fill(0, 0, this.width, this.height, overlay);
        }
    }
}

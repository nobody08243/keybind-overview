package com.keybindoverview;

import org.lwjgl.glfw.GLFW;

import java.util.List;
import net.minecraft.class_11908;
import net.minecraft.class_11909;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_4185;
import net.minecraft.class_437;
import net.minecraft.class_5481;

/**
 * Minimal yes/no confirmation used before destructive or bulk actions.
 *
 * <p>Dangerous actions (delete) start with the focus on "No" and Enter activates whatever is
 * focused, so a stray Enter can never delete anything. The dialog also fires at most once.
 */
public class ConfirmScreen extends class_437 {

    private final class_437 parent;
    private final class_2561 message;
    private final class_2561 yesLabel;
    private final class_2561 noLabel;
    private final Runnable onConfirm;
    private final boolean danger;
    private final Anim.Transition transition = new Anim.Transition(200, 110);
    private boolean settled = false;

    public ConfirmScreen(class_437 parent, class_2561 title, class_2561 message,
                         class_2561 yesLabel, class_2561 noLabel, Runnable onConfirm) {
        this(parent, title, message, yesLabel, noLabel, onConfirm, true);
    }

    public ConfirmScreen(class_437 parent, class_2561 title, class_2561 message,
                         class_2561 yesLabel, class_2561 noLabel, Runnable onConfirm, boolean danger) {
        super(title);
        this.parent = parent;
        this.message = message;
        this.yesLabel = yesLabel;
        this.noLabel = noLabel;
        this.onConfirm = onConfirm;
        this.danger = danger;
    }

    @Override
    protected void method_25426() {
        int bw = Math.min(140, Math.max(70, (this.field_22789 - 40) / 2));
        int y = Math.min(this.field_22790 - 40, this.field_22790 / 2 + 20);
        class_4185 yes = class_4185.method_46430(yesLabel, b -> confirm())
                .method_46434(this.field_22789 / 2 - bw - 4, y, bw, 20).method_46431();
        class_4185 no = class_4185.method_46430(noLabel, b -> cancel())
                .method_46434(this.field_22789 / 2 + 4, y, bw, 20).method_46431();
        method_37063(yes);
        method_37063(no);
        // Enter activates the focused button; destructive dialogs start on "No".
        method_25395(danger ? no : yes);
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
            if (this.field_22787 != null && this.field_22787.field_1755 == this) {
                this.field_22787.method_1507(parent);
            }
        });
    }

    private void leave(Runnable done) {
        if (transition.closing()) return;
        transition.startClose(done);
    }

    @Override
    public void method_25419() {
        cancel();
    }

    @Override
    public boolean method_25402(class_11909 event, boolean doubled) {
        if (transition.tick() || transition.closing()) return true;
        return super.method_25402(event, doubled);
    }

    @Override
    public boolean method_25404(class_11908 event) {
        if (transition.tick() || transition.closing()) return true;
        return super.method_25404(event);
    }

    @Override
    public void method_25394(class_332 g, int mouseX, int mouseY, float delta) {
        if (transition.tick()) return;
        super.method_25394(g, mouseX, mouseY, delta);
        g.method_27534(this.field_22793, this.field_22785, this.field_22789 / 2, this.field_22790 / 2 - 50, 0xFFFFFFFF);
        List<class_5481> lines =
                this.field_22793.method_1728(message, Math.max(80, this.field_22789 - 40));
        int y = this.field_22790 / 2 - 30;
        for (class_5481 line : lines) {
            g.method_35719(this.field_22793, line, this.field_22789 / 2, y, 0xFFE0E0E0);
            y += this.field_22793.field_2000 + 2;
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.method_25294(0, 0, this.field_22789, this.field_22790, overlay);
        }
    }
}

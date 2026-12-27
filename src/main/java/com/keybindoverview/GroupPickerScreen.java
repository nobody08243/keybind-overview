package com.keybindoverview;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_1074;
import net.minecraft.class_11908;
import net.minecraft.class_11909;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_4185;
import net.minecraft.class_437;

/**
 * Lets the player move a keybinding that could not be attributed automatically into another
 * mod group. The choice is stored as a {@code groupOverrides} entry in the mod config.
 */
public class GroupPickerScreen extends class_437 {

    private static final int ROW_H = 14;

    private final KeybindOverviewScreen parent;
    private final Anim.Transition transition = new Anim.Transition(240, 120);
    private final String keybindName;
    private final String display;
    private String entryId;
    private List<KeybindGroups.Group> groups = new ArrayList<>();
    private int scroll = 0;
    private int visibleRows = 1;
    private int selected = 0;
    private int lastSelected = -1;
    private final List<int[]> rowRects = new ArrayList<>();

    public GroupPickerScreen(KeybindOverviewScreen parent, String keybindName, String display) {
        this(parent, keybindName, display, null);
    }

    public GroupPickerScreen(KeybindOverviewScreen parent, String keybindName, String display, String entryId) {
        super(class_2561.method_43469("gui.keybindoverview.regroup_title", display));
        this.parent = parent;
        this.keybindName = keybindName;
        this.display = display;
        this.entryId = entryId;
    }

    @Override
    protected void method_25426() {
        groups = new ArrayList<>(parent.currentGroups());
        int w = Math.min(260, Math.max(110, this.field_22789 - 24));
        int x = (this.field_22789 - w) / 2;
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.regroup_auto"), b -> {
            KeybindColors.setGroupOverride(keybindName, null);
            parent.refreshAfterExternalChange(null);
            method_25419();
        }).method_46434(x, this.field_22790 - 44, w, 18).method_46431());
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.back"), b -> method_25419())
                .method_46434(x, this.field_22790 - 24, w, 18).method_46431());
    }

    private void closeTo(class_437 target) {
        if (transition.closing()) return;
        transition.startClose(() -> {
            if (this.field_22787 != null && this.field_22787.field_1755 == this) {
                this.field_22787.method_1507(target);
            }
        });
    }

    @Override
    public void method_25419() {
        closeTo(parent);
    }

    private void assign(int index) {
        if (index < 0 || index >= groups.size()) return;
        KeybindColors.setGroupOverride(keybindName, groups.get(index).groupKey());
        parent.refreshAfterExternalChange(entryId);
        method_25419();
    }

    @Override
    public boolean method_25402(class_11909 event, boolean doubled) {
        if (transition.tick() || transition.closing()) return true;
        if (doubled) return true;
        if (event.method_74245() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int[] r : rowRects) {
                if (event.comp_4798() >= r[0] && event.comp_4798() <= r[2] && event.comp_4799() >= r[1] && event.comp_4799() <= r[3]) {
                    assign(r[4]);
                    return true;
                }
            }
        }
        return super.method_25402(event, doubled);
    }

    @Override
    public boolean method_25401(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll += scrollY > 0 ? -1 : 1;
        return true;
    }

    @Override
    public boolean method_25404(class_11908 event) {
        if (transition.tick() || transition.closing()) return true;
        int key = event.comp_4795();
        if (key == GLFW.GLFW_KEY_UP) {
            selected = Math.max(0, selected - 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_DOWN) {
            selected = Math.min(Math.max(0, groups.size() - 1), selected + 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            assign(selected);
            return true;
        }
        return super.method_25404(event);
    }

    @Override
    public void method_25394(class_332 g, int mouseX, int mouseY, float delta) {
        super.method_25394(g, mouseX, mouseY, delta);
        if (transition.tick()) return;
        g.method_27534(this.field_22793, this.field_22785, this.field_22789 / 2, 12,
                Anim.alpha(0xFFFFFFFF, transition.visibility()));

        int w = Math.min(260, Math.max(110, this.field_22789 - 24));
        int x = (this.field_22789 - w) / 2;
        int y = 32;
        int bottom = this.field_22790 - 52;
        visibleRows = Math.max(1, (bottom - y) / ROW_H);
        int maxScroll = Math.max(0, groups.size() - visibleRows);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        if (selected != lastSelected) {
            lastSelected = selected;
            if (selected < scroll) scroll = selected;
            if (selected >= scroll + visibleRows) scroll = selected - visibleRows + 1;
        }

        rowRects.clear();
        for (int i = scroll; i < Math.min(groups.size(), scroll + visibleRows); i++) {
            KeybindGroups.Group grp = groups.get(i);
            int rowY = y + (i - scroll) * ROW_H;
            boolean hovered = mouseX >= x && mouseX <= x + w && mouseY >= rowY && mouseY < rowY + ROW_H;
            if (hovered || i == selected) g.method_25294(x - 2, rowY - 1, x + w, rowY + ROW_H, 0x20FFFFFF);
            g.method_51433(this.field_22793, KeybindOverviewScreen.clip(this.field_22793, grp.displayName(), w - 8),
                    x, rowY + 2, 0xFFE8E8E8, true);
            rowRects.add(new int[]{x - 2, rowY, x + w, rowY + ROW_H, i});
        }

        g.method_25300(this.field_22793,
                KeybindOverviewScreen.clip(this.field_22793, class_1074.method_4662("gui.keybindoverview.regroup_footer"), this.field_22789 - 16),
                this.field_22789 / 2, this.field_22790 - 58, 0xFF8A8A8A);
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.method_25294(0, 0, this.field_22789, this.field_22790, overlay);
        }
    }
}

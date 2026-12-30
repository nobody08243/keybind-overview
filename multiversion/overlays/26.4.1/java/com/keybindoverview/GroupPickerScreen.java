package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lets the player move a keybinding that could not be attributed automatically into another
 * mod group. The choice is stored as a {@code groupOverrides} entry in the mod config.
 */
public class GroupPickerScreen extends Screen {

    private static final int ROW_H = 14;

    private final KeybindOverviewScreen parent;
    private final Anim.Transition transition = new Anim.Transition(240, 120);
    private final String keybindName;
    private final String display;
    private String entryId;
    private String currentGroupKey;
    private List<KeybindGroups.Group> groups = new ArrayList<>();
    private int scroll = 0;
    private int visibleRows = 1;
    private int selected = 0;
    private int lastSelected = -1;
    private final List<int[]> rowRects = new ArrayList<>();
    private final Map<String, IndexMarquee.Clock> marqueeClocks = new HashMap<>();

    public GroupPickerScreen(KeybindOverviewScreen parent, String keybindName, String display) {
        this(parent, keybindName, display, null);
    }

    public GroupPickerScreen(KeybindOverviewScreen parent, String keybindName, String display, String entryId) {
        super(ModLanguage.text("gui.keybindoverview.regroup_title", display));
        this.parent = parent;
        this.keybindName = keybindName;
        this.display = display;
        this.entryId = entryId;
    }

    @Override
    protected void init() {
        groups = new ArrayList<>(parent.currentGroups());
        currentGroupKey = null;
        for (KeybindGroups.Group g : groups) {
            for (KeybindGroups.BindEntry e : g.entries()) {
                if (entryId != null && entryId.equals(e.id())) {
                    currentGroupKey = g.groupKey();
                    break;
                }
            }
        }
        int w = Ui.narrowW(this.width);
        int x = Ui.narrowX(this.width);
        addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.regroup_auto"),
                "gui.keybindoverview.tooltip.regroup_auto", x, height - 46, w, Ui.BTN_H, b -> {
            KeybindColors.setGroupOverride(overrideKey(), null);
            parent.refreshAfterExternalChange(entryId);
            onClose();
        }));
        addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.back"),
                "gui.keybindoverview.tooltip.back", x, height - 26, w, Ui.BTN_H, b -> onClose()));
    }


    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = (int) this.minecraft.mouseHandler.getScaledXPos(this.minecraft.getWindow());
        int mouseY = (int) this.minecraft.mouseHandler.getScaledYPos(this.minecraft.getWindow());
        float delta = this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);

        super.extractBackground(g);
        int w = Ui.narrowW(this.width);
        int x = Ui.narrowX(this.width);
        Ui.panel(g, Math.max(0, x - Ui.S12), Ui.S8, Math.min(this.width, w + 2 * Ui.S12),
                this.height - 2 * Ui.S8, transition.visibility());
    }

    private void closeTo(Screen target) {
        if (transition.closing()) return;
        transition.startClose(() -> {
            if (this.minecraft != null && this.minecraft.gui.screen() == this) {
                this.minecraft.gui.setScreen(target);
            }
        });
    }

    @Override
    public void onClose() {
        closeTo(parent);
    }

    /** The reader looks overrides up by entry id, so the writer must use the same key. */
    private String overrideKey() {
        return entryId != null && !entryId.isEmpty() ? entryId : keybindName;
    }

    private void assign(int index) {
        if (index < 0 || index >= groups.size()) return;
        KeybindColors.setGroupOverride(overrideKey(), groups.get(index).groupKey());
        parent.refreshAfterExternalChange(entryId);
        onClose();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (transition.tick() || !transition.inputReady()) return true;
        if (doubled) return true;
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int[] r : rowRects) {
                if (event.x() >= r[0] && event.x() <= r[2] && event.y() >= r[1] && event.y() <= r[3]) {
                    assign(r[4]);
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // the wheel must not reach the list while a transition is running
        if (transition.tick() || !transition.inputReady()) return true;
        scroll += scrollY > 0 ? -1 : 1;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (transition.tick() || !transition.inputReady()) return true;
        int key = event.key();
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
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = (int) this.minecraft.mouseHandler.getScaledXPos(this.minecraft.getWindow());
        int mouseY = (int) this.minecraft.mouseHandler.getScaledYPos(this.minecraft.getWindow());
        float delta = this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);

        transition.tick();
        super.extractRenderState(g);
        g.centeredText(this.font, this.title, this.width / 2, Ui.S12,
                Anim.alpha(Ui.TEXT, transition.visibility()));
        Ui.accentRule(g, this.width / 2, Ui.S12 + this.font.lineHeight + 2,
                Anim.alpha(Ui.ACCENT, transition.visibility()));

        int w = Ui.narrowW(this.width);
        int x = Ui.narrowX(this.width);
        int y = 34;
        int bottom = this.height - 68;
        visibleRows = Math.max(1, (bottom - y) / ROW_H);
        int maxScroll = Math.max(0, groups.size() - visibleRows);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        if (selected != lastSelected) {
            lastSelected = selected;
            if (selected < scroll) scroll = selected;
            if (selected >= scroll + visibleRows) scroll = selected - visibleRows + 1;
        }

        rowRects.clear();
        long marqueeNow = Util.getMillis();
        for (int i = scroll; i < Math.min(groups.size(), scroll + visibleRows); i++) {
            KeybindGroups.Group grp = groups.get(i);
            int rowY = y + (i - scroll) * ROW_H;
            boolean hovered = mouseX >= x && mouseX <= x + w && mouseY >= rowY && mouseY < rowY + ROW_H;
            if (hovered) Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.regroup_entry", mouseX, mouseY);
            boolean isCurrent = grp.groupKey().equals(currentGroupKey);
            if (i == selected) {
                g.fill(x - 3, rowY - 1, x - 1, rowY + ROW_H, Ui.ACCENT);
            } else if (hovered) {
                g.fill(x - 2, rowY - 1, x + w, rowY + ROW_H, 0x18FFFFFF);
            }
            String marker = isCurrent ? ModLanguage.get("gui.keybindoverview.regroup_current") : "";
            int markerW = marker.isEmpty() ? 0 : this.font.width(marker) + Ui.S8;
            int nameWidth = Math.max(1, w - Ui.S8 - markerW);
            IndexMarquee.draw(g, this.font, grp.displayName(), x, rowY + 2, nameWidth,
                    Ui.TEXT, true, marqueeNow, hovered,
                    marqueeClocks.computeIfAbsent(grp.groupKey(), k -> new IndexMarquee.Clock()));
            if (markerW > 0) {
                g.text(this.font, marker, x + w - markerW + Ui.S4, rowY + 2, Ui.OK, true);
            }
            rowRects.add(new int[]{x - 2, rowY, x + w, rowY + ROW_H, i});
        }

        g.centeredText(this.font,
                KeybindOverviewScreen.clip(this.font, ModLanguage.get("gui.keybindoverview.regroup_footer"), this.width - 2 * Ui.S8),
                this.width / 2, this.height - 60, Ui.TEXT_DIM);
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.fill(0, 0, this.width, this.height, overlay);
        }
    }
}

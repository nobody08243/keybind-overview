package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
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

    private static final int ROW_H = 18;

    private final KeybindOverviewScreen parent;
    private final Anim.Transition transition = new Anim.Transition(240, 120);
    private final String keybindName;
    private final String display;
    private String entryId;
    private String currentGroupKey;
    private List<KeybindGroups.Group> groups = new ArrayList<>();
    private final SmoothScroll listScroll = new SmoothScroll();
    private double renderedScroll;
    private int viewTop, viewBottom;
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
        this.parent = Ui.collapseParent(parent, getClass());
        this.keybindName = keybindName;
        this.display = display;
        this.entryId = entryId;
    }

    @Override
    protected void init() {
        refreshCurrentMarker();
        int w = Ui.narrowW(this.width);
        int x = Ui.narrowX(this.width);
        List<ButtonFlow.Rect> row = CoexistenceFooterLayout.rowRects(x, w, height - Ui.BTN_H - 12, Ui.BTN_H, Ui.S8, 2);
        addRenderableWidget(Ui.button(font,
                Ui.fittedLabel(font, ModLanguage.text("gui.keybindoverview.regroup_auto"), row.get(0).width()),
                "gui.keybindoverview.tooltip.regroup_auto",
                row.get(0).x(), row.get(0).y(), row.get(0).width(), Ui.BTN_H, b -> {
            KeybindColors.setGroupOverride(overrideKey(), null);
            parent.refreshAfterExternalChange(entryId);
            refreshCurrentMarker();
            onClose();
        }));
        addRenderableWidget(Ui.button(font,
                Ui.fittedLabel(font, ModLanguage.text("gui.keybindoverview.back"), row.get(1).width()),
                "gui.keybindoverview.tooltip.back",
                row.get(1).x(), row.get(1).y(), row.get(1).width(), Ui.BTN_H, b -> onClose()));
    }


    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int w = Ui.narrowW(this.width);
        int x = Ui.narrowX(this.width);
        Ui.panel(g, Math.max(0, x - Ui.S12), Ui.S8, Math.min(this.width, w + 2 * Ui.S12),
                this.height - 2 * Ui.S8, transition.visibility());
    }

    private void closeTo(Screen target) {
        if (transition.closing()) return;
        transition.startClose(() -> {
            if (this.minecraft != null && this.minecraft.screen == this) {
                this.minecraft.setScreen(target);
            }
        });
    }

    @Override
    public void onClose() {
        closeTo(parent);
    }

    /** The reader looks overrides up by entry id, so the writer must use the same key. */
    private void refreshCurrentMarker() {
        groups = new ArrayList<>(parent.currentGroups());
        List<String> keys = new ArrayList<>();
        List<List<String>> ids = new ArrayList<>();
        for (KeybindGroups.Group g : groups) {
            keys.add(g.groupKey());
            List<String> gid = new ArrayList<>();
            for (KeybindGroups.BindEntry e : g.entries()) gid.add(e.id());
            ids.add(gid);
        }
        currentGroupKey = GroupPickerModel.currentGroupKey(keys, ids, entryId);
        int idx = GroupPickerModel.selectedIndex(keys, currentGroupKey);
        if (idx >= 0) selected = idx;
    }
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
                if (event.y() >= viewTop && event.y() < viewBottom && event.x() >= r[0] && event.x() <= r[2] && event.y() >= r[1] && event.y() <= r[3]) {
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
        listScroll.setBounds(groups.size() * ROW_H, Math.max(1, viewBottom - viewTop));
        listScroll.onWheel(scrollY, ROW_H * SmoothScroll.DEFAULT_STEP_LINES);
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
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        transition.tick();
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(this.font, this.title, this.width / 2, Ui.S12,
                Anim.alpha(Ui.TEXT, transition.visibility()));
        Ui.accentRule(g, this.width / 2, Ui.S12 + this.font.lineHeight + 2,
                Anim.alpha(Ui.ACCENT, transition.visibility()));

        int w = Ui.narrowW(this.width);
        int x = Ui.narrowX(this.width);
        int y = 34;
        int bottom = Math.max(y + ROW_H, this.height - Ui.BTN_H - 34);
        visibleRows = Math.max(1, (bottom - y) / ROW_H);
        int vpTop = y;
        int vpH = Math.max(ROW_H, visibleRows * ROW_H);
        viewTop = vpTop;
        viewBottom = vpTop + vpH;
        Ui.innerBox(g, x - 4, vpTop - 2, w + 8, vpH + 4, transition.visibility());
        listScroll.setBounds(groups.size() * ROW_H, vpH);
        if (selected != lastSelected) {
            lastSelected = selected;
            listScroll.ensureIndexVisible(selected, ROW_H, vpH);
        }
        double s = listScroll.update(Util.getMillis());
        renderedScroll = s;
        int start = SmoothScroll.firstDrawnIndex(s, ROW_H, groups.size());
        int end = SmoothScroll.lastDrawnExclusive(s, ROW_H, vpH, groups.size());
        rowRects.clear();
        long marqueeNow = Util.getMillis();
        g.enableScissor(x - 4, vpTop, x + w + 2, viewBottom);
        try {
        for (int i = start; i < end; i++) {
            KeybindGroups.Group grp = groups.get(i);
            int rowY = SmoothScroll.rowScreenY(vpTop, ROW_H, i, s);
            boolean hovered = mouseY >= vpTop && mouseY < viewBottom && mouseX >= x && mouseX <= x + w && mouseY >= rowY && mouseY < rowY + ROW_H;
            if (hovered) Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.regroup_entry", mouseX, mouseY);
            boolean isCurrent = grp.groupKey().equals(currentGroupKey);
            if (i == selected) {
                g.fill(x - 2, rowY, x + w, rowY + ROW_H, 0x2466CCFF);
                g.fill(x - 2, rowY, x, rowY + ROW_H, Ui.ACCENT);
            } else if (hovered) {
                g.fill(x - 2, rowY, x + w, rowY + ROW_H, 0x18FFFFFF);
            }
            String marker = isCurrent ? ModLanguage.get("gui.keybindoverview.regroup_current") : "";
            int markerW = marker.isEmpty() ? 0 : this.font.width(marker) + Ui.S8;
            int nameWidth = Math.max(1, w - Ui.S8 - markerW);
            IndexMarquee.draw(g, this.font, grp.displayName(), x + 2, rowY + (ROW_H - this.font.lineHeight) / 2, nameWidth,
                    Ui.TEXT, true, marqueeNow, hovered,
                    marqueeClocks.computeIfAbsent(grp.groupKey(), k -> new IndexMarquee.Clock()));
            if (markerW > 0) {
                g.drawString(this.font, marker, x + w - markerW + Ui.S4, rowY + (ROW_H - this.font.lineHeight) / 2, Ui.OK, true);
            }
            rowRects.add(new int[]{x - 2, rowY, x + w, rowY + ROW_H, i});
        }
        } finally { g.disableScissor(); }
        Ui.scrollbar(g, x + w + 1, vpTop, viewBottom, s, listScroll.maxScroll(),
                groups.size() * ROW_H, vpH, false, transition.visibility());
        if (groups.isEmpty()) {
            g.drawCenteredString(this.font, KeybindOverviewScreen.clip(this.font,
                    ModLanguage.get("gui.keybindoverview.no_results"), Math.max(40, w - 8)),
                    x + w / 2, vpTop + Math.max(2, (vpH - this.font.lineHeight) / 2), Ui.TEXT_DIM);
        }

        Ui.divider(g, x, this.height - Ui.BTN_H - 17, w, transition.visibility());
        g.drawCenteredString(this.font,
                KeybindOverviewScreen.clip(this.font, ModLanguage.get("gui.keybindoverview.regroup_footer"), this.width - 2 * Ui.S8),
                this.width / 2, this.height - Ui.BTN_H - 30, Ui.TEXT_DIM);
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.fill(0, 0, this.width, this.height, overlay);
        }
    }


    Screen kbo$parent() { return parent; }
}

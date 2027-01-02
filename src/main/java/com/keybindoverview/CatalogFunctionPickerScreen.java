package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** Searchable multi-select picker for concrete runtime functions, independent of their keys. */
public final class CatalogFunctionPickerScreen extends Screen {
    private static final int ROW_H = 28;
    private final Screen parent;
    private final Consumer<List<CoexistenceCatalogs.FunctionRef>> onDone;
    private final Map<String, CoexistenceCatalogs.FunctionRef> selected = new LinkedHashMap<>();
    private final List<Choice> all = new ArrayList<>();
    private List<Choice> filtered = List.of();
    private final List<ButtonFlow.Rect> rows = new ArrayList<>();
    private EditBox search;
    private final SmoothScroll listScroll = new SmoothScroll();
    private double renderedScroll;
    private int listTop;
    private int listBottom;

    private record Choice(CoexistenceCatalogs.FunctionRef ref, KeybindGroups.Group group,
                          KeybindGroups.BindEntry entry, int modColor) {}

    public CatalogFunctionPickerScreen(Screen parent, List<CoexistenceCatalogs.FunctionRef> initial,
                                       Consumer<List<CoexistenceCatalogs.FunctionRef>> onDone) {
        super(ModLanguage.text("gui.keybindoverview.catalog_function_picker"));
        this.parent = Ui.collapseParent(parent, getClass());
        this.onDone = onDone;
        if (initial != null) for (var ref : initial) selected.put(ref.key(), ref);
    }

    @Override
    protected void init() {
        int x = Ui.wideX(width);
        int w = Ui.wideW(width);
        all.clear();
        List<KeybindGroups.Group> groups = KeybindGroups.collect(minecraft);
        KeybindColors.assignGroupColors(groups.stream().map(KeybindGroups.Group::groupKey).toList());
        for (int i = 0; i < groups.size(); i++) {
            KeybindGroups.Group group = groups.get(i);
            int color = KeybindColors.colorFor(group.groupKey(), i);
            for (KeybindGroups.BindEntry entry : group.entries()) {
                var ref = new CoexistenceCatalogs.FunctionRef(entry.functionModId(), entry.ruleId());
                all.add(new Choice(ref, group, entry, color));
            }
        }
        search = new EditBox(font, x, 30, w, Ui.BTN_H, Component.empty());
        search.setMaxLength(128);
        search.setHint(ModLanguage.text("gui.keybindoverview.catalog_function_search_hint"));
        search.setResponder(value -> applyFilter());
        Ui.tooltip(search, "gui.keybindoverview.tooltip.catalog_function_search");
        addRenderableWidget(search);
        int actionY = height - Ui.BTN_H - Ui.S8;
        int doneW = Math.max(68, Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.catalog_function_done")));
        int cancelW = Math.max(54, Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.cancel")));
        if (doneW + cancelW + Ui.S8 <= w) {
            int doneX = x + w - doneW;
            int cancelX = doneX - Ui.S4 - cancelW;
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.cancel"),
                    "gui.keybindoverview.tooltip.cancel", cancelX, actionY, cancelW, Ui.BTN_H, b -> onClose()));
            doneBtn = addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.catalog_function_done"),
                    "gui.keybindoverview.tooltip.catalog_function_done", doneX, actionY, doneW, Ui.BTN_H,
                    b -> onDone.accept(List.copyOf(selected.values()))));
        } else {
            ButtonFlow.Result actions = ButtonFlow.flow(List.of(cancelW, doneW), x, actionY, w, Ui.S4, Ui.BTN_H);
            addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.cancel",
                    "gui.keybindoverview.tooltip.cancel", actions.rects().get(0), b -> onClose()));
            doneBtn = addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.catalog_function_done",
                    "gui.keybindoverview.tooltip.catalog_function_done", actions.rects().get(1),
                    b -> onDone.accept(List.copyOf(selected.values()))));
        }
        listTop = 58;
        listBottom = Math.max(listTop + ROW_H, actionY - 10);
        applyFilter();
    }

    private net.minecraft.client.gui.components.Button doneBtn;

    private void applyFilter() {
        String query = search == null ? "" : search.getValue().trim();
        boolean active = !query.isEmpty();
        List<Choice> strong = new ArrayList<>();
        List<Choice> weak = new ArrayList<>();
        for (Choice choice : all) {
            if (!active) {
                strong.add(choice);
                continue;
            }
            int q = SearchUtil.entryQuality(query, choice.entry(), choice.group());
            if (q >= 2) strong.add(choice);
            else if (q == 1) weak.add(choice);
        }
        List<Choice> merged = new ArrayList<>(strong);
        for (Choice w : weak) if (!merged.contains(w)) merged.add(w);
        filtered = List.copyOf(merged);
        listScroll.setBounds(filtered.size() * ROW_H, listBottom - listTop);
    }

    private int visible() { return Math.max(1, (listBottom - listTop) / ROW_H); }

    @Override public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int i = 0; i < rows.size(); i++) if (rows.get(i).contains(event.x(), event.y()) && event.y() >= listTop && event.y() < listBottom) {
                int idx = SmoothScroll.rowIndexAt(event.y(), listTop, ROW_H, renderedScroll);
                if (idx < 0 || idx >= filtered.size()) continue;
                Choice choice = filtered.get(idx);
                String key = choice.ref().key();
                if (selected.containsKey(key)) selected.remove(key);
                else selected.put(key, choice.ref());
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        listScroll.setBounds(filtered.size() * ROW_H, listBottom - listTop);
        listScroll.onWheel(scrollY, ROW_H * SmoothScroll.DEFAULT_STEP_LINES);
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int x = Math.max(0, Ui.wideX(width) - Ui.S8);
        int w = Math.min(width - x, Ui.wideW(width) + 2 * Ui.S8);
        Ui.panel(g, x, Ui.S4, w, height - 2 * Ui.S4, 1f);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int x = Ui.wideX(width);
        int w = Ui.wideW(width);
        g.drawCenteredString(font, title, width / 2, Ui.S8, Ui.TEXT);
        Ui.accentRule(g, width / 2, Ui.S8 + font.lineHeight + 2, Ui.ACCENT);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_function_selected", selected.size()),
                x, listTop - 10, Ui.TEXT_DIM, false);
        Ui.innerBox(g, x, listTop, w, Math.max(ROW_H, listBottom - listTop), 1f);
        rows.clear();
        listScroll.setBounds(filtered.size() * ROW_H, listBottom - listTop);
        int vpTop = listTop;
        int vpBottom = listBottom;
        int vpH = Math.max(1, vpBottom - vpTop);
        listScroll.setBounds(filtered.size() * ROW_H, vpH);
        double s = listScroll.update(System.currentTimeMillis());
        renderedScroll = s;
        int start = SmoothScroll.firstDrawnIndex(s, ROW_H, filtered.size());
        int end = SmoothScroll.lastDrawnExclusive(s, ROW_H, vpH, filtered.size());
        g.enableScissor(x - 4, vpTop, x + w, vpBottom);
        try {
        for (int index = start; index < end; index++) {
            Choice choice = filtered.get(index);
            int y = SmoothScroll.rowScreenY(vpTop, ROW_H, index, s);
            ButtonFlow.Rect rect = new ButtonFlow.Rect(x + 2, y, w - 4, ROW_H - 2);
            rows.add(rect);
            boolean checked = selected.containsKey(choice.ref().key());
            if (checked) {
                g.fill(rect.x(), y, rect.right(), rect.bottom(), 0x2666CCFF);
                g.fill(rect.x(), y, rect.x() + 2, rect.bottom(), Ui.ACCENT);
            } else if (rect.contains(mouseX, mouseY)) {
                g.fill(rect.x(), y, rect.right(), rect.bottom(), 0x18FFFFFF);
            }
            g.drawString(font, checked ? "✓" : "+", rect.x() + 6, y + 7, checked ? Ui.OK : Ui.TEXT_DIM, false);
            Ui.swatch(g, rect.x() + 18, y + 9, 6, choice.modColor());
            int maxChipW = Math.max(36, rect.width() / 3);
            String clippedKey = KeybindOverviewScreen.clip(font, choice.entry().keyText(), maxChipW - Ui.S8);
            int chipW = font.width(clippedKey) + Ui.S8;
            int chipH = font.lineHeight + 3;
            int chipX = rect.right() - chipW - 4;
            Ui.keycap(g, font, chipX, y + (ROW_H - 2 - chipH) / 2, chipH, clippedKey,
                    choice.entry().hasConflict() ? Ui.HARD : Ui.CHIP_EDGE,
                    choice.entry().unbound() ? Ui.TEXT_FAINT : Ui.TEXT);
            int textMax = Math.max(20, chipX - (rect.x() + 28) - 6);
            g.drawString(font, KeybindOverviewScreen.clip(font, choice.entry().display(), textMax),
                    rect.x() + 28, y + 2, Ui.functionNameColor(), true);
            g.drawString(font, KeybindOverviewScreen.clip(font, choice.group().displayName() + " · "
                    + choice.ref().keybindingId(), textMax), rect.x() + 28, y + 14, Ui.TEXT_DIM, false);
            if (rect.contains(mouseX, mouseY) && mouseY >= vpTop && mouseY < vpBottom) Ui.hoverTooltip(g, font,
                    "gui.keybindoverview.tooltip.catalog_function_row", mouseX, mouseY);
        }
        } finally { g.disableScissor(); }
        Ui.scrollbar(g, x + w - 4, vpTop + 1, vpBottom - 1, s, listScroll.maxScroll(),
                filtered.size() * ROW_H, vpH, false, 1f);
        if (filtered.isEmpty()) {
            String empty = KeybindOverviewScreen.clip(font, ModLanguage.get("gui.keybindoverview.catalog_function_empty"), Math.max(40, w - Ui.S16));
            g.drawCenteredString(font, empty, x + w / 2, vpTop + Math.max(6, (vpH - font.lineHeight) / 2), Ui.TEXT_DIM);
        }
        Ui.divider(g, x, listBottom + 4, w, 1f);
        if (doneBtn != null && !selected.isEmpty()) {
            g.renderOutline(doneBtn.getX() - 1, doneBtn.getY() - 1,
                    doneBtn.getWidth() + 2, doneBtn.getHeight() + 2, Ui.ACCENT);
        }
    }


    Screen kbo$parent() { return parent; }
}

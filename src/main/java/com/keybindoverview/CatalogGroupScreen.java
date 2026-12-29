package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Edits one group. Mods can be added and removed individually without hand-editing JSON. */
public final class CatalogGroupScreen extends Screen {
    private static final int ROW_H = 22;
    private final Screen parent;
    private final Consumer<CoexistenceCatalogs.Group> onSave;
    private final String id;
    private final List<String> mods;
    private EditBox nameBox;
    private EditBox descriptionBox;
    private EditBox modBox;
    private int selected;
    private int scroll;
    private int listTop;
    private int listBottom;
    private String error;
    private final List<ButtonFlow.Rect> rows = new ArrayList<>();

    public CatalogGroupScreen(Screen parent, CoexistenceCatalogs.Group group,
                              Consumer<CoexistenceCatalogs.Group> onSave) {
        super(ModLanguage.text(group == null ? "gui.keybindoverview.catalog_group_add" : "gui.keybindoverview.catalog_group_edit"));
        this.parent = parent;
        this.onSave = onSave;
        this.id = group == null ? "group-" + Long.toString(System.currentTimeMillis(), 36) : group.id();
        this.mods = new ArrayList<>(group == null ? List.of() : group.mods());
        this.selected = 0;
        this.pendingName = group == null ? this.id : group.name();
        this.pendingDescription = group == null ? "" : group.description();
    }

    private final String pendingName;
    private final String pendingDescription;

    @Override
    protected void init() {
        int x = Ui.narrowX(width);
        int w = Ui.narrowW(width);
        nameBox = field(x, 30, w, pendingName, "catalog_group_name");
        descriptionBox = field(x, 58, w, pendingDescription, "catalog_group_description");
        int addW = Math.min(w, Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.catalog_mod_add")));
        modBox = field(x, 86, Math.max(40, w - addW - Ui.S4), "", "catalog_mod_field");
        modBox.setHint(ModLanguage.text("gui.keybindoverview.catalog_mod_hint"));
        addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.catalog_mod_add"),
                "gui.keybindoverview.tooltip.catalog_mod_add", x + w - addW, 86, addW, Ui.BTN_H, b -> addMod()));

        List<String> keys = List.of("catalog_mod_remove", "save", "cancel");
        List<Integer> widths = keys.stream().map(k -> Ui.measuredWidth(font,
                ModLanguage.text("gui.keybindoverview." + k))).toList();
        ButtonFlow.Result measured = ButtonFlow.flow(widths, 0, 0, w, Ui.S4, Ui.BTN_H);
        int actionY = Math.max(140, height - measured.bottom() - Ui.S8);
        ButtonFlow.Result actions = ButtonFlow.flow(widths, x, actionY, w, Ui.S4, Ui.BTN_H);
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            Runnable action = switch (key) {
                case "catalog_mod_remove" -> this::removeMod;
                case "save" -> this::save;
                default -> this::onClose;
            };
            addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview." + key,
                    "gui.keybindoverview.tooltip." + key, actions.rects().get(i), b -> action.run()));
        }
        listTop = 118;
        listBottom = Math.max(listTop + ROW_H, actionY - Ui.S8);
    }

    private EditBox field(int x, int y, int w, String value, String key) {
        EditBox box = new EditBox(font, x, y, w, Ui.BTN_H, Component.empty());
        box.setMaxLength(512);
        box.setValue(value);
        box.setHint(ModLanguage.text("gui.keybindoverview." + key));
        Ui.tooltip(box, "gui.keybindoverview.tooltip." + key);
        addRenderableWidget(box);
        return box;
    }

    private void addMod() {
        String value = CoexistenceCatalogs.normalizeModId(modBox.getValue());
        if (!CoexistenceCatalogs.validId(value)) {
            error = ModLanguage.get("gui.keybindoverview.catalog_invalid_mod", value);
            return;
        }
        if (!mods.contains(value)) mods.add(value);
        selected = mods.indexOf(value);
        modBox.setValue("");
        error = null;
    }

    private void removeMod() {
        if (mods.isEmpty()) return;
        mods.remove(selected);
        selected = Math.max(0, Math.min(selected, mods.size() - 1));
    }

    private void save() {
        if (nameBox.getValue().isBlank()) {
            error = ModLanguage.get("gui.keybindoverview.catalog_invalid_group");
            return;
        }
        onSave.accept(new CoexistenceCatalogs.Group(id, nameBox.getValue(), descriptionBox.getValue(), mods));
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int i = 0; i < rows.size(); i++) if (rows.get(i).contains(event.x(), event.y())) {
                selected = scroll + i;
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int visible = Math.max(1, (listBottom - listTop) / ROW_H);
        scroll = Math.max(0, Math.min(Math.max(0, mods.size() - visible), scroll + (scrollY > 0 ? -1 : 1)));
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int x = Ui.narrowX(width);
        int w = Ui.narrowW(width);
        g.drawCenteredString(font, title, width / 2, 10, Ui.TEXT);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_group_name"), x, 20, Ui.TEXT_DIM, false);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_group_description"), x, 48, Ui.TEXT_DIM, false);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_mod_list"), x, 108, Ui.TEXT_DIM, false);
        rows.clear();
        int visible = Math.max(1, (listBottom - listTop) / ROW_H);
        scroll = Math.max(0, Math.min(Math.max(0, mods.size() - visible), scroll));
        for (int slot = 0; slot < visible && scroll + slot < mods.size(); slot++) {
            int index = scroll + slot;
            int y = listTop + slot * ROW_H;
            ButtonFlow.Rect rect = new ButtonFlow.Rect(x, y, w, ROW_H - 2);
            rows.add(rect);
            if (index == selected) g.fill(x, y, x + w, rect.bottom(), 0x20FFFFFF);
            g.drawString(font, mods.get(index), x + 4, y + 5, Ui.TEXT, false);
            if (rect.contains(mouseX, mouseY)) Ui.hoverTooltip(g, font,
                    "gui.keybindoverview.tooltip.catalog_mod_row", mouseX, mouseY);
        }
        if (error != null) g.drawString(font, KeybindOverviewScreen.clip(font, error, w), x, listBottom + 2, Ui.FAIL, false);
    }
}

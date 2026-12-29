package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Catalog metadata and group editor; nothing reaches disk until Save succeeds. */
public final class CatalogEditScreen extends Screen {
    private static final int ROW_H = 24;
    private final CatalogScreen parent;
    private final boolean isNew;
    private final String originalId;
    private CoexistenceCatalogs.Catalog draft;
    private EditBox idBox;
    private EditBox nameBox;
    private EditBox authorBox;
    private EditBox descriptionBox;
    private int selected;
    private int scroll;
    private int listTop;
    private int listBottom;
    private final List<ButtonFlow.Rect> rows = new ArrayList<>();

    public CatalogEditScreen(CatalogScreen parent, CoexistenceCatalogs.Catalog catalog, boolean isNew) {
        super(ModLanguage.text(isNew ? "gui.keybindoverview.catalog_new" : "gui.keybindoverview.catalog_edit"));
        this.parent = parent;
        this.draft = catalog;
        this.originalId = catalog.id();
        this.isNew = isNew;
    }

    @Override
    protected void init() {
        int x = Ui.narrowX(width);
        int w = Ui.narrowW(width);
        idBox = field(x, 30, w, draft.id(), "catalog_field_id");
        idBox.setEditable(isNew);
        nameBox = field(x, 58, w, draft.name(), "catalog_field_name");
        authorBox = field(x, 86, w, draft.author(), "catalog_field_author");
        descriptionBox = field(x, 114, w, draft.description(), "catalog_field_description");

        List<String> keys = List.of("catalog_enable", "catalog_group_add", "catalog_group_edit",
                "catalog_group_delete", "save", "cancel");
        List<Component> labels = new ArrayList<>();
        for (String key : keys) labels.add(ModLanguage.text("gui.keybindoverview." + key));
        List<Integer> widths = labels.stream().map(c -> Ui.measuredWidth(font, c)).toList();
        ButtonFlow.Result measure = ButtonFlow.flow(widths, 0, 0, w, Ui.S4, Ui.BTN_H);
        int actionY = Math.max(150, height - measure.bottom() - Ui.S8);
        ButtonFlow.Result actions = ButtonFlow.flow(widths, x, actionY, w, Ui.S4, Ui.BTN_H);
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            Runnable action = switch (key) {
                case "catalog_enable" -> this::toggleEnabled;
                case "catalog_group_add" -> this::addGroup;
                case "catalog_group_edit" -> this::editGroup;
                case "catalog_group_delete" -> this::deleteGroup;
                case "save" -> this::save;
                default -> this::onClose;
            };
            Button button = Ui.measuredButton(font, "gui.keybindoverview." + key,
                    "gui.keybindoverview.tooltip." + key, actions.rects().get(i), b -> action.run());
            if (key.equals("catalog_enable")) button.setMessage(ModLanguage.text(draft.enabled()
                    ? "gui.keybindoverview.catalog_disable" : "gui.keybindoverview.catalog_enable"));
            addRenderableWidget(button);
        }
        listTop = 146;
        listBottom = Math.max(listTop + ROW_H, actionY - Ui.S8);
    }

    private EditBox field(int x, int y, int w, String value, String key) {
        EditBox box = new EditBox(font, x, y, w, Ui.BTN_H, Component.empty());
        box.setMaxLength(256);
        box.setValue(value);
        box.setResponder(s -> updateDraft());
        Ui.tooltip(box, "gui.keybindoverview.tooltip." + key);
        addRenderableWidget(box);
        return box;
    }

    private void updateDraft() {
        if (idBox == null || nameBox == null || authorBox == null || descriptionBox == null) return;
        draft = new CoexistenceCatalogs.Catalog(idBox.getValue(), nameBox.getValue(), authorBox.getValue(),
                descriptionBox.getValue(), draft.enabled(), draft.groups());
    }

    private void toggleEnabled() {
        updateDraft();
        draft = draft.enabled(!draft.enabled());
        clearWidgets();
        init();
    }

    private void addGroup() {
        updateDraft();
        minecraft.setScreen(new CatalogGroupScreen(this, null, this::acceptGroup));
    }

    private void editGroup() {
        if (draft.groups().isEmpty()) return;
        updateDraft();
        minecraft.setScreen(new CatalogGroupScreen(this, draft.groups().get(selected), group -> {
            List<CoexistenceCatalogs.Group> groups = new ArrayList<>(draft.groups());
            groups.set(selected, group);
            draft = new CoexistenceCatalogs.Catalog(draft.id(), draft.name(), draft.author(),
                    draft.description(), draft.enabled(), groups);
            minecraft.setScreen(this);
        }));
    }

    private void acceptGroup(CoexistenceCatalogs.Group group) {
        List<CoexistenceCatalogs.Group> groups = new ArrayList<>(draft.groups());
        groups.add(group);
        selected = groups.size() - 1;
        draft = new CoexistenceCatalogs.Catalog(draft.id(), draft.name(), draft.author(),
                draft.description(), draft.enabled(), groups);
        minecraft.setScreen(this);
    }

    private void deleteGroup() {
        if (draft.groups().isEmpty()) return;
        int index = selected;
        minecraft.setScreen(new ConfirmScreen(this, ModLanguage.text("gui.keybindoverview.confirm_title"),
                ModLanguage.text("gui.keybindoverview.catalog_confirm_group_delete", draft.groups().get(index).name()),
                ModLanguage.text("gui.keybindoverview.catalog_group_delete"),
                ModLanguage.text("gui.keybindoverview.cancel"), () -> {
            List<CoexistenceCatalogs.Group> groups = new ArrayList<>(draft.groups());
            groups.remove(index);
            selected = Math.max(0, Math.min(selected, groups.size() - 1));
            draft = new CoexistenceCatalogs.Catalog(draft.id(), draft.name(), draft.author(),
                    draft.description(), draft.enabled(), groups);
            minecraft.setScreen(this);
        }, true));
    }

    private void save() {
        updateDraft();
        if (!CoexistenceCatalogs.validId(draft.id()) || draft.name().isBlank()) {
            parent.say(ModLanguage.get("gui.keybindoverview.catalog_invalid_editor"), Ui.FAIL);
            onClose();
            return;
        }
        CoexistenceCatalogs.View beforeView = isNew ? null : CoexistenceCatalogStore.find(originalId);
        CoexistenceCatalogs.Catalog before = beforeView == null ? null : beforeView.catalog();
        boolean ok = isNew ? CoexistenceCatalogStore.saveNew(draft) : CoexistenceCatalogStore.saveExisting(draft);
        if (!ok) {
            parent.sayError();
            onClose();
            return;
        }
        KeybindOverviewScreen.recordCatalogUndo(draft.id(), before, beforeView != null && beforeView.file() != null);
        parent.say(ModLanguage.get("gui.keybindoverview.catalog_saved", draft.name()), Ui.OK);
        parent.refreshAfterEdit();
        minecraft.setScreen(parent);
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
        scroll = Math.max(0, Math.min(Math.max(0, draft.groups().size() - visible), scroll + (scrollY > 0 ? -1 : 1)));
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int x = Ui.narrowX(width);
        int w = Ui.narrowW(width);
        g.drawCenteredString(font, title, width / 2, 10, Ui.TEXT);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_field_id"), x, 20, Ui.TEXT_DIM, false);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_field_name"), x, 48, Ui.TEXT_DIM, false);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_field_author"), x, 76, Ui.TEXT_DIM, false);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_field_description"), x, 104, Ui.TEXT_DIM, false);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_group_list"), x, 136, Ui.TEXT_DIM, false);
        rows.clear();
        int visible = Math.max(1, (listBottom - listTop) / ROW_H);
        scroll = Math.max(0, Math.min(Math.max(0, draft.groups().size() - visible), scroll));
        for (int slot = 0; slot < visible && scroll + slot < draft.groups().size(); slot++) {
            int index = scroll + slot;
            var group = draft.groups().get(index);
            int y = listTop + slot * ROW_H;
            ButtonFlow.Rect rect = new ButtonFlow.Rect(x, y, w, ROW_H - 2);
            rows.add(rect);
            if (index == selected) g.fill(x - 2, y, x - 1, rect.bottom(), Ui.ACCENT);
            g.drawString(font, KeybindOverviewScreen.clip(font, group.name() + " (" + group.functions().size() + ")", w),
                    x + 4, y + 2, Ui.TEXT, false);
            g.drawString(font, KeybindOverviewScreen.clip(font, group.functions().size() + " · " + group.functions().stream().limit(2).map(f -> f.modId() + ":" + f.keybindingId()).reduce((a,b) -> a + ", " + b).orElse(""), w), x + 4, y + 13, Ui.TEXT_DIM, false);
            if (rect.contains(mouseX, mouseY)) Ui.hoverTooltip(g, font,
                    "gui.keybindoverview.tooltip.catalog_group_row", mouseX, mouseY);
        }
    }
}

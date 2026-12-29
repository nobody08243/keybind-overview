package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Edits a group of two or more specific functions, never whole mods or current key pairs. */
public final class CatalogGroupScreen extends Screen {
    private static final int ROW_H = 28;
    private final Screen parent;
    private final Consumer<CoexistenceCatalogs.Group> onSave;
    private final String id;
    private List<CoexistenceCatalogs.FunctionRef> functions;
    private EditBox nameBox;
    private EditBox descriptionBox;
    private String nameValue;
    private String descriptionValue;
    private int selected;
    private int scroll;
    private int listTop;
    private int listBottom;
    private String error;
    private final List<ButtonFlow.Rect> rows = new ArrayList<>();
    private Map<String, String> runtimeNames = Map.of();

    public CatalogGroupScreen(Screen parent, CoexistenceCatalogs.Group group,
                              Consumer<CoexistenceCatalogs.Group> onSave) {
        super(ModLanguage.text(group == null ? "gui.keybindoverview.catalog_group_add"
                : "gui.keybindoverview.catalog_group_edit"));
        this.parent = parent;
        this.onSave = onSave;
        this.id = group == null ? "group-" + Long.toString(System.currentTimeMillis(), 36) : group.id();
        this.functions = new ArrayList<>(group == null ? List.of() : group.functions());
        this.nameValue = group == null ? this.id : group.name();
        this.descriptionValue = group == null ? "" : group.description();
    }

    @Override
    protected void init() {
        int x = Ui.narrowX(width);
        int w = Ui.narrowW(width);
        nameBox = field(x, 30, w, nameValue, "catalog_group_name");
        descriptionBox = field(x, 58, w, descriptionValue, "catalog_group_description");
        List<String> selectKeys = List.of("catalog_function_select", "catalog_function_remove");
        List<Integer> selectWidths = selectKeys.stream().map(k -> Ui.measuredWidth(font,
                ModLanguage.text("gui.keybindoverview." + k))).toList();
        ButtonFlow.Result selectFlow = ButtonFlow.flow(selectWidths, x, 86, w, Ui.S4, Ui.BTN_H);
        addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.catalog_function_select",
                "gui.keybindoverview.tooltip.catalog_function_select", selectFlow.rects().get(0), b -> selectFunctions()));
        addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.catalog_function_remove",
                "gui.keybindoverview.tooltip.catalog_function_remove", selectFlow.rects().get(1), b -> removeFunction()));

        List<String> keys = List.of("save", "cancel");
        List<Integer> widths = keys.stream().map(k -> Ui.measuredWidth(font,
                ModLanguage.text("gui.keybindoverview." + k))).toList();
        ButtonFlow.Result measured = ButtonFlow.flow(widths, 0, 0, w, Ui.S4, Ui.BTN_H);
        int actionY = Math.max(164, height - measured.bottom() - Ui.S8);
        ButtonFlow.Result actions = ButtonFlow.flow(widths, x, actionY, w, Ui.S4, Ui.BTN_H);
        addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.save",
                "gui.keybindoverview.tooltip.save", actions.rects().get(0), b -> save()));
        addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.cancel",
                "gui.keybindoverview.tooltip.cancel", actions.rects().get(1), b -> onClose()));
        listTop = selectFlow.bottom() + 14;
        listBottom = Math.max(listTop + ROW_H, actionY - Ui.S8);
        runtimeNames = runtimeNames();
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

    private Map<String, String> runtimeNames() {
        Map<String, String> out = new HashMap<>();
        for (KeybindGroups.Group group : KeybindGroups.collect(minecraft)) {
            for (KeybindGroups.BindEntry entry : group.entries()) {
                var ref = new CoexistenceCatalogs.FunctionRef(entry.functionModId(), entry.ruleId());
                out.put(ref.key(), group.displayName() + " · " + entry.display());
            }
        }
        return out;
    }

    private void selectFunctions() {
        nameValue = nameBox.getValue();
        descriptionValue = descriptionBox.getValue();
        minecraft.setScreen(new CatalogFunctionPickerScreen(this, functions, refs -> {
            functions = new ArrayList<>(refs);
            selected = Math.max(0, Math.min(selected, functions.size() - 1));
            minecraft.setScreen(this);
        }));
    }

    private void removeFunction() {
        if (functions.isEmpty()) return;
        functions.remove(selected);
        selected = Math.max(0, Math.min(selected, functions.size() - 1));
        error = null;
    }

    private void save() {
        nameValue = nameBox.getValue().trim();
        descriptionValue = descriptionBox.getValue().trim();
        var group = new CoexistenceCatalogs.Group(id, nameValue, descriptionValue, functions);
        if (nameValue.isBlank() || group.functions().size() < 2
                || group.functions().stream().anyMatch(f -> !f.valid())) {
            error = ModLanguage.get("gui.keybindoverview.catalog_invalid_group");
            return;
        }
        onSave.accept(group);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }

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
        scroll = Math.max(0, Math.min(Math.max(0, functions.size() - visible), scroll + (scrollY > 0 ? -1 : 1)));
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
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_function_list", functions.size()),
                x, listTop - 11, Ui.TEXT_DIM, false);
        rows.clear();
        int visible = Math.max(1, (listBottom - listTop) / ROW_H);
        scroll = Math.max(0, Math.min(Math.max(0, functions.size() - visible), scroll));
        for (int slot = 0; slot < visible && scroll + slot < functions.size(); slot++) {
            int index = scroll + slot;
            var function = functions.get(index);
            int y = listTop + slot * ROW_H;
            ButtonFlow.Rect rect = new ButtonFlow.Rect(x, y, w, ROW_H - 2);
            rows.add(rect);
            if (index == selected) g.fill(x, y, x + 3, rect.bottom(), Ui.ACCENT);
            String runtime = runtimeNames.get(function.key());
            String heading = runtime == null ? ModLanguage.get("gui.keybindoverview.catalog_function_missing",
                    function.modId()) : runtime;
            g.drawString(font, KeybindOverviewScreen.clip(font, heading, w - 8), x + 6, y + 2,
                    runtime == null ? Ui.WARN : Ui.functionNameColor(), false);
            g.drawString(font, KeybindOverviewScreen.clip(font, function.keybindingId(), w - 8),
                    x + 6, y + 14, Ui.TEXT_DIM, false);
            if (rect.contains(mouseX, mouseY)) Ui.hoverTooltip(g, font,
                    "gui.keybindoverview.tooltip.catalog_function_selected_row", mouseX, mouseY);
        }
        if (error != null) g.drawString(font, KeybindOverviewScreen.clip(font, error, w), x,
                Math.min(height - 10, listBottom + 2), Ui.FAIL, false);
    }
}

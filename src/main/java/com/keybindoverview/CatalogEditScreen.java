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
    private static final int ROW_H = 28;
    private final CatalogScreen parent;
    private final boolean isNew;
    private final String originalId;
    private CoexistenceCatalogs.Catalog draft;
    private EditBox idBox;
    private EditBox nameBox;
    private EditBox authorBox;
    private EditBox descriptionBox;
    private Button editGroupBtn;
    private Button deleteGroupBtn;
    private Button saveBtn;
    private int groupBarY;
    private int footerDividerY;
    private int selected;
    private final SmoothScroll listScroll = new SmoothScroll();
    private double renderedScroll;
    private int listTop;
    private int listBottom;
    private String error;
    private final List<ButtonFlow.Rect> rows = new ArrayList<>();

    public CatalogEditScreen(CatalogScreen parent, CoexistenceCatalogs.Catalog catalog, boolean isNew) {
        super(ModLanguage.text(isNew ? "gui.keybindoverview.catalog_new" : "gui.keybindoverview.catalog_edit"));
        this.parent = Ui.collapseParent(parent, getClass());
        this.draft = catalog;
        this.originalId = catalog.id();
        this.isNew = isNew;
    }

    private int formW() {
        return Math.max(160, Math.min(540, width - 2 * Ui.S12));
    }

    private int formX() {
        return (width - formW()) / 2;
    }

    @Override
    protected void init() {
        int x = formX();
        int w = formW();
        boolean compact = height < 260;
        boolean twoCol = w >= 380;
        int f0 = compact ? 28 : 34;
        int rowStep = compact ? 26 : 32;
        int fieldsBottom;
        if (twoCol) {
            int gap = Ui.S8;
            int idW = (w - gap) * 42 / 100;
            int nameW = w - gap - idW;
            int authW = (w - gap) * 38 / 100;
            int descW = w - gap - authW;
            idBox = field(x, f0, idW, draft.id(), "catalog_field_id");
            nameBox = field(x + idW + gap, f0, nameW, draft.name(), "catalog_field_name");
            authorBox = field(x, f0 + rowStep, authW, draft.author(), "catalog_field_author");
            descriptionBox = field(x + authW + gap, f0 + rowStep, descW, draft.description(), "catalog_field_description");
            fieldsBottom = f0 + rowStep + Ui.BTN_H;
        } else {
            int fieldStep = compact ? 24 : 30;
            idBox = field(x, f0, w, draft.id(), "catalog_field_id");
            nameBox = field(x, f0 + fieldStep, w, draft.name(), "catalog_field_name");
            authorBox = field(x, f0 + fieldStep * 2, w, draft.author(), "catalog_field_author");
            descriptionBox = field(x, f0 + fieldStep * 3, w, draft.description(), "catalog_field_description");
            fieldsBottom = f0 + fieldStep * 3 + Ui.BTN_H;
        }
        idBox.setEditable(isNew);
        if (!isNew && CoexistenceDeletion.isDefaultCatalogId(originalId)) {
            Ui.tooltip(idBox, "gui.keybindoverview.tooltip.default_catalog_id_locked");
        }

        // Group action bar right above the group list (clearly scoped to groups).
        groupBarY = fieldsBottom + (compact ? 8 : 12);
        List<String> groupKeys = List.of("catalog_group_add", "catalog_group_edit", "catalog_group_delete");
        List<Integer> groupWidths = groupKeys.stream()
                .map(k -> Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview." + k))).toList();
        ButtonFlow.Result groupBar = ButtonFlow.flow(groupWidths, x, groupBarY + 12, w, Ui.S4, Ui.BTN_H);
        addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.catalog_group_add",
                "gui.keybindoverview.tooltip.catalog_group_add", groupBar.rects().get(0), b -> addGroup()));
        editGroupBtn = addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.catalog_group_edit",
                "gui.keybindoverview.tooltip.catalog_group_edit", groupBar.rects().get(1), b -> editGroup()));
        deleteGroupBtn = addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.catalog_group_delete",
                "gui.keybindoverview.tooltip.catalog_group_delete", groupBar.rects().get(2), b -> deleteGroup()));
        updateGroupButtons();

        listTop = groupBar.bottom() + 6;
        // Catalog footer bar: [Enable/Disable] on left  ···  [Cancel] [Save] on right.
        int footerY = Math.max(listTop + ROW_H + Ui.S8, height - Ui.BTN_H - 10);
        footerDividerY = footerY - 6;
        listBottom = Math.max(listTop + 12, footerDividerY - 4);
        Component enLabel = enableButtonLabel();
        int enW = Math.max(56, Ui.measuredWidth(font, enLabel));
        int cancelW = Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.cancel"));
        int saveW = Math.max(58, Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.save")));
        if (enW + cancelW + saveW + 2 * Ui.S4 + 12 <= w) {
            enableButton = addRenderableWidget(Ui.button(font, enLabel,
                    "gui.keybindoverview.tooltip.catalog_enable", x, footerY, enW, Ui.BTN_H, b -> toggleEnabled()));
            int saveX = x + w - saveW;
            int cancelX = saveX - Ui.S4 - cancelW;
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.cancel"),
                    "gui.keybindoverview.tooltip.cancel", cancelX, footerY, cancelW, Ui.BTN_H, b -> onClose()));
            saveBtn = addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.save"),
                    "gui.keybindoverview.tooltip.save", saveX, footerY, saveW, Ui.BTN_H, b -> save()));
        } else {
            ButtonFlow.Result actions = ButtonFlow.flow(List.of(enW, cancelW, saveW), x, footerY, w, Ui.S4, Ui.BTN_H);
            enableButton = addRenderableWidget(Ui.button(font, enLabel,
                    "gui.keybindoverview.tooltip.catalog_enable",
                    actions.rects().get(0).x(), actions.rects().get(0).y(),
                    actions.rects().get(0).width(), Ui.BTN_H, b -> toggleEnabled()));
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.cancel"),
                    "gui.keybindoverview.tooltip.cancel",
                    actions.rects().get(1).x(), actions.rects().get(1).y(),
                    actions.rects().get(1).width(), Ui.BTN_H, b -> onClose()));
            saveBtn = addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.save"),
                    "gui.keybindoverview.tooltip.save",
                    actions.rects().get(2).x(), actions.rects().get(2).y(),
                    actions.rects().get(2).width(), Ui.BTN_H, b -> save()));
        }
    }

    private Component enableButtonLabel() {
        String key = draft.enabled() ? "gui.keybindoverview.catalog_disable" : "gui.keybindoverview.catalog_enable";
        return Component.literal(Ui.toggle(draft.enabled()) + ModLanguage.get(key))
                .withStyle(draft.enabled() ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.GRAY);
    }

    private void updateGroupButtons() {
        boolean hasSelection = selected >= 0 && selected < draft.groups().size();
        if (editGroupBtn != null) editGroupBtn.active = hasSelection;
        if (deleteGroupBtn != null) deleteGroupBtn.active = hasSelection;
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

    private Button enableButton;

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
        if (selected < 0 || selected >= draft.groups().size()) return;
        updateDraft();
        minecraft.setScreen(new CatalogGroupScreen(this, draft.groups().get(selected), this::applyEditedGroup));
    }

    private void applyEditedGroup(CoexistenceCatalogs.Group group) {
        if (CoexistenceGroupEdits.nameTakenByOther(draft, group)) {
            minecraft.setScreen(new CatalogGroupScreen(this, group, this::applyEditedGroup)
                    .withErrorMessage(ModLanguage.get("gui.keybindoverview.group_name_exists")));
            return;
        }
        List<CoexistenceCatalogs.Group> groups = new ArrayList<>(draft.groups());
        groups.set(selected, group);
        draft = new CoexistenceCatalogs.Catalog(draft.id(), draft.name(), draft.author(),
                draft.description(), draft.enabled(), groups);
        minecraft.setScreen(this);
    }

    private void acceptGroup(CoexistenceCatalogs.Group group) {
        if (CoexistenceGroupEdits.nameTakenByOther(draft, group)) {
            minecraft.setScreen(new CatalogGroupScreen(this, group, this::acceptGroup)
                    .withErrorMessage(ModLanguage.get("gui.keybindoverview.group_name_exists")));
            return;
        }
        List<CoexistenceCatalogs.Group> groups = new ArrayList<>(draft.groups());
        groups.add(group);
        selected = groups.size() - 1;
        draft = new CoexistenceCatalogs.Catalog(draft.id(), draft.name(), draft.author(),
                draft.description(), draft.enabled(), groups);
        minecraft.setScreen(this);
    }

    private void deleteGroup() {
        if (selected < 0 || selected >= draft.groups().size()) return;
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
            // Keep the draft open so the user can fix the invalid field instead of losing edits.
            error = ModLanguage.get("gui.keybindoverview.catalog_invalid_editor");
            return;
        }
        if (!isNew && CoexistenceDeletion.isDefaultCatalogId(originalId)) {
            draft = new CoexistenceCatalogs.Catalog(originalId, draft.name(), draft.author(),
                    draft.description(), draft.enabled(), draft.groups());
        }
        CoexistenceCatalogs.View beforeView = isNew ? null : CoexistenceCatalogStore.find(originalId);
        CoexistenceCatalogs.Catalog before = beforeView == null ? null : beforeView.catalog();
        boolean ok = isNew ? CoexistenceCatalogStore.saveNew(draft) : CoexistenceCatalogStore.saveExisting(draft);
        if (!ok) {
            String code = CoexistenceCatalogStore.lastError();
            if ("exists".equals(code)) code = "conflict";
            if (code == null || !List.of("parse", "type", "version", "io", "missing", "conflict", "schema", "path").contains(code)) code = "io";
            String shortReason = ModLanguage.get("gui.keybindoverview.coexistence_error." + code);
            String cleanDetail = sanitizeErrorDetail(CoexistenceCatalogStore.lastErrorDetail());
            error = cleanDetail.isEmpty()
                    ? shortReason
                    : ModLanguage.get("gui.keybindoverview.catalog_error", shortReason, cleanDetail);
            return;
        }
        error = null;
        KeybindOverviewScreen.recordCatalogUndo(draft.id(), before, beforeView != null && beforeView.file() != null);
        parent.say(ModLanguage.get("gui.keybindoverview.catalog_saved", draft.name()), Ui.OK);
        parent.refreshAfterEdit();
        minecraft.setScreen(parent);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int x = Math.max(0, formX() - Ui.S12);
        int w = Math.min(width - x, formW() + 2 * Ui.S12);
        Ui.panel(g, x, Ui.S4, w, height - 2 * Ui.S4, 1f);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    Screen kbo$parent() { return parent; }

    /** Keeps only a short human-readable detail: no absolute paths and no Java exception class names. */
    private static String sanitizeErrorDetail(String detail) {
        if (detail == null) return "";
        String s = detail.trim();
        if (s.isEmpty()) return "";
        s = s.replaceAll("(?:[A-Za-z_$][A-Za-z0-9_$]*\\.)+[A-Za-z_$][A-Za-z0-9_$]*(?:Exception|Error)\\b", "");
        s = s.replaceAll("\\b[A-Za-z_$][A-Za-z0-9_$]*(?:Exception|Error)\\b", "");
        s = s.replaceAll("[A-Za-z]:[\\\\/][^\\s:：,，;；]*", "");
        s = s.replaceAll("(^|\\s)/(?:[^\\s/]+/)*[^\\s]*", "$1");
        s = s.replaceAll("^[\\s:：\\-–—]+", "").replaceAll("[\\s:：\\-–—]+$", "");
        if (s.contains("\\") || s.contains(":/") || s.contains("java.")) return "";
        return s;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int i = 0; i < rows.size(); i++) if (rows.get(i).contains(event.x(), event.y()) && event.y() >= listTop + 1 && event.y() < listBottom) {
                int idx = SmoothScroll.rowIndexAt(event.y(), listTop + 1, ROW_H, renderedScroll);
                if (idx < 0 || idx >= draft.groups().size()) continue;
                selected = idx;
                updateGroupButtons();
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int vpH = Math.max(1, listBottom - listTop - 1);
        listScroll.setBounds(draft.groups().size() * ROW_H, vpH);
        listScroll.onWheel(scrollY, ROW_H * SmoothScroll.DEFAULT_STEP_LINES);
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int x = formX();
        int w = formW();
        g.drawCenteredString(font, title, width / 2, Ui.S8, Ui.TEXT);
        Ui.accentRule(g, width / 2, Ui.S8 + font.lineHeight + 2, Ui.ACCENT);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_field_id"), idBox.getX(), idBox.getY() - 10, Ui.TEXT_DIM, false);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_field_name"), nameBox.getX(), nameBox.getY() - 10, Ui.TEXT_DIM, false);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_field_author"), authorBox.getX(), authorBox.getY() - 10, Ui.TEXT_DIM, false);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_field_description"), descriptionBox.getX(), descriptionBox.getY() - 10, Ui.TEXT_DIM, false);
        Ui.divider(g, x, groupBarY - 3, w, 1f);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_group_list")
                + " (" + draft.groups().size() + ")", x, groupBarY + 1, Ui.TEXT_DIM, false);
        Ui.divider(g, x, footerDividerY, w, 1f);
        if (saveBtn != null) {
            g.renderOutline(saveBtn.getX() - 1, saveBtn.getY() - 1,
                    saveBtn.getWidth() + 2, saveBtn.getHeight() + 2, Ui.ACCENT);
        }
        Ui.innerBox(g, x, listTop, w, Math.max(12, listBottom - listTop), 1f);
        rows.clear();
        int vpTop = listTop + 1;
        int vpBottom = listBottom;
        int vpH = Math.max(1, vpBottom - vpTop);
        listScroll.setBounds(draft.groups().size() * ROW_H, vpH);
        double s = listScroll.update(System.currentTimeMillis());
        renderedScroll = s;
        int start = SmoothScroll.firstDrawnIndex(s, ROW_H, draft.groups().size());
        int end = SmoothScroll.lastDrawnExclusive(s, ROW_H, vpH, draft.groups().size());
        g.enableScissor(x - 4, vpTop, x + w, vpBottom);
        try {
        for (int index = start; index < end; index++) {
            var group = draft.groups().get(index);
            int y = SmoothScroll.rowScreenY(vpTop, ROW_H, index, s);
            ButtonFlow.Rect rect = new ButtonFlow.Rect(x + 2, y, w - 4, ROW_H - 2);
            rows.add(rect);
            if (index == selected) {
                g.fill(rect.x(), y, rect.right(), rect.bottom(), 0x2666CCFF);
                g.fill(rect.x(), y, rect.x() + 2, rect.bottom(), Ui.ACCENT);
            } else if (rect.contains(mouseX, mouseY)) {
                g.fill(rect.x(), y, rect.right(), rect.bottom(), 0x18FFFFFF);
            }
            g.drawString(font, KeybindOverviewScreen.clip(font, CoexistenceGroupEdits.distinctGroupName(draft.groups(), group) + " (" + group.functions().size() + ")", rect.width() - 8),
                    rect.x() + 6, y + 3, Ui.TEXT, false);
            g.drawString(font, KeybindOverviewScreen.clip(font, group.functions().stream().limit(2)
                    .map(f -> f.modId() + ":" + f.keybindingId()).reduce((a, b) -> a + ", " + b).orElse(""),
                    rect.width() - 8), rect.x() + 6, y + 14, Ui.TEXT_DIM, false);
            if (rect.contains(mouseX, mouseY) && mouseY >= vpTop && mouseY < vpBottom) Ui.hoverTooltip(g, font,
                    "gui.keybindoverview.tooltip.catalog_group_row", mouseX, mouseY);
        }
        } finally { g.disableScissor(); }
        Ui.scrollbar(g, x + w - 4, vpTop + 1, vpBottom - 1, s, listScroll.maxScroll(),
                draft.groups().size() * ROW_H, vpH, false, 1f);
        if (draft.groups().isEmpty()) {
            String empty = KeybindOverviewScreen.clip(font, ModLanguage.get("gui.keybindoverview.wizard_no_groups"), Math.max(40, w - Ui.S16));
            g.drawCenteredString(font, empty, x + w / 2, vpTop + Math.max(2, (vpH - font.lineHeight) / 2), Ui.TEXT_FAINT);
        }
        if (error != null) {
            int toastMaxW = Math.min(w, width - Ui.S16);
            Ui.pill(g, font, width / 2, Math.max(24, Math.min(listBottom - 16, Ui.toastY(height, font.lineHeight))),
                    KeybindOverviewScreen.clip(font, error, toastMaxW - Ui.S16 - Ui.S8), Ui.FAIL, 1f, toastMaxW);
        }
    }
}

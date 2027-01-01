package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Shareable catalog manager. Selection rows and all operation buttons use measured bounds. */
public final class CatalogScreen extends Screen {
    private static final int ROW_H = 26;
    private final CoexistenceScreen parent;
    private final Anim.Transition transition = new Anim.Transition(180, 100);
    private final List<ButtonFlow.Rect> rowRects = new ArrayList<>();
    private List<CoexistenceCatalogs.View> views = List.of();
    private int selected;
    private final SmoothScroll listScroll = new SmoothScroll();
    private double renderedScroll;
    private int listTop;
    private int listBottom;
    private String message;
    private int messageColor;
    private long messageUntil;
    private Button editButton;
    private Button toggleButton;
    private Button exportButton;
    private Button archiveButton;

    public CatalogScreen(CoexistenceScreen parent) {
        super(ModLanguage.text("gui.keybindoverview.catalogs_title"));
        this.parent = parent;
    }

    KeybindOverviewScreen undoOwner() { return parent.undoOwner(); }

    @Override
    protected void init() {
        views = CoexistenceCatalogStore.views();
        selected = Math.max(0, Math.min(selected, views.size() - 1));
        int x = Ui.wideX(width);
        int w = Ui.wideW(width);
        List<String> labels = List.of("quick_group_btn", "catalog_new", "catalog_import", "catalog_open", "catalog_reload", "catalog_restore_default", "back");
        List<Integer> widths = labels.stream().map(k -> Ui.measuredWidth(font,
                ModLanguage.text("gui.keybindoverview." + k))).toList();
        ButtonFlow.Result flow = ButtonFlow.flow(widths, x, 28, w, Ui.S4, Ui.BTN_H);
        List<Runnable> actions = List.of(this::quickAddGroup, this::addCatalog, this::importCatalog, this::openFolder,
                this::reload, this::restoreDefaultCatalog, this::onClose);
        for (int i = 0; i < labels.size(); i++) {
            final int index = i;
            addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview." + labels.get(i),
                    "gui.keybindoverview.tooltip." + labels.get(i), flow.rects().get(i), b -> actions.get(index).run()));
        }

        List<String> opKeys = List.of("catalog_edit", "catalog_toggle", "catalog_export", "catalog_archive");
        List<Integer> opWidths = new ArrayList<>();
        for (String key : opKeys) opWidths.add(Ui.measuredWidth(font, operationLabel(key)));
        ButtonFlow.Result operations = ButtonFlow.flow(opWidths, x, flow.bottom() + Ui.S4, w, Ui.S4, Ui.BTN_H);
        editButton = addRenderableWidget(Ui.button(font, operationLabel("catalog_edit"),
                "gui.keybindoverview.tooltip.catalog_edit", operations.rects().get(0).x(), operations.rects().get(0).y(),
                operations.rects().get(0).width(), Ui.BTN_H, b -> editSelected()));
        toggleButton = addRenderableWidget(Ui.button(font, operationLabel("catalog_toggle"),
                "gui.keybindoverview.tooltip.catalog_toggle", operations.rects().get(1).x(), operations.rects().get(1).y(),
                operations.rects().get(1).width(), Ui.BTN_H, b -> toggleSelected()));
        exportButton = addRenderableWidget(Ui.button(font, operationLabel("catalog_export"),
                "gui.keybindoverview.tooltip.catalog_export", operations.rects().get(2).x(), operations.rects().get(2).y(),
                operations.rects().get(2).width(), Ui.BTN_H, b -> exportSelected()));
        archiveButton = addRenderableWidget(Ui.button(font, operationLabel("catalog_archive"),
                "gui.keybindoverview.tooltip.catalog_archive", operations.rects().get(3).x(), operations.rects().get(3).y(),
                operations.rects().get(3).width(), Ui.BTN_H, b -> archiveSelected()));
        listTop = operations.bottom() + 20;
        listBottom = Math.max(listTop + ROW_H, height - 32);
        updateButtons();
    }

    private Component operationLabel(String key) {
        CoexistenceCatalogs.View view = selected();
        return switch (key) {
            case "catalog_toggle" -> ModLanguage.text(view != null && view.valid() && view.catalog().enabled()
                    ? "gui.keybindoverview.catalog_disable" : "gui.keybindoverview.catalog_enable");
            case "catalog_edit" -> ModLanguage.text(view != null && view.legacy()
                    ? "gui.keybindoverview.catalog_migrate" : "gui.keybindoverview.catalog_edit");
            case "catalog_archive" -> ModLanguage.text(view != null && view.builtIn()
                    ? "gui.keybindoverview.catalog_restore" : "gui.keybindoverview.catalog_delete");
            default -> ModLanguage.text("gui.keybindoverview." + key);
        };
    }

    private CoexistenceCatalogs.View selected() {
        return views.isEmpty() || selected < 0 || selected >= views.size() ? null : views.get(selected);
    }

    private void updateButtons() {
        CoexistenceCatalogs.View view = selected();
        boolean valid = view != null && view.valid();
        if (editButton != null) editButton.active = valid || view != null && view.legacy();
        if (toggleButton != null) toggleButton.active = valid;
        if (exportButton != null) exportButton.active = valid;
        if (archiveButton != null) archiveButton.active = view != null && view.file() != null;
        if (toggleButton != null) toggleButton.setMessage(operationLabel("catalog_toggle"));
        if (archiveButton != null) archiveButton.setMessage(operationLabel("catalog_archive"));
        if (editButton != null) {
            editButton.setMessage(operationLabel("catalog_edit"));
            Ui.tooltip(editButton, selected() != null && selected().legacy()
                    ? "gui.keybindoverview.tooltip.catalog_migrate" : "gui.keybindoverview.tooltip.catalog_edit");
        }
    }

    private void quickAddGroup() {
        minecraft.setScreen(CatalogGroupScreen.quickAdd(this, undoOwner(), null, this::refreshAfterEdit));
    }

    private void addCatalog() {
        String id = "custom-" + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now());
        // Default enabled=true so players don't wonder why their new catalog isn't filtering.
        minecraft.setScreen(new CatalogEditScreen(this, new CoexistenceCatalogs.Catalog(id,
                ModLanguage.get("gui.keybindoverview.catalog_new_name"), "", "", true, List.of()), true));
    }

    private void editSelected() {
        CoexistenceCatalogs.View view = selected();
        if (view == null) return;
        if (view.valid()) {
            minecraft.setScreen(new CatalogEditScreen(this, view.catalog(), false));
        } else if (view.legacy()) {
            try {
                var template = CoexistenceCatalogStore.migrationTemplate(view);
                minecraft.setScreen(new CatalogEditScreen(this, template, true));
            } catch (Exception e) {
                say(ModLanguage.get("gui.keybindoverview.catalog_migration_failed", ModLanguage.get("gui.keybindoverview.coexistence_error.io")), Ui.FAIL);
            }
        }
    }

    private void importCatalog() { minecraft.setScreen(new CatalogImportScreen(this)); }

    void openFolder() {
        try {
            Files.createDirectories(CoexistenceCatalogStore.catalogDir());
            Util.getPlatform().openFile(CoexistenceCatalogStore.catalogDir().toFile());
            say(ModLanguage.get("gui.keybindoverview.catalog_opened"), Ui.OK);
        } catch (Exception e) {
            say(ModLanguage.get("gui.keybindoverview.catalog_io"), Ui.FAIL);
        }
    }

    private void reload() {
        CoexistenceCatalogStore.reload();
        parent.refreshCatalogs();
        views = CoexistenceCatalogStore.views();
        updateButtons();
        int errors = CoexistenceCatalogStore.errorCount();
        say(errors == 0 ? ModLanguage.get("gui.keybindoverview.catalog_reloaded")
                : ModLanguage.get("gui.keybindoverview.catalog_reloaded_errors", errors), errors == 0 ? Ui.OK : Ui.FAIL);
        rebuild();
    }

    private void toggleSelected() {
        CoexistenceCatalogs.View view = selected();
        if (view == null || !view.valid()) { say(ModLanguage.get("gui.keybindoverview.catalog_error_select_hint"), Ui.FAIL); return; }
        CoexistenceCatalogs.View beforeToggle = CoexistenceCatalogStore.find(view.catalog().id());
        if (CoexistenceCatalogStore.setEnabled(view.catalog().id(), !view.catalog().enabled())) {
            if (beforeToggle != null) KeybindOverviewScreen.recordCatalogUndo(beforeToggle.catalog().id(), beforeToggle.catalog(), beforeToggle.file() != null);
            parent.refreshCatalogs();
            say(ModLanguage.get("gui.keybindoverview.catalog_saved", view.catalog().name()), Ui.OK);
            rebuild();
        } else sayError();
    }

    private void exportSelected() {
        CoexistenceCatalogs.View view = selected();
        if (view == null || !view.valid()) { say(ModLanguage.get("gui.keybindoverview.catalog_error_select_hint"), Ui.FAIL); return; }
        var out = CoexistenceCatalogStore.export(view.catalog().id());
        if (out == null) sayError();
        else say(ModLanguage.get("gui.keybindoverview.catalog_exported", CatalogErrorText.relativeConfigPath(out, net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir())), Ui.OK);
    }

    private void archiveSelected() {
        CoexistenceCatalogs.View view = selected();
        if (view == null) { sayError(); return; }
        if (view.file() == null) {
            say(ModLanguage.get("gui.keybindoverview.catalog_error",
                    ModLanguage.get("gui.keybindoverview.coexistence_error.missing"), "-"), Ui.FAIL);
            return;
        }
        final boolean broken = view.catalog() == null;
        boolean restore = view.builtIn() && !broken;
        String label = broken ? null : CoexistenceCatalogs.displayLabel(view.catalog(), view.displayName(),
                ModLanguage.get("gui.keybindoverview.default_catalog_name"));
        final String nameArg = ToastFormats.safeArchiveLabel(broken, label, view.file());
        minecraft.setScreen(new ConfirmScreen(this, ModLanguage.text("gui.keybindoverview.confirm_title"),
                ModLanguage.text(restore ? "gui.keybindoverview.catalog_confirm_restore"
                        : "gui.keybindoverview.catalog_confirm_delete", nameArg),
                ModLanguage.text(restore ? "gui.keybindoverview.catalog_restore" : "gui.keybindoverview.catalog_delete"),
                ModLanguage.text("gui.keybindoverview.cancel"), () -> {
            minecraft.setScreen(this);
            if (broken) {
                java.nio.file.Path moved = CoexistenceCatalogStore.archiveBrokenFile(view.file());
                if (moved != null) {
                    parent.refreshCatalogs();
                    views = CoexistenceCatalogStore.views();
                    if (selected >= views.size()) selected = Math.max(0, views.size() - 1);
                    say(ModLanguage.text("gui.keybindoverview.catalog_archived", nameArg).getString(), Ui.OK);
                    rebuild();
                } else {
                    sayError();
                }
                return;
            }
            if (CoexistenceCatalogStore.archive(view.catalog().id())) {
                KeybindOverviewScreen.recordCatalogUndo(view.catalog().id(), view.catalog(), true);
                parent.refreshCatalogs();
                say(ModLanguage.text(restore ? "gui.keybindoverview.catalog_saved"
                        : "gui.keybindoverview.catalog_archived", nameArg).getString(), Ui.OK);
                rebuild();
            } else sayError();
        }, true));
    }
    void say(String text, int color) {
        message = text;
        messageColor = color;
        messageUntil = Util.getMillis() + 6000;
    }

    void sayError() {
        String code = CoexistenceCatalogStore.lastError();
        if ("exists".equals(code)) code = "conflict";
        if (code == null || !List.of("parse", "type", "version", "io", "missing", "conflict").contains(code)) code = "io";
        String reason = ModLanguage.get("gui.keybindoverview.coexistence_error." + code);
        CoexistenceCatalogs.View sel = selected();
        String fileName = sel != null && sel.file() != null ? sel.file().getFileName().toString()
                : CatalogErrorText.fileNameOf(CoexistenceCatalogStore.lastErrorDetail());
        say(ModLanguage.get("gui.keybindoverview.catalog_error", reason, fileName), Ui.FAIL);
    }

    void refreshAfterEdit() {
        parent.refreshCatalogs();
        views = CoexistenceCatalogStore.views();
        rebuild();
    }

    private void rebuild() { clearWidgets(); init(); }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        Ui.panel(g, Math.max(0, Ui.wideX(width) - Ui.S8), Ui.S4,
                Math.min(width, Ui.wideW(width) + 2 * Ui.S8), height - 2 * Ui.S4, transition.visibility());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (transition.tick() || !transition.inputReady()) return true;
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int i = 0; i < rowRects.size(); i++) {
                if (rowRects.get(i).contains(event.x(), event.y()) && event.y() >= listTop + 1 && event.y() < listBottom) {
                    int idx = SmoothScroll.rowIndexAt(event.y(), listTop + 1, ROW_H, renderedScroll);
                    if (idx < 0 || idx >= views.size()) continue;
                    selected = idx;
                    if (views.get(idx).error() != null && !views.get(idx).legacy()) {
                        say(ModLanguage.get("gui.keybindoverview.catalog_error_select_hint"), Ui.FAIL);
                    }
                    updateButtons();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (transition.tick() || !transition.inputReady()) return true;
        int vpH = Math.max(1, listBottom - listTop - 1);
        listScroll.setBounds(views.size() * ROW_H, vpH);
        listScroll.onWheel(scrollY, ROW_H * SmoothScroll.DEFAULT_STEP_LINES);
        return true;
    }

    @Override
    public void onClose() {
        if (transition.closing()) return;
        transition.startClose(() -> { if (minecraft != null && minecraft.screen == this) minecraft.setScreen(parent); });
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (transition.tick()) return;
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(font, title, width / 2, Ui.S12, Ui.TEXT);
        Ui.accentRule(g, width / 2, Ui.S12 + font.lineHeight + 2, Ui.ACCENT);
        int x = Ui.wideX(width);
        int w = Ui.wideW(width);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_list"), x, listTop - 12, Ui.TEXT_DIM, false);
        Ui.innerBox(g, x, listTop, w, Math.max(ROW_H, listBottom - listTop), transition.visibility());
        int vpTop = listTop + 1;
        int vpBottom = listBottom;
        int vpH = Math.max(1, vpBottom - vpTop);
        listScroll.setBounds(views.size() * ROW_H, vpH);
        double s = listScroll.update(Util.getMillis());
        renderedScroll = s;
        int start = SmoothScroll.firstDrawnIndex(s, ROW_H, views.size());
        int end = SmoothScroll.lastDrawnExclusive(s, ROW_H, vpH, views.size());
        rowRects.clear();
        g.enableScissor(x - 4, vpTop, x + w, vpBottom);
        try {
        for (int index = start; index < end; index++) {
            CoexistenceCatalogs.View view = views.get(index);
            int y = SmoothScroll.rowScreenY(vpTop, ROW_H, index, s);
            ButtonFlow.Rect rect = new ButtonFlow.Rect(x + 2, y, w - 4, ROW_H - 2);
            rowRects.add(rect);
            boolean hover = mouseY >= vpTop && mouseY < vpBottom && rect.contains(mouseX, mouseY);
            if (hover) Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.catalog_row", mouseX, mouseY);
            if (index == selected) {
                g.fill(rect.x(), y, rect.right(), rect.bottom(), 0x2466CCFF);
                g.fill(rect.x(), y, rect.x() + 2, rect.bottom(), Ui.ACCENT);
            } else if (hover) {
                g.fill(rect.x(), y, rect.right(), rect.bottom(), 0x18FFFFFF);
            }
            if (view.error() != null) {
                g.fill(rect.x(), y, rect.right(), rect.bottom(), index == selected ? 0x55331111 : 0x38331111);
                g.fill(rect.x(), y, rect.x() + 2, rect.bottom(), Ui.FAIL);
                String reason = CatalogErrorText.rowReason(view.legacy(), view.error(),
                        ModLanguage.get("gui.keybindoverview.catalog_legacy_v1"),
                        ModLanguage.get("gui.keybindoverview.coexistence_error.conflict"),
                        ModLanguage.get("gui.keybindoverview.catalog_row_invalid"));
                g.drawString(font, KeybindOverviewScreen.clip(font, CoexistenceCatalogs.displayLabel(view.catalog(), CoexistenceCatalogs.displayLabel(view.catalog(), view.displayName(), ModLanguage.get("gui.keybindoverview.default_catalog_name")), ModLanguage.get("gui.keybindoverview.default_catalog_name")) + " \u00b7 " + reason, w - 16),
                        rect.x() + 6, y + 8, Ui.FAIL, false);
                if (hover) g.setComponentTooltipForNextFrame(font, List.of(Component.literal(reason)), mouseX, mouseY);
                continue;
            }
            var catalog = view.catalog();
            String state = ModLanguage.get(catalog.enabled() ? "gui.keybindoverview.catalog_state_enabled"
                    : "gui.keybindoverview.catalog_state_disabled");
            String origin = ModLanguage.get(view.builtIn() ? view.personalOverride()
                    ? "gui.keybindoverview.catalog_origin_override" : "gui.keybindoverview.catalog_origin_builtin"
                    : "gui.keybindoverview.catalog_origin_personal");
            g.drawString(font, KeybindOverviewScreen.clip(font, CoexistenceCatalogs.isDefaultCatalogLabel(catalog.id(), catalog.name(), ModLanguage.get("gui.keybindoverview.default_catalog_name")) ? ModLanguage.get("gui.keybindoverview.default_catalog_name") : catalog.name(), w - 16), rect.x() + 6, y + 2, Ui.TEXT, false);
            g.drawString(font, KeybindOverviewScreen.clip(font, catalog.id() + " · " + state + " · " + origin
                    + " · " + ModLanguage.get("gui.keybindoverview.catalog_groups", catalog.groups().size()), w - 16),
                    rect.x() + 6, y + 13, catalog.enabled() ? Ui.OK : Ui.TEXT_DIM, false);
            if (hover) Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.catalog_row", mouseX, mouseY);
        }
        } finally { g.disableScissor(); }
        if (views.isEmpty()) g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_empty"), x, listTop, Ui.TEXT_DIM, false);
        if (message != null && Util.getMillis() < messageUntil) {
            int toastMaxW = Math.min(w, this.width - Ui.S16); Ui.pill(g, font, x + w / 2, Math.max(24, Math.min(listBottom + 4, Ui.toastY(this.height, font.lineHeight))), KeybindOverviewScreen.clip(font, message, toastMaxW - Ui.S16 - Ui.S8), messageColor, 1f, toastMaxW);
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) g.fill(0, 0, width, height, overlay);
    }


    Screen kbo$parent() { return parent; }

    private void restoreDefaultCatalog() {
        CoexistenceCatalogStore.reload();
        CoexistenceCatalogs.View existing = CoexistenceCatalogStore.find(CoexistenceCatalogStore.QUICK_CATALOG_ID);
        if (existing != null && existing.file() != null) {
            views = CoexistenceCatalogStore.views();
            say(ModLanguage.get("gui.keybindoverview.coexistence_error.conflict"), Ui.OK);
            rebuild();
            return;
        }
        String defName = existing != null && existing.catalog() != null ? existing.catalog().name()
                : ModLanguage.get("gui.keybindoverview.default_catalog_name");
        List<CoexistenceCatalogs.Group> defGroups = existing != null && existing.catalog() != null
                ? existing.catalog().groups() : List.of();
        CoexistenceCatalogs.Catalog def = new CoexistenceCatalogs.Catalog(CoexistenceCatalogStore.QUICK_CATALOG_ID, defName, "", "", true, defGroups);
        KeybindColors.setDefaultCatalogSuppressed(false);
        boolean ok = CoexistenceCatalogStore.saveNew(def);
        if (ok) {
            KeybindOverviewScreen.recordCatalogUndo(def.id(), existing != null ? existing.catalog() : null, false);
            CoexistenceCatalogStore.clearDefaultSuppression();
            CoexistenceCatalogStore.reload();
            parent.refreshCatalogs();
            views = CoexistenceCatalogStore.views();
            say(ModLanguage.get("gui.keybindoverview.catalog_saved", def.name()), Ui.OK);
        } else sayError();
        rebuild();
    }
}

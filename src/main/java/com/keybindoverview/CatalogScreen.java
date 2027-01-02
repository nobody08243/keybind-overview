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
    private static final int DEL_BTN_W = 46;
    private final List<ButtonFlow.Rect> rowDeleteRects = new ArrayList<>();
    private Button bottomDeleteAllButton;
    private long deleteAllArmedAt;
    private int toastAnchorY;
    private int tb1Y = 26;
    private int tb2Bottom = 70;
    private int selLabelX = -1;
    private int selLabelY = -1;
    private BackupStats.Snapshot backupStats = BackupStats.Snapshot.empty(true);

    public CatalogScreen(CoexistenceScreen parent) {
        super(ModLanguage.text("gui.keybindoverview.catalogs_title"));
        this.parent = parent;
    }

    KeybindOverviewScreen undoOwner() { return parent.undoOwner(); }

    @Override
    protected void init() {
        views = CoexistenceCatalogStore.views();
        backupStats = BackupStats.scan(CoexistenceCatalogStore.backupDir());
        selected = Math.max(0, Math.min(selected, views.size() - 1));
        int x = Ui.wideX(width);
        int w = Ui.wideW(width);
        // Top toolbar: library-level actions only (removed duplicate top "Back" button; Back lives in footer).
        List<String> labels = List.of("quick_group_btn", "catalog_new", "catalog_import", "catalog_open", "catalog_reload", "catalog_restore_default");
        List<Integer> widths = labels.stream().map(k -> Ui.measuredWidth(font,
                ModLanguage.text("gui.keybindoverview." + k))).toList();
        ButtonFlow.Result flow = ButtonFlow.flow(widths, x, 28, w, Ui.S4, Ui.BTN_H);
        List<Runnable> actions = List.of(this::quickAddGroup, this::addCatalog, this::importCatalog, this::openFolder,
                this::reload, this::restoreDefaultCatalog);
        for (int i = 0; i < labels.size(); i++) {
            final int index = i;
            addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview." + labels.get(i),
                    "gui.keybindoverview.tooltip." + labels.get(i), flow.rects().get(i), b -> actions.get(index).run()));
        }

        // Secondary toolbar: actions operating on the currently selected catalog row.
        String selCaption = ModLanguage.get("gui.keybindoverview.catalog_selected_label");
        int selCapW = font.width(selCaption) + Ui.S8;
        List<String> opKeys = List.of("catalog_edit", "catalog_toggle", "catalog_export", "catalog_archive");
        List<Integer> opWidths = new ArrayList<>();
        for (String key : opKeys) opWidths.add(Ui.measuredWidth(font, operationLabel(key)));
        int opSum = opWidths.stream().mapToInt(Integer::intValue).sum() + (opWidths.size() - 1) * Ui.S4;
        boolean showSelCap = opSum + selCapW + 6 <= w;
        selLabelX = showSelCap ? x + 2 : -1;
        selLabelY = showSelCap ? flow.bottom() + 7 + (Ui.BTN_H - font.lineHeight) / 2 : -1;
        ButtonFlow.Result operations = ButtonFlow.flow(opWidths, showSelCap ? x + selCapW : x,
                flow.bottom() + 7, showSelCap ? w - selCapW : w, Ui.S4, Ui.BTN_H);
        tb1Y = 26;
        tb2Bottom = operations.bottom() + 2;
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
        int btnH = 20;
        int footerY = height - CoexistenceFooterLayout.FOOTER_BOTTOM_MARGIN - btnH;
        toastAnchorY = footerY - 23;
        listBottom = Math.max(listTop + ROW_H, footerY - 27);
        List<ButtonFlow.Rect> bottomRects = CoexistenceFooterLayout.rowRects(x, w, footerY, btnH, Ui.S8, 3);
        String backLabel = CoexistenceFooterLayout.fitLabel(ModLanguage.get("gui.keybindoverview.back"),
                ModLanguage.get("gui.keybindoverview.back"), bottomRects.get(0).width() - 12, s -> font.width(s));
        addRenderableWidget(Ui.button(font, Component.literal(backLabel),
                "gui.keybindoverview.tooltip.back", bottomRects.get(0).x(), bottomRects.get(0).y(),
                bottomRects.get(0).width(), bottomRects.get(0).height(), b -> { deleteAllArmedAt = 0; onClose(); }));
        Button undoB = Ui.button(font, ModLanguage.text("gui.keybindoverview.undo"),
                KeybindOverviewScreen.hasSharedUndo() ? "gui.keybindoverview.tooltip.undo_ready" : "gui.keybindoverview.tooltip.undo_empty",
                bottomRects.get(1).x(), bottomRects.get(1).y(), bottomRects.get(1).width(), bottomRects.get(1).height(),
                b -> { deleteAllArmedAt = 0; undoCatalogBatch(); });
        undoB.active = KeybindOverviewScreen.hasSharedUndo();
        addRenderableWidget(undoB);
        addBottomDeleteAllButton(bottomRects.get(2));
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
        if (archiveButton != null) {
            boolean prot = CoexistenceDeletion.isProtectedView(view);
            archiveButton.active = view != null && view.file() != null && !prot;
            Ui.tooltip(archiveButton, prot ? "gui.keybindoverview.tooltip.default_catalog_protected"
                    : "gui.keybindoverview.tooltip.catalog_archive");
        }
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
        if (CoexistenceCatalogStore.isDefaultBrokenView(view)) {
            say(ModLanguage.get("gui.keybindoverview.catalog_error_select_hint"), Ui.WARN);
            return;
        }
        if (CoexistenceDeletion.isProtectedView(view)) {
            say(ModLanguage.get("gui.keybindoverview.default_catalog_protected"), Ui.WARN);
            return;
        }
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
                    KeybindOverviewScreen.recordFileMoveUndo(List.of(new KeybindOverviewScreen.FileMoveUndo(moved, view.file())));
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
    private void addBottomDeleteAllButton(ButtonFlow.Rect r) {
        boolean armed = CoexistenceDeletion.confirmWindowActive(deleteAllArmedAt, Util.getMillis());
        String label = armed ? ModLanguage.get("gui.keybindoverview.wizard_confirm_all")
                : ModLanguage.get("gui.keybindoverview.wizard_delete_all");
        bottomDeleteAllButton = addRenderableWidget(Ui.button(font,
                Component.literal(CoexistenceFooterLayout.fitLabel(label,
                        ModLanguage.get("gui.keybindoverview.wizard_delete_all_short"), r.width() - 12, s -> font.width(s))),
                armed ? "gui.keybindoverview.tooltip.coexist_confirm_all" : "gui.keybindoverview.tooltip.coexist_delete_all_catalogs",
                r.x(), r.y(), r.width(), r.height(), b -> onCatalogDeleteAll()));
    }

    private void refreshBottomDeleteAll() {
        if (bottomDeleteAllButton == null) return;
        boolean armed = CoexistenceDeletion.confirmWindowActive(deleteAllArmedAt, Util.getMillis());
        String label = armed ? ModLanguage.get("gui.keybindoverview.wizard_confirm_all")
                : ModLanguage.get("gui.keybindoverview.wizard_delete_all");
        bottomDeleteAllButton.setMessage(Component.literal(CoexistenceFooterLayout.fitLabel(label,
                ModLanguage.get("gui.keybindoverview.wizard_delete_all_short"), bottomDeleteAllButton.getWidth() - 12, s -> font.width(s))));
        bottomDeleteAllButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(ModLanguage.text(
                armed ? "gui.keybindoverview.tooltip.coexist_confirm_all" : "gui.keybindoverview.tooltip.coexist_delete_all_catalogs")));
    }

    private void onCatalogDeleteAll() {
        long now = Util.getMillis();
        if (!CoexistenceDeletion.confirmWindowActive(deleteAllArmedAt, now)) {
            deleteAllArmedAt = now;
            refreshBottomDeleteAll();
            return;
        }
        deleteAllArmedAt = 0;
        refreshBottomDeleteAll();
        List<CoexistenceCatalogs.Catalog> snapshot = new ArrayList<>();
        for (CoexistenceCatalogs.View v : views) {
            if (CoexistenceDeletion.isProtectedView(v)) continue;
            if (v.valid() && v.catalog() != null && v.file() != null && (!v.builtIn() || v.personalOverride())) {
                snapshot.add(v.catalog());
            }
        }
        CoexistenceDeletion.DeleteSummary sum = CoexistenceCatalogStore.archiveAllCustom();
        if (sum.deleted() > 0) KeybindOverviewScreen.recordCatalogBatchUndo(List.copyOf(snapshot));
        parent.refreshCatalogs();
        views = CoexistenceCatalogStore.views();
        backupStats = BackupStats.scan(CoexistenceCatalogStore.backupDir());
        selected = Math.max(0, Math.min(selected, views.size() - 1));
        listScroll.setBounds(views.size() * ROW_H, Math.max(1, listBottom - listTop - 1));
        say(ModLanguage.get("gui.keybindoverview.coexist_deleted_summary", sum.deleted(), sum.skippedProtected()), sum.deleted() > 0 ? Ui.OK : Ui.WARN);
        rebuild();
    }

        private void undoCatalogBatch() {
        KeybindOverviewScreen.SharedUndoResult r = KeybindOverviewScreen.performSharedUndo();
        CoexistenceCatalogStore.reload();
        parent.refreshCatalogs();
        views = CoexistenceCatalogStore.views();
        rebuild();
        switch (KeybindOverviewScreen.classifyUndoOutcome(r)) {
            case "ok" -> say(ModLanguage.get("gui.keybindoverview.undo_done", r.restored()), Ui.OK);
            case "partial" -> say(ModLanguage.get("gui.keybindoverview.undo_partial", r.restored(), r.failed()), Ui.WARN);
            case "fail" -> say(ModLanguage.get("gui.keybindoverview.undo_failed", r.failed()), Ui.FAIL);
            default -> say(ModLanguage.get("gui.keybindoverview.undo_nothing"), Ui.WARN);
        }
    }

    private boolean isRowProtected(CoexistenceCatalogs.View view) {
        if (CoexistenceDeletion.isProtectedView(view)) return true;
        return view != null && view.file() != null
                && CoexistenceDeletion.isDefaultCatalogId(view.file().getFileName().toString().replaceAll("(?i)\\.json$", ""));
    }

    private void deleteCatalogRow(int idx) {
        if (idx < 0 || idx >= views.size()) return;
        CoexistenceCatalogs.View view = views.get(idx);
        if (isRowProtected(view)) {
            say(ModLanguage.get("gui.keybindoverview.default_catalog_protected"), Ui.WARN);
            return;
        }
        deleteAllArmedAt = 0;
        refreshBottomDeleteAll();
        if (view.catalog() == null) {
            if (CoexistenceCatalogStore.isDefaultBrokenView(view)) {
                say(ModLanguage.get("gui.keybindoverview.catalog_error_select_hint"), Ui.WARN);
                return;
            }
            java.nio.file.Path movedBroken = view.file() != null ? CoexistenceCatalogStore.archiveBrokenFile(view.file()) : null;
            if (movedBroken != null) {
                KeybindOverviewScreen.recordFileMoveUndo(List.of(new KeybindOverviewScreen.FileMoveUndo(movedBroken, view.file())));
                parent.refreshCatalogs();
                views = CoexistenceCatalogStore.views();
                selected = Math.max(0, Math.min(selected, views.size() - 1));
                rebuild();
                say(ModLanguage.get("gui.keybindoverview.catalog_archived", view.file().getFileName().toString()), Ui.OK);
            } else sayError();
            return;
        }
        if (view.file() == null) {
            say(ModLanguage.get("gui.keybindoverview.default_catalog_protected"), Ui.WARN);
            return;
        }
        String name = CoexistenceCatalogs.displayLabel(view.catalog(), view.displayName(),
                ModLanguage.get("gui.keybindoverview.default_catalog_name"));
        if (CoexistenceCatalogStore.archive(view.catalog().id())) {
            KeybindOverviewScreen.recordCatalogUndo(view.catalog().id(), view.catalog(), true);
            parent.refreshCatalogs();
            views = CoexistenceCatalogStore.views();
            selected = Math.max(0, Math.min(selected, views.size() - 1));
            listScroll.setBounds(views.size() * ROW_H, Math.max(1, listBottom - listTop - 1));
            rebuild();
            say(ModLanguage.get("gui.keybindoverview.catalog_row_deleted_toast", name), Ui.OK);
        } else sayError();
    }

    void say(String text, int color) {
        message = text;
        messageColor = color;
        messageUntil = Util.getMillis() + 6000;
    }

        void sayError() {
        String code = CoexistenceCatalogStore.lastError();
        if ("exists".equals(code)) code = "conflict";
        if ("not_found".equals(code)) code = "missing";
        if (code == null || !List.of("parse", "type", "version", "io", "missing", "conflict", "too_large", "too_deep", "protected", "is_directory").contains(code)) code = "io";
        String reason = ModLanguage.get("gui.keybindoverview.coexistence_error." + code);
        CoexistenceCatalogs.View sel = selected();
        String fileName = sel != null && sel.file() != null ? sel.file().getFileName().toString()
                : CatalogErrorText.fileNameOf(CoexistenceCatalogStore.lastErrorDetail());
        String detail = CoexistenceCatalogStore.lastErrorDetail();
        String second = "too_large".equals(code) && detail != null && !detail.isBlank() ? detail : fileName;
        say(ModLanguage.get("gui.keybindoverview.catalog_error", reason, second), Ui.FAIL);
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
            if (deleteAllArmedAt > 0 && bottomDeleteAllButton != null) {
                boolean inside = event.x() >= bottomDeleteAllButton.getX() && event.x() < bottomDeleteAllButton.getX() + bottomDeleteAllButton.getWidth()
                        && event.y() >= bottomDeleteAllButton.getY() && event.y() < bottomDeleteAllButton.getY() + bottomDeleteAllButton.getHeight();
                if (!inside) { deleteAllArmedAt = 0; refreshBottomDeleteAll(); }
            }
            for (int i = 0; i < rowRects.size(); i++) {
                if (i < rowDeleteRects.size() && rowDeleteRects.get(i).contains(event.x(), event.y())
                        && event.y() >= listTop + 1 && event.y() < listBottom) {
                    int idx = SmoothScroll.rowIndexAt(event.y(), listTop + 1, ROW_H, renderedScroll);
                    if (idx < 0 || idx >= views.size()) return true;
                    selected = idx;
                    deleteCatalogRow(idx);
                    updateButtons();
                    return true;
                }
            }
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
        transition.tick();
        int x = Ui.wideX(width);
        int w = Ui.wideW(width);
        // Draw the toolbar band before widgets so buttons render above the background slot.
        Ui.toolbarBand(g, x - 3, tb1Y, w + 6, Math.max(22, tb2Bottom - tb1Y), transition.visibility() * 0.72f);
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(font, title, width / 2, Ui.S12, Ui.TEXT);
        Ui.accentRule(g, width / 2, Ui.S12 + font.lineHeight + 2, Ui.ACCENT);
        if (selLabelX >= 0 && selLabelY >= 0) {
            g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_selected_label"),
                    selLabelX, selLabelY, Anim.alpha(Ui.TEXT_DIM, transition.visibility()), false);
        }
        String listLabel = ModLanguage.get("gui.keybindoverview.catalog_list");
        String statsText = backupStats.readable() && backupStats.fileCount() > 0
                ? ModLanguage.get("gui.keybindoverview.backup_stats",
                        String.valueOf(backupStats.fileCount()), BackupStats.formatBytes(backupStats.totalBytes()))
                : "";
        int statsW = statsText.isEmpty() ? 0 : font.width(statsText);
        boolean showStats = statsW > 0 && w >= 280 && font.width(listLabel) + statsW + Ui.S12 <= w;
        g.drawString(font, KeybindOverviewScreen.clip(font, listLabel, showStats ? w - statsW - Ui.S12 : w),
                x, listTop - 12, Ui.TEXT_DIM, false);
        if (showStats) {
            g.drawString(font, statsText, x + w - statsW, listTop - 12, Ui.TEXT_FAINT, false);
        }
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
        rowDeleteRects.clear();
        int textMaxW = CoexistenceFooterLayout.textMaxWidth(w - 4, DEL_BTN_W, 4, 4);
        g.enableScissor(x - 4, vpTop, x + w, vpBottom);
        try {
        for (int index = start; index < end; index++) {
            CoexistenceCatalogs.View view = views.get(index);
            int y = SmoothScroll.rowScreenY(vpTop, ROW_H, index, s);
            ButtonFlow.Rect rect = new ButtonFlow.Rect(x + 2, y, w - 4, ROW_H - 2);
            rowRects.add(rect);
            boolean hover = mouseY >= vpTop && mouseY < vpBottom && rect.contains(mouseX, mouseY);
            ButtonFlow.Rect delRect = CoexistenceFooterLayout.rowDeleteRect(rect.x(), y, rect.width(), ROW_H - 2, DEL_BTN_W, 4);
            rowDeleteRects.add(delRect);
            boolean prot = isRowProtected(view);
            boolean delHover = mouseY >= vpTop && mouseY < vpBottom && delRect.contains(mouseX, mouseY);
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
                g.drawString(font, KeybindOverviewScreen.clip(font, CoexistenceCatalogs.displayLabel(view.catalog(), CoexistenceCatalogs.displayLabel(view.catalog(), view.displayName(), ModLanguage.get("gui.keybindoverview.default_catalog_name")), ModLanguage.get("gui.keybindoverview.default_catalog_name")) + " \u00b7 " + reason, textMaxW),
                        rect.x() + 6, y + 8, Ui.FAIL, false);
                CoexistenceGroupWizardScreen.drawDeleteButton(g, font, delRect, !prot, delHover);
                if (delHover) Ui.hoverTooltip(g, font, prot ? "gui.keybindoverview.tooltip.default_catalog_protected" : "gui.keybindoverview.tooltip.catalog_row_delete", mouseX, mouseY);
                else if (hover) g.setComponentTooltipForNextFrame(font, List.of(Component.literal(reason)), mouseX, mouseY);
                continue;
            }
            var catalog = view.catalog();
            String state = ModLanguage.get(catalog.enabled() ? "gui.keybindoverview.catalog_state_enabled"
                    : "gui.keybindoverview.catalog_state_disabled");
            String origin = ModLanguage.get(view.builtIn() ? view.personalOverride()
                    ? "gui.keybindoverview.catalog_origin_override" : "gui.keybindoverview.catalog_origin_builtin"
                    : "gui.keybindoverview.catalog_origin_personal");
            g.drawString(font, KeybindOverviewScreen.clip(font, CoexistenceCatalogs.isDefaultCatalogLabel(catalog.id(), catalog.name(), ModLanguage.get("gui.keybindoverview.default_catalog_name")) ? ModLanguage.get("gui.keybindoverview.default_catalog_name") : catalog.name(), textMaxW), rect.x() + 6, y + 2, Ui.TEXT, false);
            g.drawString(font, KeybindOverviewScreen.clip(font, catalog.id() + " · " + state + " · " + origin
                    + " · " + ModLanguage.get("gui.keybindoverview.catalog_groups", catalog.groups().size()), textMaxW),
                    rect.x() + 6, y + 13, catalog.enabled() ? Ui.OK : Ui.TEXT_DIM, false);
            CoexistenceGroupWizardScreen.drawDeleteButton(g, font, delRect, !prot, delHover);
            if (delHover) Ui.hoverTooltip(g, font, prot ? "gui.keybindoverview.tooltip.default_catalog_protected" : "gui.keybindoverview.tooltip.catalog_row_delete", mouseX, mouseY);
            else if (hover) Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.catalog_row", mouseX, mouseY);
        }
        } finally { g.disableScissor(); }
        Ui.scrollbar(g, x + w - 4, vpTop + 1, vpBottom - 1, s, listScroll.maxScroll(),
                views.size() * ROW_H, vpH, false, transition.visibility());
        if (views.isEmpty()) {
            String empty = KeybindOverviewScreen.clip(font, ModLanguage.get("gui.keybindoverview.catalog_empty"), Math.max(40, w - Ui.S16));
            g.drawCenteredString(font, empty, x + w / 2, vpTop + Math.max(6, (vpH - font.lineHeight) / 2), Ui.TEXT_DIM);
        }
        if (message != null && Util.getMillis() < messageUntil) {
            int toastMaxW = Math.min(w, this.width - Ui.S16); Ui.pill(g, font, x + w / 2, Math.max(24, Math.min(toastAnchorY, height - 24)), KeybindOverviewScreen.clip(font, message, toastMaxW - Ui.S16 - Ui.S8), messageColor, 1f, toastMaxW);
        }
        if (bottomDeleteAllButton != null) {
            boolean armed = CoexistenceDeletion.confirmWindowActive(deleteAllArmedAt, Util.getMillis());
            boolean over = mouseX >= bottomDeleteAllButton.getX() && mouseX < bottomDeleteAllButton.getX() + bottomDeleteAllButton.getWidth()
                    && mouseY >= bottomDeleteAllButton.getY() && mouseY < bottomDeleteAllButton.getY() + bottomDeleteAllButton.getHeight();
            if (deleteAllArmedAt > 0 && (!armed || !over)) {
                deleteAllArmedAt = 0;
                armed = false;
                refreshBottomDeleteAll();
            }
            if (armed) {
                g.renderOutline(bottomDeleteAllButton.getX() - 1, bottomDeleteAllButton.getY() - 1,
                        bottomDeleteAllButton.getWidth() + 2, bottomDeleteAllButton.getHeight() + 2, Ui.HARD);
            }
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) g.fill(0, 0, width, height, overlay);
    }


    Screen kbo$parent() { return parent; }

        private static final long RESTORE_CONFIRM_MS = 3000L;
    private long restoreArmedAtMs = 0L;

    private void restoreDefaultCatalog() {
        boolean broken = CoexistenceCatalogStore.isDefaultBrokenOnDisk();
        CoexistenceCatalogs.View v = CoexistenceCatalogStore.find(CoexistenceCatalogStore.QUICK_CATALOG_ID);
        CoexistenceCatalogs.Catalog before = v == null ? null : v.catalog();
        boolean beforePersonal = v != null && v.file() != null;
        if (!broken && !(before != null && DefaultCoexistenceCatalog.sameGroups(before.groups()))) {
            long now = System.currentTimeMillis();
            if (restoreArmedAtMs == 0L || now - restoreArmedAtMs > RESTORE_CONFIRM_MS) {
                restoreArmedAtMs = now;
                say(ModLanguage.get("gui.keybindoverview.reset_default_confirm"), Ui.WARN);
                return;
            }
        }
        restoreArmedAtMs = 0L;
        CoexistenceCatalogStore.DefaultRestoreResult r = CoexistenceCatalogStore.restoreDefaultCatalog();
        if (!r.ok()) {
            String why = r.reason() == null ? "io" : r.reason();
            String whyKey = "gui.keybindoverview.coexistence_error." + why;
            String localized = java.util.List.of("parse","type","version","io","missing","conflict","schema","path").contains(why) ? ModLanguage.get(whyKey) : why;
            say(ModLanguage.get("gui.keybindoverview.default_catalog_restore_failed", localized), Ui.FAIL);
        } else if (r.alreadyDefault()) {
            say(ModLanguage.get("gui.keybindoverview.default_catalog_already_ok"), Ui.OK);
        } else {
            DefaultCatalogRepair.RepairResult rr = CoexistenceCatalogStore.lastRepair();
            if (rr != null && rr.archiveFile() != null) {
                KeybindOverviewScreen.recordFileMoveUndo(java.util.List.of(
                        new KeybindOverviewScreen.FileMoveUndo(rr.archiveFile(), rr.originalFile())));
            } else if (before != null) {
                KeybindOverviewScreen.recordCatalogUndo(CoexistenceCatalogStore.QUICK_CATALOG_ID, before, beforePersonal);
            }
            say(ModLanguage.get("gui.keybindoverview.default_catalog_restored"), Ui.OK);
        }
        if (parent != null) parent.refreshCatalogs();
        views = CoexistenceCatalogStore.views();
        rebuild();
    }
}
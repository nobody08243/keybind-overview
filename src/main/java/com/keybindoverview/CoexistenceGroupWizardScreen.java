package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Two-step wizard: step 1 catalog sources, step 2 groups in the selected catalog.
 * 1.7.12: opaque background + centred panel, row-end delete (default protected) + delete-all custom + undo on step 1,
 * dense capacity-driven list, fractional SmoothScroll gliding clipped per pixel (pose+scissor contract, Smooth GUI safe),
 * and toast drawn last inside its own dedicated band above the footer.
 */
public class CoexistenceGroupWizardScreen extends Screen {
    private static final int DEL_BTN_W = 46;
    private static final int BG_COLOR = 0xFF12151E;
    private static final int PANEL_COLOR = 0xFF181C26;
    private static final int TOAST_BG = 0xFA141822;
    private int bannerOffsetPx = 0;
    private int tbBottom = 62;
    private BackupStats.Snapshot backupStats = BackupStats.Snapshot.empty(true);

    private final Screen parent;
    private final KeybindOverviewScreen undoOwner;
    private final String focusRuleId;
    private final Runnable onSaved;

    int step = 1;
    String catalogId;
    String savedMessage;
    private final SmoothScroll smooth = new SmoothScroll();
    private CoexistenceWizardLayout.Panel layout;

    private Button undoButton;
    private Button nextButton;
    private Button deleteAllButton;
    private long deleteAllArmedAt;
    private String toastText;
    private int toastColor = Ui.OK;
    private long toastUntil;
    private boolean scrollbarDragging;
    private final List<ButtonFlow.Rect> footerRects = new ArrayList<>();

    public CoexistenceGroupWizardScreen(Screen parent, KeybindOverviewScreen undoOwner,
                                        String focusRuleId, Runnable onSaved) {
        super(ModLanguage.text("gui.keybindoverview.wizard_title_1"));
        this.parent = parent;
        this.undoOwner = undoOwner;
        this.focusRuleId = focusRuleId;
        this.onSaved = onSaved;
    }

    @Override
    protected void init() {
        super.init();
        CoexistenceCatalogStore.load();
        List<String> tbLabelsInit = topToolbarLabels();
        List<Integer> tbWidthsInit = new ArrayList<>();
        for (String s : tbLabelsInit) tbWidthsInit.add(Math.min(200, Math.max(48, font.width(s) + 14)));
        layout = CoexistenceWizardLayout.computeForToolbar(this.width, this.height, tbWidthsInit);
        backupStats = BackupStats.scan(CoexistenceCatalogStore.backupDir());
        bannerOffsetPx = 0;
        boolean brokenDefault = step == 1 && CoexistenceCatalogStore.isDefaultBrokenOnDisk();
        brokenCustomFile = step == 1 ? CoexistenceCatalogs.firstBrokenCustomFile(CoexistenceCatalogStore.views()) : null;
        // Only reserve banner height when an actual repair/recovery action is needed.
        if (brokenDefault) bannerOffsetPx += Ui.BTN_H + 6;
        if (brokenCustomFile != null) bannerOffsetPx += Ui.BTN_H + 6;
        footerRects.clear();
        if (savedMessage != null) {
            sayToast(savedMessage, Ui.WARN);
            savedMessage = null;
        }
        List<CoexistenceCatalogs.View> valid = validViews();
        if (catalogId == null || CoexistenceCatalogStore.find(catalogId) == null) {
            catalogId = valid.isEmpty() ? null : valid.get(0).catalog().id();
        }
        int itemCount = currentItemCount();
        smooth.setMaxScroll(CoexistenceWizardLayout.maxScrollRows(itemCount, listCapacity()));

        List<ButtonFlow.Rect> footer = step == 1 ? CoexistenceWizardLayout.step1Footer(layout)
                : CoexistenceWizardLayout.step2Footer(layout);
        footerRects.addAll(footer);
        List<String> tbLabels = topToolbarLabels();
        List<Integer> tbWidths = new ArrayList<>();
        for (String s : tbLabels) tbWidths.add(Math.min(200, Math.max(48, font.width(s) + 14)));
        List<ButtonFlow.Rect> tbRects = CoexistenceWizardLayout.topToolbar(layout.contentX(), layout.panelY() + 42, layout.contentW(), tbWidths);
        List<String> tbShort = new ArrayList<>();
        tbShort.add(ModLanguage.get("gui.keybindoverview.smart_filter"));
        tbShort.add(ModLanguage.get("gui.keybindoverview.import_btn"));
        tbShort.add(ModLanguage.get("gui.keybindoverview.export_short"));
        tbShort.add(ModLanguage.get("gui.keybindoverview.coexistence_reset"));
        List<String> tbTips = new ArrayList<>();
        tbTips.add("gui.keybindoverview.tooltip.smart_filter");
        tbTips.add("gui.keybindoverview.tooltip.import_btn");
        tbTips.add("gui.keybindoverview.tooltip.export_short");
        tbTips.add("gui.keybindoverview.tooltip.coexistence_reset");
        List<Runnable> tbActions = new ArrayList<>();
        tbActions.add(this::onToggleSmartFilter);
        tbActions.add(this::onImportRules);
        tbActions.add(this::onExportRules);
        tbActions.add(this::onResetRules);
        if (step == 1) {
            tbShort.add(ModLanguage.get("gui.keybindoverview.catalog_restore_default_short"));
            tbTips.add("gui.keybindoverview.tooltip.wizard_restore_default");
            tbActions.add(this::restoreDefaultInWizard);
        }
        tbBottom = layout.panelY() + 62;
        for (int i = 0; i < tbRects.size() && i < tbLabels.size(); i++) {
            final int idx = i;
            ButtonFlow.Rect r = tbRects.get(i);
            tbBottom = Math.max(tbBottom, r.bottom());
            String label = CoexistenceFooterLayout.fitLabel(tbLabels.get(i), tbShort.get(i), r.width() - 10, s -> font.width(s));
            addRenderableWidget(Ui.button(font, Component.literal(label), tbTips.get(idx), r.x(), r.y(), r.width(), r.height(),
                    b -> tbActions.get(idx).run()));
        }

        if (step == 1) {
            ButtonFlow.Rect b0 = footer.get(0), b1 = footer.get(1), b2 = footer.get(2);
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.wizard_back"),
                    "gui.keybindoverview.tooltip.back", b0.x(), b0.y(), b0.width(), b0.height(), b -> onClose()));
            addRenderableWidget(Ui.button(font, fit("gui.keybindoverview.wizard_new_catalog", null, b1.width()),
                    "gui.keybindoverview.tooltip.catalog_new", b1.x(), b1.y(), b1.width(), b1.height(), b -> newCatalog()));
            nextButton = addRenderableWidget(Ui.button(font, fit("gui.keybindoverview.wizard_next", null, b2.width()),
                    "gui.keybindoverview.tooltip.wizard_next", b2.x(), b2.y(), b2.width(), b2.height(), b -> {
                if (catalogId == null || CoexistenceCatalogStore.find(catalogId) == null) {
                    sayToast(ModLanguage.get("gui.keybindoverview.list_empty_toast"), Ui.WARN);
                    return;
                }
                deleteAllArmedAt = 0;
                this.step = 2;
                smooth.setImmediate(0);
                rebuildWidgets();
            }));
            undoButton = addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.undo"),
                    KeybindOverviewScreen.hasSharedUndo() ? "gui.keybindoverview.tooltip.undo_ready" : "gui.keybindoverview.tooltip.undo_empty",
                    footer.get(3).x(), footer.get(3).y(), footer.get(3).width(), footer.get(3).height(),
                    b -> { deleteAllArmedAt = 0; refreshDeleteAllVisual(); undoCatalogAction(); }));
            undoButton.active = KeybindOverviewScreen.hasSharedUndo();
            nextButton.active = catalogId != null && CoexistenceCatalogStore.find(catalogId) != null && hasUsableCatalog(CoexistenceCatalogStore.views());
            updateDeleteAllButton(footer.get(4), "gui.keybindoverview.tooltip.coexist_delete_all_catalogs");
            CoexistenceWizardLayout.Panel lp = layout != null ? layout : CoexistenceWizardLayout.compute(width, height);
            int by = lp.viewportTop() + 2;
            if (CoexistenceCatalogStore.isDefaultBrokenOnDisk()) {
                int rw = Math.min(lp.contentW(), 240);
                addRenderableWidget(Ui.button(font, Ui.fittedLabel(font, ModLanguage.text("gui.keybindoverview.default_catalog_repair"), rw),
                        "gui.keybindoverview.catalog_error_select_hint", lp.contentX(), by, rw, Ui.BTN_H, b -> repairDefaultInWizard()));
                by += Ui.BTN_H + 6;
            }
            if (brokenCustomFile != null) {
                String fname = brokenCustomFile.getFileName().toString();
                int cw = Math.min(lp.contentW(), 260);
                net.minecraft.client.gui.components.Button brokenBtn = addRenderableWidget(Ui.button(font, Ui.fittedLabel(font, net.minecraft.network.chat.Component.literal(ModLanguage.get("gui.keybindoverview.catalog_broken_custom_remove") + ": " + fname), cw),
                        "gui.keybindoverview.tooltip.catalog_broken_custom_remove", lp.contentX(), by, cw, Ui.BTN_H, b -> archiveBrokenCustomInWizard()));
                brokenBtn.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.literal(Component.translatable("gui.keybindoverview.tooltip.catalog_broken_custom_remove").getString() + "\n" + brokenCustomFile.getFileName())));
                if (CoexistenceWizardLayout.shouldShowBrokenCustomWarn(true, brokenCustomWarnShown, toastUntil > Util.getMillis())) {
                    sayToast(ModLanguage.get("gui.keybindoverview.catalog_broken_custom_warn", fname), Ui.WARN);
                    brokenCustomWarnShown = true;
                }
            }
        } else {
            ButtonFlow.Rect b0 = footer.get(0), b1 = footer.get(1), b2 = footer.get(2);
            String prevLabel = CoexistenceFooterLayout.fitLabel(ModLanguage.get("gui.keybindoverview.wizard_prev"),
                    ModLanguage.get("gui.keybindoverview.wizard_prev_short"), b0.width() - 12, s -> font.width(s));
            addRenderableWidget(Ui.button(font, Component.literal(prevLabel),
                    "gui.keybindoverview.tooltip.back", b0.x(), b0.y(), b0.width(), b0.height(), b -> {
                deleteAllArmedAt = 0;
                this.step = 1;
                smooth.setImmediate(0);
                rebuildWidgets();
            }));
            String createLabel = CoexistenceFooterLayout.fitLabel(ModLanguage.get("gui.keybindoverview.wizard_create_group"),
                    ModLanguage.get("gui.keybindoverview.wizard_create_short"), b1.width() - 12, s -> font.width(s));
            addRenderableWidget(Ui.button(font, Component.literal(createLabel),
                    "gui.keybindoverview.tooltip.catalog_group_add", b1.x(), b1.y(), b1.width(), b1.height(),
                    b -> { deleteAllArmedAt = 0; openGroupEditor(null); }));
            String sameLabel = CoexistenceFooterLayout.fitLabel(ModLanguage.get("gui.keybindoverview.wizard_same_key"),
                    ModLanguage.get("gui.keybindoverview.wizard_same_key_short"), b2.width() - 12, s -> font.width(s));
            addRenderableWidget(Ui.button(font, Component.literal(sameLabel),
                    "gui.keybindoverview.tooltip.wizard_same_key", b2.x(), b2.y(), b2.width(), b2.height(),
                    b -> { deleteAllArmedAt = 0; sameKeyOneClick(); }));
            undoButton = addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.undo"),
                    KeybindOverviewScreen.hasSharedUndo() ? "gui.keybindoverview.tooltip.undo_ready" : "gui.keybindoverview.tooltip.undo_empty",
                    footer.get(3).x(), footer.get(3).y(), footer.get(3).width(), footer.get(3).height(),
                    b -> { deleteAllArmedAt = 0; refreshDeleteAllVisual(); undoGroupAction(); }));
            undoButton.active = KeybindOverviewScreen.hasSharedUndo();
            updateDeleteAllButton(footer.get(4), "gui.keybindoverview.tooltip.coexist_delete_all_groups");
        }
    }

    private Component fit(String fullKey, String shortKey, int btnW) {
        String full = ModLanguage.get(fullKey);
        String sh = shortKey != null ? ModLanguage.get(shortKey) : full;
        return Component.literal(CoexistenceFooterLayout.fitLabel(full, sh, btnW - 10, s -> font.width(s)));
    }

    private int currentItemCount() {
        if (step == 1) return validViews().size();
        CoexistenceCatalogs.View v = CoexistenceCatalogStore.find(catalogId);
        return v != null && v.catalog() != null ? v.catalog().groups().size() : 0;
    }

    private void updateDeleteAllButton(ButtonFlow.Rect r, String tipKey) {
        boolean armed = CoexistenceDeletion.confirmWindowActive(deleteAllArmedAt, Util.getMillis());
        if (!armed) deleteAllArmedAt = 0;
        String full = armed ? ModLanguage.get("gui.keybindoverview.wizard_confirm_all")
                : ModLanguage.get("gui.keybindoverview.wizard_delete_all");
        String label = CoexistenceFooterLayout.fitLabel(full, ModLanguage.get("gui.keybindoverview.wizard_delete_all_short"),
                r.width() - 12, s -> font.width(s));
        String actualTip = armed ? "gui.keybindoverview.tooltip.coexist_confirm_all" : tipKey;
        deleteAllButton = addRenderableWidget(Ui.button(font, Component.literal(label), actualTip,
                r.x(), r.y(), r.width(), r.height(), b -> onDeleteAllClicked()));
    }

    private String deleteAllTipKey() {
        return step == 1 ? "gui.keybindoverview.tooltip.coexist_delete_all_catalogs"
                : "gui.keybindoverview.tooltip.coexist_delete_all_groups";
    }

    private void refreshDeleteAllVisual() {
        if (deleteAllButton == null) return;
        boolean armed = CoexistenceDeletion.confirmWindowActive(deleteAllArmedAt, Util.getMillis());
        String full = armed ? ModLanguage.get("gui.keybindoverview.wizard_confirm_all")
                : ModLanguage.get("gui.keybindoverview.wizard_delete_all");
        String label = CoexistenceFooterLayout.fitLabel(full, ModLanguage.get("gui.keybindoverview.wizard_delete_all_short"),
                deleteAllButton.getWidth() - 12, s -> font.width(s));
        deleteAllButton.setMessage(Component.literal(label));
        deleteAllButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(ModLanguage.text(
                armed ? "gui.keybindoverview.tooltip.coexist_confirm_all" : deleteAllTipKey())));
    }

    private void onDeleteAllClicked() {
        long now = Util.getMillis();
        if (!CoexistenceDeletion.confirmWindowActive(deleteAllArmedAt, now)) {
            deleteAllArmedAt = now;
            refreshDeleteAllVisual();
            return;
        }
        deleteAllArmedAt = 0;
        if (step == 1) deleteAllCustomCatalogs();
        else deleteAllGroupsInCatalog();
    }

    private void deleteAllCustomCatalogs() {
        List<CoexistenceCatalogs.Catalog> snapshot = new ArrayList<>();
        for (CoexistenceCatalogs.View v : validViews()) {
            if (!CoexistenceDeletion.isDefaultCatalogId(v.catalog().id())) snapshot.add(v.catalog());
        }
        if (snapshot.isEmpty()) {
            refreshDeleteAllVisual();
            sayToast(ModLanguage.get("gui.keybindoverview.coexist_nothing_to_delete"), Ui.WARN);
            return;
        }
        CoexistenceDeletion.DeleteSummary sum = CoexistenceCatalogStore.archiveAllCustom();
        if (sum.deleted() > 0) KeybindOverviewScreen.recordCatalogBatchUndo(List.copyOf(snapshot));
        CoexistenceCatalogStore.reload();
        afterLocalEdit();
        List<CoexistenceCatalogs.View> valid = validViews();
        if (catalogId == null || CoexistenceCatalogStore.find(catalogId) == null) {
            catalogId = valid.isEmpty() ? null : valid.get(0).catalog().id();
        }
        refreshDeleteAllVisual();
        sayToast(ModLanguage.get("gui.keybindoverview.coexist_deleted_summary", sum.deleted(), sum.skippedProtected()), Ui.OK);
        rebuildWidgets();
    }

    private void deleteCatalogRow(String id) {
        if (CoexistenceDeletion.isDefaultCatalogId(id)) {
            sayToast(ModLanguage.get("gui.keybindoverview.default_catalog_protected"), Ui.WARN);
            return;
        }
        CoexistenceCatalogs.View v = CoexistenceCatalogStore.find(id);
        if (v == null || v.catalog() == null) return;
        CoexistenceCatalogs.Catalog snap = v.catalog();
        if (CoexistenceCatalogStore.archive(id)) {
            KeybindOverviewScreen.recordCatalogUndo(snap.id(), snap, v.file() != null);
            CoexistenceCatalogStore.reload();
            afterLocalEdit();
            List<CoexistenceCatalogs.View> valid = validViews();
            if (id.equals(catalogId)) catalogId = valid.isEmpty() ? null : valid.get(0).catalog().id();
            refreshDeleteAllVisual();
            sayToast(ModLanguage.get("gui.keybindoverview.catalog_row_deleted_toast", snap.name()), Ui.OK);
        } else {
            sayToast(ModLanguage.get("gui.keybindoverview.coexistence_error.io"), Ui.FAIL);
        }
        rebuildWidgets();
    }

        private void undoCatalogAction() { runSharedUndoToast(); }

    private void runSharedUndoToast() {
        KeybindOverviewScreen.SharedUndoResult r = KeybindOverviewScreen.performSharedUndo();
        CoexistenceCatalogStore.reload();
        afterLocalEdit();
        if (undoButton != null) undoButton.active = KeybindOverviewScreen.hasSharedUndo();
        switch (KeybindOverviewScreen.classifyUndoOutcome(r)) {
            case "ok" -> sayToast(ModLanguage.get("gui.keybindoverview.undo_done", r.restored()), Ui.OK);
            case "partial" -> sayToast(ModLanguage.get("gui.keybindoverview.undo_partial", r.restored(), r.failed()), Ui.WARN);
            case "fail" -> sayToast(ModLanguage.get("gui.keybindoverview.undo_failed", r.failed()), Ui.FAIL);
            default -> sayToast(ModLanguage.get("gui.keybindoverview.undo_nothing"), Ui.WARN);
        }
        rebuildWidgets();
    }

    public static boolean hasUsableCatalog(List<CoexistenceCatalogs.View> list) {
        if (list == null) return false;
        for (CoexistenceCatalogs.View v : list) if (v != null && v.catalog() != null) return true;
        return false;
    }

    private java.nio.file.Path brokenCustomFile;
    private boolean brokenCustomWarnShown;
    private long restoreDefaultArmedAtMs = 0L;
    private static final long RESTORE_CONFIRM_MS = 3000L;

    private void archiveBrokenCustomInWizard() {
        java.nio.file.Path f = CoexistenceCatalogs.firstBrokenCustomFile(CoexistenceCatalogStore.views());
        if (f == null) { rebuildWidgets(); return; }
        java.nio.file.Path moved = CoexistenceCatalogStore.archiveBrokenCatalogFile(f);
        if (moved != null) {
            KeybindOverviewScreen.recordFileMoveUndo(List.of(new KeybindOverviewScreen.FileMoveUndo(moved, f)));
            CoexistenceCatalogStore.reload();
            afterLocalEdit();
            sayToast(ModLanguage.get("gui.keybindoverview.catalog_broken_custom_removed", String.valueOf(f.getFileName())), Ui.OK);
        } else {
            sayToast(ModLanguage.get("gui.keybindoverview.coexistence_error.io"), Ui.FAIL);
        }
        rebuildWidgets();
    }

    private void restoreDefaultInWizard() {
        boolean broken = CoexistenceCatalogStore.isDefaultBrokenOnDisk();
        CoexistenceCatalogs.View curView = CoexistenceCatalogStore.find(CoexistenceCatalogStore.QUICK_CATALOG_ID);
        CoexistenceCatalogs.Catalog current = curView != null ? curView.catalog() : null;
        if (DefaultCoexistenceCatalog.isHealthyDefault(broken, CoexistenceCatalogStore.isDefaultSuppressed(), current)) {
            restoreDefaultArmedAtMs = 0L;
            sayToast(ModLanguage.get("gui.keybindoverview.default_catalog_already_ok"), Ui.OK);
            return;
        }
        long now = System.currentTimeMillis();
        if (restoreDefaultArmedAtMs == 0L || now - restoreDefaultArmedAtMs > RESTORE_CONFIRM_MS) {
            restoreDefaultArmedAtMs = now;
            sayToast(ModLanguage.get("gui.keybindoverview.reset_default_confirm"), Ui.WARN);
            rebuildWidgets();
            return;
        }
        restoreDefaultArmedAtMs = 0L;
        CoexistenceCatalogs.Catalog before = current != null ? current : DefaultCoexistenceCatalog.catalog();
        boolean beforePersonal = curView != null && curView.file() != null;
        CoexistenceCatalogStore.DefaultRestoreResult r = CoexistenceCatalogStore.restoreDefaultCatalog();
        if (!r.ok()) {
            sayToast(ModLanguage.get("gui.keybindoverview.default_catalog_restore_failed", r.reason() == null ? "io" : r.reason()), Ui.FAIL);
        } else {
            CoexistenceCatalogStore.clearDefaultSuppression();
            if (!r.alreadyDefault()) KeybindOverviewScreen.recordCatalogUndo(CoexistenceCatalogStore.QUICK_CATALOG_ID, before, beforePersonal);
            if (r.alreadyDefault()) sayToast(ModLanguage.get("gui.keybindoverview.default_catalog_already_ok"), Ui.OK);
            else sayToast(ModLanguage.get("gui.keybindoverview.default_catalog_restored"), Ui.OK);
            catalogId = CoexistenceCatalogStore.QUICK_CATALOG_ID;
            CoexistenceCatalogStore.reload();
            afterLocalEdit();
        }
        rebuildWidgets();
    }

    private void repairDefaultInWizard() {
        DefaultCatalogRepair.RepairResult r = CoexistenceCatalogStore.repairDefaultCatalog();
        if (!r.ok()) {
            sayToast(ModLanguage.get("gui.keybindoverview.default_catalog_restore_failed", r.error() == null ? "io" : r.error()), Ui.FAIL);
        } else {
            KeybindOverviewScreen.recordFileMoveUndo(List.of(new KeybindOverviewScreen.FileMoveUndo(r.archiveFile(), r.originalFile())));
            CoexistenceCatalogStore.clearDefaultSuppression();
            CoexistenceCatalogStore.reload();
            catalogId = CoexistenceCatalogStore.QUICK_CATALOG_ID;
            afterLocalEdit();
            sayToast(ModLanguage.get("gui.keybindoverview.default_catalog_repaired"), Ui.OK);
        }
        rebuildWidgets();
    }

    private void deleteAllGroupsInCatalog() {
        CoexistenceCatalogs.View v = CoexistenceCatalogStore.find(catalogId);
        if (v == null || v.catalog() == null) { refreshDeleteAllVisual(); return; }
        CoexistenceCatalogs.Catalog before = v.catalog();
        CoexistenceDeletion.RemoveGroupsResult res = CoexistenceDeletion.withoutAllGroups(before, Set.of());
        refreshDeleteAllVisual();
        if (res.removed() == 0) {
            sayToast(ModLanguage.get("gui.keybindoverview.coexist_nothing_to_delete"), Ui.WARN);
            return;
        }
        if (CoexistenceCatalogStore.saveExisting(res.catalog())) {
            KeybindOverviewScreen.recordCatalogUndo(before.id(), before, v.file() != null);
            CoexistenceCatalogStore.reload();
            afterLocalEdit();
            sayToast(ModLanguage.get("gui.keybindoverview.coexist_deleted_summary", res.removed(), res.skippedProtected()), Ui.OK);
        } else {
            sayToast(ModLanguage.get("gui.keybindoverview.coexistence_error.io"), Ui.FAIL);
        }
        rebuildWidgets();
    }

    private void deleteGroupRow(String gid) {
        CoexistenceCatalogs.View v = CoexistenceCatalogStore.find(catalogId);
        if (v == null || v.catalog() == null) return;
        CoexistenceCatalogs.Catalog before = v.catalog();
        String name = gid;
        boolean found = false;
        for (CoexistenceCatalogs.Group g : before.groups()) if (g.id().equals(gid)) { found = true; name = g.name(); break; }
        if (!found) return;
        CoexistenceCatalogs.Catalog updated = CoexistenceDeletion.withoutGroup(before, gid);
        if (CoexistenceCatalogStore.saveExisting(updated)) {
            KeybindOverviewScreen.recordCatalogUndo(before.id(), before, v.file() != null);
            CoexistenceCatalogStore.reload();
            afterLocalEdit();
            sayToast(ModLanguage.get("gui.keybindoverview.group_deleted_toast", name), Ui.OK);
        } else {
            sayToast(ModLanguage.get("gui.keybindoverview.coexistence_error.io"), Ui.FAIL);
        }
        rebuildWidgets();
    }

        private void undoGroupAction() { runSharedUndoToast(); }

    private void sameKeyOneClick() {
        CoexistenceCatalogs.View v = CoexistenceCatalogStore.find(catalogId);
        if (v == null || v.catalog() == null) return;
        CoexistenceCatalogs.Catalog before = v.catalog();
        List<SameKeyGroupPlanner.Entry> entries = new ArrayList<>();
        for (KeybindGroups.Group g : KeybindGroups.collect(minecraft)) {
            for (KeybindGroups.BindEntry e : g.entries()) {
                if (e.unbound()) continue;
                String label = KeybindGroups.comboDisplay(e.saveKey(), e.extraKeys());
                entries.add(new SameKeyGroupPlanner.Entry(
                        new CoexistenceCatalogs.FunctionRef(e.functionModId(), e.ruleId()),
                        e.saveKey(), e.extraKeys(), label));
            }
        }
        SameKeyGroupPlanner.Result res = SameKeyGroupPlanner.plan(entries, before.groups(),
                ModLanguage.get("gui.keybindoverview.same_key_group_name_tpl", "%s"),
                ModLanguage.get("gui.keybindoverview.same_key_group_desc"));
        if (res.groups().isEmpty()) {
            sayToast(ModLanguage.get("gui.keybindoverview.same_key_none"), Ui.WARN);
            return;
        }
        List<CoexistenceCatalogs.Group> merged = new ArrayList<>(before.groups());
        merged.addAll(res.groups());
        CoexistenceCatalogs.Catalog updated = new CoexistenceCatalogs.Catalog(before.id(), before.name(),
                before.author(), before.description(), before.enabled(), merged);
        if (CoexistenceCatalogStore.saveExisting(updated)) {
            KeybindOverviewScreen.recordCatalogUndo(before.id(), before, v.file() != null);
            CoexistenceCatalogStore.reload();
            afterLocalEdit();
            sayToast(ModLanguage.get("gui.keybindoverview.same_key_created_toast", res.groups().size(), res.skippedCovered()), Ui.OK);
        } else {
            sayToast(ModLanguage.get("gui.keybindoverview.coexistence_error.io"), Ui.FAIL);
        }
        rebuildWidgets();
    }

    private void afterLocalEdit() {
        if (undoOwner != null) undoOwner.refreshCoexistence();
        if (onSaved != null) onSaved.run();
    }

    private void sayToast(String text, int color) {
        toastText = text;
        toastColor = color;
        toastUntil = Util.getMillis() + 6000L;
    }

    private int listTop() {
        int base = layout != null ? layout.viewportTop() : 40;
        int maxTop = layout != null ? Math.max(base, layout.viewportBottom() - CoexistenceWizardLayout.ROW_HEIGHT) : base;
        return Math.min(maxTop, base + bannerOffsetPx);
    }

    private int listCapacity() {
        if (layout == null) return 1;
        return Math.max(1, (layout.viewportBottom() - listTop() + CoexistenceWizardLayout.ROW_GAP)
                / (CoexistenceWizardLayout.ROW_HEIGHT + CoexistenceWizardLayout.ROW_GAP));
    }

    private void drawChrome(GuiGraphics g) {
        CoexistenceWizardLayout.Panel p = layout != null ? layout : CoexistenceWizardLayout.compute(this.width, this.height);
        g.fill(0, 0, this.width, this.height, BG_COLOR);
        g.fill(p.panelX() - 1, p.panelY() + 2, p.panelX() + p.panelW() + 1, p.panelY() + p.panelH() + 2, 0x48000000);
        g.fill(p.panelX(), p.panelY(), p.panelX() + p.panelW(), p.panelY() + p.panelH(), PANEL_COLOR);
        g.renderOutline(p.panelX(), p.panelY(), p.panelW(), p.panelH(), Ui.PANEL_EDGE);
        g.fill(p.panelX() + 1, p.panelY() + 1, p.panelX() + p.panelW() - 1, p.panelY() + 2, 0x18FFFFFF);
        String title = KeybindOverviewScreen.clip(font,
                ModLanguage.get(step == 1 ? "gui.keybindoverview.wizard_title_1" : "gui.keybindoverview.wizard_title_2"),
                p.contentW());
        g.drawString(font, title, p.panelX() + (p.panelW() - font.width(title)) / 2, p.titleY(), Ui.TEXT, false);
        Ui.accentRule(g, p.panelX() + p.panelW() / 2, p.titleY() + font.lineHeight + 2, Ui.ACCENT);
        Ui.toolbarBand(g, p.contentX() - 3, p.panelY() + 39, p.contentW() + 6, Math.max(24, tbBottom - p.panelY() - 36), 0.72f);
        Ui.divider(g, p.contentX(), p.footerTop() - 3, p.contentW(), 0.75f);
        String hintKey = step == 1 ? "gui.keybindoverview.wizard_step1_hint" : "gui.keybindoverview.wizard_step2_hint";
        String statsText = (step == 1 && backupStats.readable() && backupStats.fileCount() > 0)
                ? ModLanguage.get("gui.keybindoverview.backup_stats",
                        String.valueOf(backupStats.fileCount()), BackupStats.formatBytes(backupStats.totalBytes()))
                : "";
        int statsW = statsText.isEmpty() ? 0 : font.width(statsText);
        boolean showStats = statsW > 0 && p.contentW() >= 340 && statsW + 140 <= p.contentW();
        int hintMax = showStats ? p.contentW() - statsW - Ui.S12 : p.contentW();
        String hint = KeybindOverviewScreen.clip(font, ModLanguage.get(hintKey), Math.max(40, hintMax));
        if (showStats) {
            g.drawString(font, hint, p.contentX(), p.hintY(), Ui.TEXT_DIM, false);
            g.drawString(font, statsText, p.contentX() + p.contentW() - statsW, p.hintY(), Ui.TEXT_FAINT, false);
        } else {
            g.drawString(font, hint, p.panelX() + (p.panelW() - font.width(hint)) / 2, p.hintY(), Ui.TEXT_DIM, false);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        drawChrome(g);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);

        CoexistenceWizardLayout.Panel p = layout;
        int vpTop = listTop();
        int cap = listCapacity();
        double smoothCurrent = smooth.update(Util.getMillis());
        int count = currentItemCount();
        smooth.setMaxScroll(CoexistenceWizardLayout.maxScrollRows(count, cap));
        if (smoothCurrent > smooth.maxScroll()) smoothCurrent = smooth.current();
        boolean hasBar = smooth.maxScroll() > 0.0001;
        int vpRight = p.contentX() + p.contentW() - (hasBar ? 7 : 0);

        Ui.innerBox(g, p.contentX() - 2, vpTop - 1, p.contentW() + 4, Math.max(12, p.viewportBottom() - vpTop + 2), 1f);
        // Clip to viewport: partially entering rows glide pixel by pixel from bottom edge, never pop in.
        g.enableScissor(p.contentX() - 2, vpTop, vpRight, p.viewportBottom());
        try {
            if (count == 0) {
                String empty = ModLanguage.get(step == 1 ? "gui.keybindoverview.wizard_step1_hint" : "gui.keybindoverview.wizard_no_groups");
                empty = KeybindOverviewScreen.clip(font, empty, Math.max(40, vpRight - p.contentX() - 12));
                int ey = vpTop + Math.max(6, (p.viewportBottom() - vpTop - font.lineHeight) / 2);
                g.drawString(font, empty, p.contentX() + (vpRight - p.contentX() - font.width(empty)) / 2,
                        ey, Ui.TEXT_DIM, false);
            } else if (step == 1) {
                renderCatalogRows(g, p, vpTop, cap, smoothCurrent, count, vpRight, mouseX, mouseY);
            } else {
                renderGroupRows(g, p, vpTop, cap, smoothCurrent, count, vpRight, mouseX, mouseY);
            }
        } finally {
            g.disableScissor();
        }

        if (hasBar) renderScrollbar(g, p, vpTop, cap, smoothCurrent, count, vpRight);

        if (deleteAllButton != null) {
            boolean armed = CoexistenceDeletion.confirmWindowActive(deleteAllArmedAt, Util.getMillis());
            boolean over = mouseX >= deleteAllButton.getX() && mouseX < deleteAllButton.getX() + deleteAllButton.getWidth()
                    && mouseY >= deleteAllButton.getY() && mouseY < deleteAllButton.getY() + deleteAllButton.getHeight();
            if (deleteAllArmedAt > 0 && (!armed || !over)) {
                deleteAllArmedAt = 0;
                armed = false;
                refreshDeleteAllVisual();
            }
            if (armed) {
                g.renderOutline(deleteAllButton.getX() - 1, deleteAllButton.getY() - 1,
                        deleteAllButton.getWidth() + 2, deleteAllButton.getHeight() + 2, Ui.HARD);
            }
        }

        if (step == 1 && nextButton != null && nextButton.active) {
            g.renderOutline(nextButton.getX() - 1, nextButton.getY() - 1,
                    nextButton.getWidth() + 2, nextButton.getHeight() + 2, Ui.ACCENT);
        }
        // Highlight primary action button on step 2 (+ Create Group) cleanly
        if (step == 2 && footerRects.size() >= 2) {
            ButtonFlow.Rect createR = footerRects.get(1);
            g.renderOutline(createR.x() - 1, createR.y() - 1, createR.width() + 2, createR.height() + 2, Ui.ACCENT);
        }
        // Toast always last, opaque dark card in the reserved band (never overlaps buttons or list rows).
        if (toastText != null && Util.getMillis() < toastUntil) {
            String clipped = KeybindOverviewScreen.clip(font, toastText, p.contentW() - 26);
            ButtonFlow.Rect tr = CoexistenceWizardLayout.toastRect(font.width(clipped), p);
            g.fill(tr.x() - 1, tr.y(), tr.right() + 1, tr.bottom(), 0xFF0D0E13);
            g.fill(tr.x(), tr.y(), tr.right(), tr.bottom(), TOAST_BG);
            g.renderOutline(tr.x(), tr.y(), tr.width(), tr.height(), Ui.mix(PANEL_COLOR, toastColor, 0.55f));
            g.fill(tr.x() + 4, tr.y() + (tr.height() - 3) / 2, tr.x() + 7, tr.y() + (tr.height() + 3) / 2, toastColor);
            g.drawString(font, clipped, tr.x() + 11, tr.y() + (tr.height() - font.lineHeight) / 2, Ui.TEXT, false);
        }
    }

    private void renderCatalogRows(GuiGraphics g, CoexistenceWizardLayout.Panel p, int vpTop, int cap, double smoothCurrent,
                                   int count, int vpRight, int mouseX, int mouseY) {
        List<CoexistenceCatalogs.View> views = validViews();
        int statusW = Math.max(62, Ui.measuredWidth(font,
                ModLanguage.text("gui.keybindoverview.coexistence_state_disabled")) + 8);
        int rowW = vpRight - p.contentX();
        boolean insideVp = mouseX >= p.contentX() && mouseX < vpRight && mouseY >= vpTop && mouseY < p.viewportBottom();
        int first = CoexistenceWizardLayout.firstDrawnIndex(smoothCurrent, count);
        int last = CoexistenceWizardLayout.lastDrawnExclusive(smoothCurrent, cap, count);
        for (int i = first; i < last && i < views.size(); i++) {
            CoexistenceCatalogs.Catalog c = views.get(i).catalog();
            int ry = CoexistenceWizardLayout.rowY(i, smoothCurrent, vpTop);
            if (ry >= p.viewportBottom() || ry + CoexistenceWizardLayout.ROW_HEIGHT <= vpTop) continue;
            CoexistenceWizardLayout.RowCols cols = CoexistenceWizardLayout.step1RowCols(p.contentX(), ry, rowW, statusW, DEL_BTN_W);
            boolean selected = c.id() != null && c.id().equals(catalogId);
            boolean hoverMain = insideVp && cols.main().contains(mouseX, mouseY);
            g.fill(cols.main().x(), ry, cols.main().right(), ry + CoexistenceWizardLayout.ROW_HEIGHT,
                    selected ? 0xFF283247 : (hoverMain ? 0xFF252B39 : 0xFF202430));
            g.renderOutline(cols.main().x(), ry, cols.main().width(), CoexistenceWizardLayout.ROW_HEIGHT,
                    selected ? Ui.ACCENT : 0xFF343B4D);
            if (selected) g.fill(cols.main().x() + 1, ry + 2, cols.main().x() + 3, ry + CoexistenceWizardLayout.ROW_HEIGHT - 2, Ui.ACCENT);
            String name = CoexistenceCatalogs.displayLabel(c, c.name(), ModLanguage.get("gui.keybindoverview.default_catalog_name"));
            String label = KeybindOverviewScreen.clip(font, (selected ? "> " : "") + name, Math.max(16, cols.main().width() - 14));
            g.drawString(font, label, cols.main().x() + 6,
                    ry + (CoexistenceWizardLayout.ROW_HEIGHT - font.lineHeight) / 2, Ui.TEXT, false);

            ButtonFlow.Rect sr = cols.status();
            g.fill(sr.x(), sr.y(), sr.right(), sr.bottom(), c.enabled() ? 0xFF203D31 : 0xFF292D38);
            g.renderOutline(sr.x(), sr.y(), sr.width(), sr.height(), c.enabled() ? 0xFF428267 : 0xFF454C5E);
            String st = ModLanguage.get(c.enabled() ? "gui.keybindoverview.coexistence_state_enabled"
                    : "gui.keybindoverview.coexistence_state_disabled");
            if (font.width(st) > sr.width() - 6) st = KeybindOverviewScreen.clip(font, st, Math.max(8, sr.width() - 6));
            g.drawString(font, st, sr.x() + (sr.width() - font.width(st)) / 2,
                    ry + (CoexistenceWizardLayout.ROW_HEIGHT - font.lineHeight) / 2, c.enabled() ? Ui.OK : Ui.TEXT_DIM, false);

            boolean isDefault = CoexistenceDeletion.isDefaultCatalogId(c.id());
            boolean delHover = insideVp && cols.delete().contains(mouseX, mouseY);
            drawDeleteButton(g, font, cols.delete(), !isDefault, delHover);
            if (insideVp && isDefault && cols.delete().contains(mouseX, mouseY)) {
                Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.default_catalog_protected", mouseX, mouseY);
            } else if (insideVp && !isDefault && delHover) {
                Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.catalog_row_delete", mouseX, mouseY);
            }
        }
    }

    private void renderGroupRows(GuiGraphics g, CoexistenceWizardLayout.Panel p, int vpTop, int cap, double smoothCurrent,
                                 int count, int vpRight, int mouseX, int mouseY) {
        CoexistenceCatalogs.View view = CoexistenceCatalogStore.find(catalogId);
        if (view == null || view.catalog() == null) return;
        List<CoexistenceCatalogs.Group> groups = view.catalog().groups();
        int rowW = vpRight - p.contentX();
        boolean insideVp = mouseX >= p.contentX() && mouseX < vpRight && mouseY >= vpTop && mouseY < p.viewportBottom();
        int first = CoexistenceWizardLayout.firstDrawnIndex(smoothCurrent, count);
        int last = CoexistenceWizardLayout.lastDrawnExclusive(smoothCurrent, cap, count);
        String tpl = net.minecraft.locale.Language.getInstance().getOrDefault("gui.keybindoverview.wizard_group_info");
        for (int i = first; i < last && i < groups.size(); i++) {
            CoexistenceCatalogs.Group grp = groups.get(i);
            int ry = CoexistenceWizardLayout.rowY(i, smoothCurrent, vpTop);
            if (ry >= p.viewportBottom() || ry + CoexistenceWizardLayout.ROW_HEIGHT <= vpTop) continue;
            CoexistenceWizardLayout.RowCols cols = CoexistenceWizardLayout.step2RowCols(p.contentX(), ry, rowW, DEL_BTN_W);
            boolean hover = insideVp && cols.main().contains(mouseX, mouseY);
            g.fill(cols.main().x(), ry, cols.main().right(), ry + CoexistenceWizardLayout.ROW_HEIGHT, hover ? 0xFF252B39 : 0xFF202430);
            g.renderOutline(cols.main().x(), ry, cols.main().width(), CoexistenceWizardLayout.ROW_HEIGHT, hover ? 0xFF4C5772 : 0xFF343B4D);
            String name = DefaultCoexistenceCatalog.displayName(grp.id(), CoexistenceGroupEdits.distinctGroupName(groups, grp));
            String raw = CoexistenceWizardLayout.groupRowLabel(tpl, name, grp.functions().size());
            String label = KeybindOverviewScreen.clip(font, raw, Math.max(16, cols.main().width() - 12));
            g.drawString(font, label, cols.main().x() + 6,
                    ry + (CoexistenceWizardLayout.ROW_HEIGHT - font.lineHeight) / 2, Ui.TEXT, false);
            boolean delHover = insideVp && cols.delete().contains(mouseX, mouseY);
            drawDeleteButton(g, font, cols.delete(), true, delHover);
            if (delHover) Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.catalog_group_row_delete", mouseX, mouseY);
        }
    }

    private void renderScrollbar(GuiGraphics g, CoexistenceWizardLayout.Panel p, int vpTop, int cap, double smoothCurrent,
                                 int count, int vpRight) {
        int trackX = vpRight + 3;
        int trackH = Math.max(1, p.viewportBottom() - vpTop);
        int thumbH = Math.max(18, Math.min(trackH, Math.round(trackH * (float) cap / Math.max(1, count))));
        double ratio = smooth.maxScroll() > 0 ? smoothCurrent / smooth.maxScroll() : 0.0;
        int thumbY = vpTop + (int) Math.round((trackH - thumbH) * Math.max(0.0, Math.min(1.0, ratio)));
        g.fill(trackX, vpTop, trackX + 3, p.viewportBottom(), 0x360C0E14);
        g.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, scrollbarDragging ? Ui.ACCENT : 0xFF5D6886);
    }

    static void drawDeleteButton(GuiGraphics g, net.minecraft.client.gui.Font font, ButtonFlow.Rect r,
                                 boolean enabled, boolean hover) {
        int bg = enabled ? (hover ? 0xFF4E232A : 0xFF351B21) : 0xFF23252C;
        int edge = enabled ? 0xFFCC5555 : 0xFF464A56;
        g.fill(r.x(), r.y(), r.right(), r.bottom(), bg);
        g.renderOutline(r.x(), r.y(), r.width(), r.height(), edge);
        String txt = ModLanguage.get("gui.keybindoverview.row_delete_btn");
        if (font.width(txt) > r.width() - 6) txt = ModLanguage.get("gui.keybindoverview.row_delete_short");
        int tc = enabled ? Ui.FAIL : Ui.TEXT_DIM;
        g.drawString(font, txt, r.x() + (r.width() - font.width(txt)) / 2,
                r.y() + (r.height() - font.lineHeight) / 2, tc, false);
    }

    private int statusWidth() {
        return Math.max(62, Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.coexistence_state_disabled")) + 8);
    }

    private int rowIndexAtMouse(double mouseY, double smoothCurrent, int count) {
        int vpTop = listTop();
        if (layout == null || mouseY < vpTop || mouseY >= layout.viewportBottom()) return -1;
        int first = CoexistenceWizardLayout.firstDrawnIndex(smoothCurrent, count);
        int last = CoexistenceWizardLayout.lastDrawnExclusive(smoothCurrent, listCapacity(), count);
        for (int i = first; i < last && i < count; i++) {
            int ry = CoexistenceWizardLayout.rowY(i, smoothCurrent, vpTop);
            if (mouseY >= ry && mouseY < ry + CoexistenceWizardLayout.ROW_HEIGHT) return i;
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && layout != null) {
            double mx = event.x(), my = event.y();
            int vpTop = listTop();
            if (smooth.maxScroll() > 0.0001 && mx >= layout.contentX() + layout.contentW() - 8
                    && mx <= layout.contentX() + layout.contentW() + 2
                    && my >= vpTop && my <= layout.viewportBottom()) {
                scrollbarDragging = true;
                updateScrollbarFromMouse(my);
                return true;
            }
            int row = rowIndexAtMouse(my, smooth.current(), currentItemCount());
            boolean inRowX = mx >= layout.contentX() && mx < layout.contentX() + layout.contentW();
            if (row >= 0 && inRowX) {
                int ry = CoexistenceWizardLayout.rowY(row, smooth.current(), vpTop);
                int rowW = layout.contentW() - (smooth.maxScroll() > 0.0001 ? 7 : 0);
                if (step == 1) {
                    List<CoexistenceCatalogs.View> views = validViews();
                    if (row < views.size()) {
                        CoexistenceCatalogs.Catalog c = views.get(row).catalog();
                        CoexistenceWizardLayout.RowCols cols = CoexistenceWizardLayout.step1RowCols(
                                layout.contentX(), ry, rowW, statusWidth(), DEL_BTN_W);
                        if (cols.delete().contains(mx, my)) {
                            deleteAllArmedAt = 0;
                            refreshDeleteAllVisual();
                            deleteCatalogRow(c.id());
                            return true;
                        }
                        if (cols.status().contains(mx, my)) {
                            CoexistenceCatalogs.View beforeC = CoexistenceCatalogStore.find(c.id());
                            if (CoexistenceCatalogStore.setEnabled(c.id(), !c.enabled())) {
                                if (beforeC != null) KeybindOverviewScreen.recordCatalogUndo(c.id(), beforeC.catalog(), beforeC.file() != null);
                                CoexistenceCatalogStore.reload();
                                afterLocalEdit();
                            }
                            rebuildWidgets();
                            return true;
                        }
                        if (cols.main().contains(mx, my)) {
                            deleteAllArmedAt = 0;
                            catalogId = c.id();
                            step = 2;
                            smooth.setImmediate(0);
                            rebuildWidgets();
                            return true;
                        }
                    }
                } else {
                    CoexistenceCatalogs.View v = CoexistenceCatalogStore.find(catalogId);
                    if (v != null && v.catalog() != null && row < v.catalog().groups().size()) {
                        CoexistenceWizardLayout.RowCols cols = CoexistenceWizardLayout.step2RowCols(
                                layout.contentX(), ry, rowW, DEL_BTN_W);
                        String gid = v.catalog().groups().get(row).id();
                        if (cols.delete().contains(mx, my)) {
                            deleteAllArmedAt = 0;
                            refreshDeleteAllVisual();
                            deleteGroupRow(gid);
                            return true;
                        }
                        if (cols.main().contains(mx, my)) {
                            for (CoexistenceCatalogs.Group cur : v.catalog().groups()) {
                                if (cur.id().equals(gid)) { openGroupEditor(cur); break; }
                            }
                            return true;
                        }
                    }
                }
            }
        }
        if (deleteAllArmedAt > 0 && deleteAllButton != null) {
            boolean inside = event.x() >= deleteAllButton.getX() && event.x() < deleteAllButton.getX() + deleteAllButton.getWidth()
                    && event.y() >= deleteAllButton.getY() && event.y() < deleteAllButton.getY() + deleteAllButton.getHeight();
            if (!inside) { deleteAllArmedAt = 0; refreshDeleteAllVisual(); }
        }
        return super.mouseClicked(event, doubled);
    }

    private void updateScrollbarFromMouse(double mouseY) {
        CoexistenceWizardLayout.Panel p = layout;
        int vpTop = listTop();
        int trackH = Math.max(1, p.viewportBottom() - vpTop);
        int thumbH = Math.max(18, Math.min(trackH, Math.round(trackH * (float) listCapacity()
                / Math.max(1, currentItemCount()))));
        double ratio = trackH > thumbH ? (mouseY - vpTop - thumbH / 2.0) / (trackH - thumbH) : 0.0;
        smooth.setImmediate(Math.max(0.0, Math.min(1.0, ratio)) * smooth.maxScroll());
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dragX, double dragY) {
        if (scrollbarDragging && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            updateScrollbarFromMouse(event.y());
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (scrollbarDragging && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            scrollbarDragging = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (layout != null && mouseX >= layout.contentX() - 8 && mouseX <= layout.contentX() + layout.contentW()
                && mouseY >= listTop() && mouseY < layout.viewportBottom() && scrollY != 0) {
            smooth.onWheel(scrollY, CoexistenceWizardLayout.WHEEL_STEP_ROWS);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        // Vanilla Screen.onClose() clears the screen stack; return to the real parent instead.
        if (this.minecraft != null) this.minecraft.setScreen(parent);
    }

    private List<CoexistenceCatalogs.View> validViews() {
        List<CoexistenceCatalogs.View> out = new ArrayList<>();
        for (CoexistenceCatalogs.View v : CoexistenceCatalogStore.views()) {
            if (v.valid() && v.catalog() != null) out.add(v);
        }
        return out;
    }

    private void newCatalog() {
        List<CoexistenceCatalogs.View> views = validViews();
        Set<String> ids = new HashSet<>();
        for (CoexistenceCatalogs.View v : views) ids.add(v.catalog().id());
        String id = CoexistenceGroupEdits.newCatalogId(String.join(",", ids));
        String name = ModLanguage.get("gui.keybindoverview.wizard_new_catalog_name", String.valueOf(views.size() + 1));
        CoexistenceCatalogs.Catalog created = new CoexistenceCatalogs.Catalog(id, name, "", "", true, List.of());
        if (CoexistenceCatalogStore.saveNew(created)) {
            KeybindOverviewScreen.recordCatalogUndo(created.id(), null, false);
            CoexistenceCatalogStore.reload();
            catalogId = created.id();
        }
        rebuildWidgets();
    }

    private void openGroupEditor(CoexistenceCatalogs.Group group) {
        openWizardGroup(catalogId, group, null);
    }

    private List<String> topToolbarLabels() {
        String smart = Ui.toggle(CoexistenceStore.isEnabled()) + ModLanguage.get("gui.keybindoverview.smart_filter");
        if (step == 1) {
            return List.of(smart,
                    ModLanguage.get("gui.keybindoverview.import_btn"),
                    ModLanguage.get("gui.keybindoverview.export_short"),
                    ModLanguage.get("gui.keybindoverview.coexistence_reset"),
                    ModLanguage.get("gui.keybindoverview.catalog_restore_default_short"));
        }
        return List.of(smart,
                ModLanguage.get("gui.keybindoverview.import_btn"),
                ModLanguage.get("gui.keybindoverview.export_short"),
                ModLanguage.get("gui.keybindoverview.coexistence_reset"));
    }

    private void onImportRules() {
        List<java.nio.file.Path> candidates = CoexistenceStore.importCandidates();
        if (candidates.isEmpty()) {
            sayToast(ModLanguage.get("gui.keybindoverview.coexistence_import_none"), Ui.FAIL);
            return;
        }
        java.nio.file.Path source = candidates.get(0);
        this.minecraft.setScreen(new ConfirmScreen(this,
                ModLanguage.text("gui.keybindoverview.confirm_title"),
                ModLanguage.text("gui.keybindoverview.coexistence_confirm_import", source.getFileName().toString()),
                ModLanguage.text("gui.keybindoverview.confirm_action_import"),
                ModLanguage.text("gui.keybindoverview.cancel"), () -> {
            CoexistenceRules.State before = CoexistenceStore.snapshotState();
            this.minecraft.setScreen(this);
            if (CoexistenceStore.importFile(source)) {
                KeybindOverviewScreen.recordCoexistenceUndo(before);
                if (undoOwner != null) undoOwner.refreshCoexistence();
                sayToast(ModLanguage.get("gui.keybindoverview.coexistence_imported"), Ui.OK);
            } else {
                sayToast(CoexistenceStore.importFailureMessage(source), Ui.FAIL);
            }
            rebuildWidgets();
        }, true));
    }

    private void onExportRules() {
        java.nio.file.Path exported = CoexistenceStore.exportFile();
        if (exported == null) {
            sayToast(ModLanguage.get("gui.keybindoverview.export_failed_here"), Ui.FAIL);
        } else {
            sayToast(ModLanguage.get("gui.keybindoverview.coexistence_exported",
                    CatalogErrorText.relativeConfigPath(exported, net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir())), Ui.OK);
        }
    }

    private void onToggleSmartFilter() {
        boolean next = !CoexistenceStore.isEnabled();
        CoexistenceStore.setEnabled(next);
        if (undoOwner != null) undoOwner.refreshCoexistence();
        sayToast(ModLanguage.get(next ? "gui.keybindoverview.coexistence_state_enabled"
                : "gui.keybindoverview.coexistence_state_disabled"), Ui.OK);
        rebuildWidgets();
    }

    private void onResetRules() {
        this.minecraft.setScreen(new ConfirmScreen(this,
                ModLanguage.text("gui.keybindoverview.confirm_title"),
                ModLanguage.text("gui.keybindoverview.coexistence_confirm_reset"),
                ModLanguage.text("gui.keybindoverview.coexistence_reset"),
                ModLanguage.text("gui.keybindoverview.cancel"), () -> {
            CoexistenceRules.State before = CoexistenceStore.snapshotState();
            this.minecraft.setScreen(this);
            if (CoexistenceStore.resetRules()) {
                KeybindOverviewScreen.recordCoexistenceUndo(before);
                if (undoOwner != null) undoOwner.refreshCoexistence();
                sayToast(ModLanguage.get("gui.keybindoverview.coexistence_reset_done"), Ui.OK);
            } else {
                sayToast(ModLanguage.get("gui.keybindoverview.coexistence_error.io"), Ui.FAIL);
            }
            rebuildWidgets();
        }, true));
    }
    private void openWizardGroup(String targetId, CoexistenceCatalogs.Group group, String errorMsg) {
        CatalogGroupScreen screen = new CatalogGroupScreen(this, group, g -> saveWizardGroup(targetId, g), group == null ? focusRuleId : null);
        if (errorMsg != null) screen.withErrorMessage(errorMsg);
        this.minecraft.setScreen(screen);
    }

    private void saveWizardGroup(String targetId, CoexistenceCatalogs.Group saved) {
        CoexistenceCatalogs.View v = CoexistenceCatalogStore.find(targetId);
        if (v == null) { this.minecraft.setScreen(this); return; }
        if (CoexistenceGroupEdits.nameTakenByOther(v.catalog(), saved)) {
            openWizardGroup(targetId, saved, ModLanguage.get("gui.keybindoverview.group_name_exists"));
            return;
        }
        CoexistenceCatalogs.Catalog updated = CoexistenceGroupEdits.upsertGroup(v.catalog(), saved);
        if (!CoexistenceCatalogStore.saveExisting(updated)) { this.minecraft.setScreen(this); return; }
        KeybindOverviewScreen.recordCatalogUndo(targetId, v.catalog(), v.file() != null);
        CoexistenceCatalogStore.reload();
        if (undoOwner != null) undoOwner.refreshCoexistence();
        if (onSaved != null) onSaved.run();
        this.minecraft.setScreen(this);
    }
}

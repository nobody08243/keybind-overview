package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Manual three-step flow: pick catalog -> pick/create group -> edit functions and save. */
public class CoexistenceGroupWizardScreen extends Screen {
    private final Screen parent;
    private final KeybindOverviewScreen undoOwner;
    private final String focusRuleId;
    private final Runnable onSaved;

    int step = 1;
    String catalogId;
    String savedMessage;
    private int scroll = 0;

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
        List<CoexistenceCatalogs.View> valid = validViews();
        if (valid.isEmpty()) {
            int bw = Math.min(170, (Ui.wideW(this.width) - 16) / 3);
            int bx = (this.width - (bw * 3 + 16)) / 2;
            int by = this.height - 34;
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.wizard_back"),
                    "gui.keybindoverview.tooltip.back", bx, by, bw, Ui.BTN_H, b -> onClose()));
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.wizard_new_catalog"),
                    "gui.keybindoverview.tooltip.catalog_add", bx + bw + 8, by, bw, Ui.BTN_H, b -> { newCatalog(); step = 1; }));
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.catalog_restore_default"),
                    "gui.keybindoverview.tooltip.catalog_restore_default", bx + 2 * (bw + 8), by, bw, Ui.BTN_H, b -> restoreDefaultHere()));
            return;
        }

        if (catalogId == null || CoexistenceCatalogStore.find(catalogId) == null) {
            catalogId = valid.get(0).catalog().id();
        }

        int contentW = Ui.wideW(this.width);
        int x = Ui.wideX(this.width);
        int top = 74;
        int rowH = 30;
        int bottomBarY = this.height - 34;
        int visible = Math.max(1, Math.min(10, (bottomBarY - 22 - top) / rowH));

        if (step == 1) {
            scroll = Math.max(0, Math.min(scroll, Math.max(0, valid.size() - visible)));
            int statusW = Math.max(62, Ui.measuredWidth(font,
                    ModLanguage.text("gui.keybindoverview.coexistence_state_disabled")) + 8);
            for (int i = scroll; i < Math.min(valid.size(), scroll + visible); i++) {
                CoexistenceCatalogs.Catalog c = valid.get(i).catalog();
                int y = top + (i - scroll) * rowH;
                Component label = Component.literal((c.id().equals(catalogId) ? "> " : "") + CoexistenceCatalogs.displayLabel(c, c.name(), ModLanguage.get("gui.keybindoverview.default_catalog_name")));
                addRenderableWidget(Ui.button(font, label, "gui.keybindoverview.tooltip.catalog_open", x, y, contentW - statusW - Ui.S4, 24, b -> {
                    this.catalogId = c.id();
                    this.step = 2;
                    this.scroll = 0;
                    rebuildWidgets();
                }));
                Component st = ModLanguage.text(c.enabled()
                        ? "gui.keybindoverview.coexistence_state_enabled"
                        : "gui.keybindoverview.coexistence_state_disabled");
                addRenderableWidget(Ui.button(font, st, "gui.keybindoverview.tooltip.catalog_toggle",
                        x + contentW - statusW, y, statusW, 24, b -> {
                    CoexistenceCatalogs.View beforeC = CoexistenceCatalogStore.find(c.id());
                    if (CoexistenceCatalogStore.setEnabled(c.id(), !c.enabled())) {
                        if (beforeC != null) KeybindOverviewScreen.recordCatalogUndo(c.id(), beforeC.catalog(), beforeC.file() != null);
                        CoexistenceCatalogStore.reload();
                    }
                    rebuildWidgets();
                }));
            }
            int by = bottomBarY;
            int third = (contentW - 2 * Ui.S8) / 3;
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.wizard_back"),
                    "gui.keybindoverview.tooltip.back", x, by, third, Ui.BTN_H, b -> onClose()));
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.wizard_new_catalog"),
                    "gui.keybindoverview.tooltip.catalog_add", x + third + Ui.S8, by, third, Ui.BTN_H, b -> newCatalog()));
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.wizard_next"),
                    "gui.keybindoverview.tooltip.wizard_next", x + 2 * (third + Ui.S8), by, contentW - 2 * (third + Ui.S8), Ui.BTN_H, b -> {
                this.step = 2;
                this.scroll = 0;
                rebuildWidgets();
            }));
        } else {
            CoexistenceCatalogs.Catalog cat = CoexistenceCatalogStore.find(catalogId).catalog();
            List<CoexistenceCatalogs.Group> groups = cat.groups();
            for (int i = scroll; i < Math.min(groups.size(), scroll + visible); i++) {
                CoexistenceCatalogs.Group g = groups.get(i);
                int y = top + (i - scroll) * rowH;
                Component label = Component.literal(ModLanguage.get("gui.keybindoverview.wizard_group_info",
                        CoexistenceGroupEdits.distinctGroupName(groups, g), String.valueOf(g.functions().size())));
                addRenderableWidget(Ui.button(font, label, "gui.keybindoverview.tooltip.catalog_group_edit", x, y, contentW, 24, b -> openGroupEditor(g)));
            }
            int by = bottomBarY;
            int half = (contentW - Ui.S8) / 2;
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.wizard_prev"),
                    "gui.keybindoverview.tooltip.back", x, by, half, Ui.BTN_H, b -> {
                this.step = 1;
                this.scroll = 0;
                rebuildWidgets();
            }));
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.wizard_create_group"),
                    "gui.keybindoverview.tooltip.catalog_group_add", x + half + Ui.S8, by, contentW - half - Ui.S8, Ui.BTN_H,
                    b -> openGroupEditor(null)));
        }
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

    private void openWizardGroup(String targetId, CoexistenceCatalogs.Group group, String errorMsg) {
        CatalogGroupScreen screen = new CatalogGroupScreen(this, group, g -> saveWizardGroup(targetId, g));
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
    private void restoreDefaultHere() {
        CoexistenceCatalogs.Catalog def = new CoexistenceCatalogs.Catalog(CoexistenceCatalogStore.QUICK_CATALOG_ID,
                ModLanguage.get("gui.keybindoverview.default_catalog_name"), "", "", true, List.of());
        CoexistenceCatalogs.View existing = CoexistenceCatalogStore.find(def.id());
        KeybindColors.setDefaultCatalogSuppressed(false);
        boolean ok = existing != null ? CoexistenceCatalogStore.saveExisting(def) : CoexistenceCatalogStore.saveNew(def);
        if (ok) {
            KeybindOverviewScreen.recordCatalogUndo(def.id(), null, false);
            CoexistenceCatalogStore.clearDefaultSuppression();
            CoexistenceCatalogStore.reload();
            catalogId = def.id();
            step = 1;
        }
        rebuildWidgets();
    }

    private void backWithNameError(String cid, String name) {
        CoexistenceGroupWizardScreen back = new CoexistenceGroupWizardScreen(parent, undoOwner, focusRuleId, onSaved);
        back.catalogId = cid;
        back.step = 2;
        back.savedMessage = ModLanguage.get("gui.keybindoverview.group_name_exists") + ": " + name;
        this.minecraft.setScreen(back);
    }
}

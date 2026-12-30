package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pair-level marking, restore, import/export and reset. Also reachable with filtering off. */
public class CoexistenceScreen extends Screen {
    private static final int ROW_H = 64;

    private final KeybindOverviewScreen parent;
    private final String focusRuleId;
    private final Anim.Transition transition = new Anim.Transition(220, 110);
    private final List<RowModel> rows = new ArrayList<>();
    private final List<RowModel> allRows = new ArrayList<>();
    private EditBox searchBox;
    private String searchQuery = "";
    private final List<Button> rowButtons = new ArrayList<>();
    private final Map<String, String> pairLevels = new HashMap<>();
    private final Map<String, IndexMarquee.Clock> modMarqueeClocks = new HashMap<>();
    private int scroll;
    private int visibleRows;
    private int listTop;
    private String message;
    private int messageColor;
    private long messageUntil;
    private long messageStartMs;

    private record RowModel(CoexistencePair pair, String firstName, String secondName,
                            String firstMod, String secondMod, String firstKeys, String secondKeys,
                            String signature, CoexistenceRules.RuleView view) {
        private String fullEndpoint(boolean first) {
            return (first ? firstMod + "\n" + firstName + " · " + firstKeys + "\n" + pair.firstId()
                    : secondMod + "\n" + secondName + " · " + secondKeys + "\n" + pair.secondId());
        }
    }

    public CoexistenceScreen(KeybindOverviewScreen parent, String focusRuleId) {
        super(ModLanguage.text("gui.keybindoverview.coexistence_title"));
        this.parent = parent;
        this.focusRuleId = focusRuleId;
    }

    KeybindOverviewScreen undoOwner() { return parent; }

    @Override
    protected void init() {
        rebuildRows();
        int w = Ui.wideW(this.width);
        int x = Ui.wideX(this.width);
        addRenderableWidget(Ui.button(font, toggleLabel(), "gui.keybindoverview.tooltip.smart_filter",
                x, 28, w, Ui.BTN_H, b -> {
            if (CoexistenceStore.setEnabled(!CoexistenceStore.isEnabled())) {
                parent.refreshCoexistence();
                b.setMessage(toggleLabel());
            } else sayError();
        }));

        List<String> keys = List.of(
                focusRuleId != null && !focusRuleId.isBlank() ? "quick_group_add_this" : "quick_group_btn",
                "catalogs", "import_btn", "export_short", "coexistence_reset", "back");
        List<Integer> widths = keys.stream().map(k -> Ui.measuredWidth(font,
                ModLanguage.text("gui.keybindoverview." + k))).toList();
        ButtonFlow.Result flow = ButtonFlow.flow(widths, x, 52, w, Ui.S4, Ui.BTN_H);
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            Runnable action = switch (key) {
                case "quick_group_add_this", "quick_group_btn" -> this::onQuickAddGroup;
                case "catalogs" -> () -> minecraft.setScreen(new CatalogScreen(this));
                case "import_btn" -> this::onImport;
                case "export_short" -> this::onExport;
                case "coexistence_reset" -> this::onReset;
                default -> this::onClose;
            };
            addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview." + key,
                    "gui.keybindoverview.tooltip." + key, flow.rects().get(i), b -> action.run()));
        }

        searchBox = new EditBox(this.font, x, flow.bottom() + 6, Math.min(w, 260), Ui.BTN_H,
                ModLanguage.text("gui.keybindoverview.coexistence_search_hint"));
        searchBox.setMaxLength(80);
        searchBox.setValue(searchQuery);
        searchBox.setResponder(q -> {
            searchQuery = q;
            scroll = 0;
            applyFilter();
            rebuildRowWidgets();
        });
        addRenderableWidget(searchBox);
        listTop = searchBox.getY() + Ui.BTN_H + 20;
        visibleRows = Math.max(1, (this.height - listTop - 28) / ROW_H);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visibleRows)));
        rowButtons.clear();
        String fallback = CoexistenceStore.consumeFallbackNotice();
        if (fallback != null) {
            say(ModLanguage.get("gui.keybindoverview.coexistence_fallback_notice"), Ui.FAIL);
        }
        addRowWidgets();
    }

    private void addRowWidgets() {
        int x = Ui.wideX(this.width);
        int w = Ui.wideW(this.width);
        int gap = Ui.S4;
        for (int i = scroll; i < Math.min(rows.size(), scroll + visibleRows); i++) {
            RowModel row = rows.get(i);
            int y = listTop + (i - scroll) * ROW_H + 3;
            CoexistenceRules.RuleView view = row.view();
            boolean builtIn = view != null && view.origin() == CoexistenceRules.Origin.BUILT_IN;
            boolean hasDelete = view != null && (!builtIn || view.active());
            boolean hasPrimary = view == null || !builtIn || !view.active();
            int actionW = actionWidth(row);
            int deleteW = deleteWidth();
            int actionX = x + w - (hasPrimary ? actionW : 0) - (hasDelete ? deleteW + gap : 0);
            String actionKey = view == null ? "gui.keybindoverview.coexistence_mark"
                    : view.active() ? "gui.keybindoverview.coexistence_disable"
                    : "gui.keybindoverview.coexistence_restore";
            if (hasPrimary) {
                trackRowWidget(addRenderableWidget(Ui.button(font, ModLanguage.text(actionKey), actionTooltip(row),
                        actionX, y + 18, actionW, Ui.BTN_H, b -> onPrimary(row))));
            }
            if (hasDelete) {
                trackRowWidget(addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.preset_delete"),
                        "gui.keybindoverview.tooltip.coexistence_delete", x + w - deleteW, y + 18,
                        deleteW, Ui.BTN_H, b -> onDelete(row))));
            }
        }
    }

    private Button trackRowWidget(Button b) {
        rowButtons.add(b);
        return b;
    }

    private int actionWidth(RowModel row) {
        CoexistenceRules.RuleView view = row.view();
        String key = view == null ? "gui.keybindoverview.coexistence_mark"
                : view.active() ? "gui.keybindoverview.coexistence_disable" : "gui.keybindoverview.coexistence_restore";
        return Ui.measuredWidth(font, ModLanguage.text(key));
    }

    private int deleteWidth() {
        return Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.preset_delete"));
    }

    private String actionTooltip(RowModel row) {
        if (row.view() == null) return "gui.keybindoverview.tooltip.coexistence_mark";
        return row.view().active() ? "gui.keybindoverview.tooltip.coexistence_disable"
                : "gui.keybindoverview.tooltip.coexistence_restore";
    }

    private Component toggleLabel() {
        return Component.literal(Ui.toggle(CoexistenceStore.isEnabled())
                + ModLanguage.get("gui.keybindoverview.smart_filter"));
    }

    private void applyFilter() {
        rows.clear();
        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(java.util.Locale.ROOT);
        for (RowModel r : allRows) {
            if (q.isEmpty()) { rows.add(r); continue; }
            String hay = (r.firstName() + " " + r.secondName() + " " + r.firstMod() + " " + r.secondMod()
                    + " " + r.pair().firstId() + " " + r.pair().secondId() + " " + r.firstKeys() + " " + r.secondKeys()).toLowerCase(java.util.Locale.ROOT);
            if (hay.contains(q)) rows.add(r);
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visibleRows)));
    }

    private void rebuildRows() {
        allRows.clear();
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, String> mods = new LinkedHashMap<>();
        Map<String, String> keyTexts = new LinkedHashMap<>();
        Map<String, String> signatures = new LinkedHashMap<>();
        List<CoexistenceFilter.Binding> bindings = new ArrayList<>();
        for (KeybindGroups.Group group : parent.currentGroups()) {
            for (KeybindGroups.BindEntry entry : group.entries()) {
                names.put(entry.ruleId(), entry.display());
                mods.put(entry.ruleId(), group.displayName());
                keyTexts.put(entry.ruleId(), entry.keyText());
                String signature = entry.unbound() ? "" : KeybindGroups.comboSignature(entry.saveKey(), entry.extraKeys());
                signatures.put(entry.ruleId(), signature);
                bindings.add(new CoexistenceFilter.Binding(entry.ruleId(), group.groupKey(),
                        entry.keySet(), signature, entry.source() != null, entry.modifierAware(),
                        entry.functionModId() != null ? entry.functionModId() : group.groupKey()));
            }
        }
        Map<String, CoexistencePair> pairs = new LinkedHashMap<>();
        pairLevels.clear();
        for (CoexistenceFilter.Relationship relation : CoexistenceFilter.relationships(bindings)) {
            pairs.put(relation.pair().key(), relation.pair());
            String prevTag = pairLevels.get(relation.pair().key());
            String tag = relation.level().name();
            if (prevTag == null || levelRank(tag) > levelRank(prevTag)) pairLevels.put(relation.pair().key(), tag);
        }
        for (CoexistenceRules.RuleView view : CoexistenceStore.allRules()) {
            pairs.putIfAbsent(view.pair().key(), view.pair());
        }
        for (CoexistencePair pair : pairs.values().stream().sorted().toList()) {
            if (focusRuleId != null && !pair.contains(focusRuleId)) continue;
            String signature = signatures.getOrDefault(pair.firstId(), signatures.getOrDefault(pair.secondId(), ""));
            allRows.add(new RowModel(pair,
                    names.getOrDefault(pair.firstId(), ModLanguage.get("gui.keybindoverview.coexistence_missing_endpoint")),
                    names.getOrDefault(pair.secondId(), ModLanguage.get("gui.keybindoverview.coexistence_missing_endpoint")),
                    mods.getOrDefault(pair.firstId(), ModLanguage.get("gui.keybindoverview.coexistence_unknown_mod")),
                    mods.getOrDefault(pair.secondId(), ModLanguage.get("gui.keybindoverview.coexistence_unknown_mod")),
                    keyTexts.getOrDefault(pair.firstId(), ""), keyTexts.getOrDefault(pair.secondId(), ""),
                    signature, CoexistenceStore.find(pair)));
        }
        allRows.sort(Comparator.comparing(RowModel::pair));
        applyFilter();
    }

    private void onQuickAddGroup() {
        minecraft.setScreen(CatalogGroupScreen.quickAdd(this, parent, focusRuleId, () -> {
            refreshCatalogs();
            refreshWidgets();
        }));
    }

    private void onPrimary(RowModel row) {
        CoexistenceRules.State beforeRules = CoexistenceStore.snapshotState();
        boolean ok;
        if (row.view() == null) ok = CoexistenceStore.mark(row.pair().firstId(), row.pair().secondId());
        else if (row.view().active()) ok = CoexistenceStore.disable(row.pair());
        else ok = CoexistenceStore.restore(row.pair());
        if (!ok) {
            sayError();
            return;
        }
        KeybindOverviewScreen.recordCoexistenceUndo(beforeRules);
        parent.refreshCoexistence();
        say(ModLanguage.get(row.view() == null ? "gui.keybindoverview.coexistence_marked"
                : row.view().active() ? "gui.keybindoverview.coexistence_disabled"
                : "gui.keybindoverview.coexistence_restored"), Ui.OK);
        refreshWidgets();
    }

    private void onDelete(RowModel row) {
        this.minecraft.setScreen(new ConfirmScreen(this,
                ModLanguage.text("gui.keybindoverview.confirm_title"),
                ModLanguage.text("gui.keybindoverview.coexistence_confirm_delete"),
                ModLanguage.text("gui.keybindoverview.confirm_action_delete"),
                ModLanguage.text("gui.keybindoverview.cancel"), () -> {
            CoexistenceRules.State beforeRulesDelete = CoexistenceStore.snapshotState();
            this.minecraft.setScreen(this);
            if (CoexistenceStore.deleteRule(row.pair())) {
                KeybindOverviewScreen.recordCoexistenceUndo(beforeRulesDelete);
                parent.refreshCoexistence();
                say(ModLanguage.get("gui.keybindoverview.coexistence_deleted"), Ui.OK);
            } else sayError();
            refreshWidgets();
        }, true));
    }

    private void onReset() {
        this.minecraft.setScreen(new ConfirmScreen(this,
                ModLanguage.text("gui.keybindoverview.confirm_title"),
                ModLanguage.text("gui.keybindoverview.coexistence_confirm_reset"),
                ModLanguage.text("gui.keybindoverview.coexistence_reset"),
                ModLanguage.text("gui.keybindoverview.cancel"), () -> {
            CoexistenceRules.State beforeRulesDelete = CoexistenceStore.snapshotState();
            this.minecraft.setScreen(this);
            if (CoexistenceStore.resetRules()) {
                KeybindOverviewScreen.recordCoexistenceUndo(beforeRulesDelete);
                parent.refreshCoexistence();
                say(ModLanguage.get("gui.keybindoverview.coexistence_reset_done"), Ui.OK);
            } else sayError();
            refreshWidgets();
        }, true));
    }

    private void onExport() {
        var exported = CoexistenceStore.exportFile();
        if (exported == null) sayError();
        else say(ModLanguage.get("gui.keybindoverview.coexistence_exported", exported.getFileName().toString()), Ui.OK);
    }

    private void onImport() {
        List<java.nio.file.Path> candidates = CoexistenceStore.importCandidates();
        if (candidates.isEmpty()) {
            say(ModLanguage.get("gui.keybindoverview.coexistence_import_none"), Ui.FAIL);
            return;
        }
        java.nio.file.Path source = candidates.get(0);
        this.minecraft.setScreen(new ConfirmScreen(this,
                ModLanguage.text("gui.keybindoverview.confirm_title"),
                ModLanguage.text("gui.keybindoverview.coexistence_confirm_import",
                        source.getFileName().toString()),
                ModLanguage.text("gui.keybindoverview.confirm_action_import"),
                ModLanguage.text("gui.keybindoverview.cancel"), () -> {
            CoexistenceRules.State beforeRulesDelete = CoexistenceStore.snapshotState();
            this.minecraft.setScreen(this);
            if (CoexistenceStore.importFile(source)) {
                KeybindOverviewScreen.recordCoexistenceUndo(beforeRulesDelete);
                parent.refreshCoexistence();
                say(ModLanguage.get("gui.keybindoverview.coexistence_imported"), Ui.OK);
            } else sayError();
            refreshWidgets();
        }, true));
    }

    private void sayError() {
        String code = CoexistenceStore.lastError();
        if (code == null || !List.of("parse", "type", "version", "io", "missing").contains(code)) code = "io";
        say(ModLanguage.get("gui.keybindoverview.coexistence_error." + code), Ui.FAIL);
    }

    private void say(String text, int color) {
        message = text;
        messageColor = color;
        messageStartMs = Util.getMillis();
        messageUntil = messageStartMs + 4500;
        parent.showMessage(text, color);
    }

    private void refreshWidgets() {
        clearWidgets();
        init();
    }

    /** Updates only visible row buttons on scroll without re-initializing header controls. */
    private void rebuildRowWidgets() {
        for (Button b : new ArrayList<>(rowButtons)) removeWidget(b);
        rowButtons.clear();
        String fallback = CoexistenceStore.consumeFallbackNotice();
        if (fallback != null) {
            say(ModLanguage.get("gui.keybindoverview.coexistence_fallback_notice"), Ui.FAIL);
        }
        addRowWidgets();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int x = Math.max(0, Ui.wideX(this.width) - Ui.S8);
        Ui.panel(g, x, Ui.S4, Math.min(this.width - x, Ui.wideW(this.width) + 2 * Ui.S8),
                this.height - 2 * Ui.S4, transition.visibility());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (transition.tick() || !transition.inputReady()) return true;
        int old = scroll;
        scroll += scrollY > 0 ? -1 : 1;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visibleRows)));
        if (old != scroll) rebuildRowWidgets();
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (transition.tick() || !transition.inputReady()) return true;
        return super.mouseClicked(event, doubled);
    }

    @Override
    public void onClose() {
        if (transition.closing()) return;
        transition.startClose(() -> {
            if (this.minecraft != null && this.minecraft.screen == this) this.minecraft.setScreen(parent);
        });
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (transition.tick()) return;
        super.render(g, mouseX, mouseY, delta);
        int w = Ui.wideW(this.width);
        int x = Ui.wideX(this.width);
        g.drawCenteredString(this.font, this.title, this.width / 2, Ui.S12,
                Anim.alpha(Ui.TEXT, transition.visibility()));
        Ui.accentRule(g, this.width / 2, Ui.S12 + this.font.lineHeight + 2,
                Anim.alpha(Ui.ACCENT, transition.visibility()));
        g.drawString(this.font, ModLanguage.get("gui.keybindoverview.coexistence_list", rows.size()),
                x, listTop - 13, Ui.TEXT_DIM, false);
        Ui.divider(g, x, listTop - 3, w, transition.visibility());
        if (rows.isEmpty()) {
            g.drawString(this.font, ModLanguage.get("gui.keybindoverview.coexistence_empty"),
                    x, listTop + 4, Ui.TEXT_FAINT, false);
        }
        for (int i = scroll; i < Math.min(rows.size(), scroll + visibleRows); i++) {
            RowModel row = rows.get(i);
            int y = listTop + (i - scroll) * ROW_H;
            boolean builtIn = row.view() != null && row.view().origin() == CoexistenceRules.Origin.BUILT_IN;
            boolean hasDelete = row.view() != null && (!builtIn || row.view().active());
            boolean hasPrimary = row.view() == null || !builtIn || !row.view().active();
            int reserved = (hasPrimary ? actionWidth(row) : 0) + (hasDelete ? deleteWidth() + Ui.S4 : 0);
            int textW = Math.max(60, w - reserved - Ui.S12);
            int colW = Math.max(30, (textW - 28) / 2);
            if (i % 2 == 0) g.fill(x - 2, y, x + w, y + ROW_H - 2, 0x18FFFFFF);
            renderEndpoint(g, row, true, x, y + 2, colW, mouseX, mouseY);
            renderEndpoint(g, row, false, x + colW + 28, y + 2, colW, mouseX, mouseY);
            g.drawCenteredString(this.font, " vs ", x + colW + 14, y + 16, Ui.TEXT_DIM);
            String origin = row.view() == null
                    ? ModLanguage.get("gui.keybindoverview.coexistence_status_unconfirmed")
                    : ModLanguage.get(builtIn ? "gui.keybindoverview.coexistence_origin_builtin"
                    : "gui.keybindoverview.coexistence_origin_user");
            String enabled = row.view() == null ? "" : " · " + ModLanguage.get(row.view().active()
                    ? "gui.keybindoverview.coexistence_state_enabled"
                    : "gui.keybindoverview.coexistence_state_disabled");
            String levelTag = pairLevels.getOrDefault(row.pair().key(), "");
            String levelPart = levelTag.isEmpty() ? "" : " \u00b7 " + ModLanguage.get(CoexistenceRules.levelLabelKey(levelTag));
            String fullLine2 = origin + levelPart + enabled;
            g.drawString(this.font, KeybindOverviewScreen.clip(this.font, fullLine2, textW),
                    x, y + 49, row.view() != null && row.view().active() ? Ui.OK : Ui.TEXT_DIM, false);
            if (this.font.width(fullLine2) > textW && mouseX >= x && mouseX < x + textW
                    && mouseY >= y + 47 && mouseY < y + ROW_H - 2) {
                g.setComponentTooltipForNextFrame(this.font,
                        List.of(Component.literal(fullLine2)), mouseX, mouseY);
            }
        }
        if (rows.size() > visibleRows) {
            int trackH = visibleRows * ROW_H;
            int thumbH = Math.max(16, trackH * visibleRows / rows.size());
            int thumbY = listTop + (trackH - thumbH) * scroll / Math.max(1, rows.size() - visibleRows);
            g.fill(x + w - 4, listTop, x + w - 1, listTop + trackH, 0x44000000);
            g.fill(x + w - 4, thumbY, x + w - 1, thumbY + thumbH, Ui.ACCENT);
        }
        if (message != null && Util.getMillis() < messageUntil) {
            Ui.pill(g, this.font, this.width / 2, this.height - Ui.S16 - this.font.lineHeight - Ui.S4 - Ui.S8,
                    KeybindOverviewScreen.clip(this.font, message, w - Ui.S16), messageColor,
                    Anim.window(Util.getMillis(), messageStartMs, messageUntil, 100L, 180L));
        } else {
            g.drawCenteredString(this.font, ModLanguage.get("gui.keybindoverview.coexistence_footer"),
                    this.width / 2, this.height - Ui.S16, Ui.TEXT_DIM);
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) g.fill(0, 0, this.width, this.height, overlay);
    }
    private void renderEndpoint(GuiGraphics g, RowModel row, boolean first, int x, int y, int width,
                                int mouseX, int mouseY) {
        String mod = first ? row.firstMod() : row.secondMod();
        String name = first ? row.firstName() : row.secondName();
        String keys = first ? row.firstKeys() : row.secondKeys();
        String id = first ? row.pair().firstId() : row.pair().secondId();
        boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + 36;
        IndexMarquee.Clock modClock = modMarqueeClocks.computeIfAbsent(
                row.pair().key() + (first ? ":first-mod" : ":second-mod"), k -> new IndexMarquee.Clock());
        IndexMarquee.draw(g, this.font, mod, x, y, width, Ui.TEXT_DIM, false,
                Util.getMillis(), hovered, modClock);
        String action = name + (keys.isEmpty() ? "" : " · " + keys);
        g.drawString(this.font, KeybindOverviewScreen.clip(this.font, action, width),
                x, y + 13, Ui.TEXT, false);
        g.drawString(this.font, KeybindOverviewScreen.clip(this.font, id, width),
                x, y + 26, Ui.TEXT_FAINT, false);
        if (mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + 36) {
            List<Component> tooltip = new ArrayList<>();
            for (String line : row.fullEndpoint(first).split("\n")) tooltip.add(Component.literal(line));
            if (row.view() != null && row.view().builtIn() != null) {
                tooltip.add(ModLanguage.text(row.view().builtIn().reasonKey()));
                tooltip.add(ModLanguage.text(row.view().builtIn().contextKey()));
            }
            g.setComponentTooltipForNextFrame(this.font, tooltip, mouseX, mouseY);
        }
    }

    private static int levelRank(String tag) {
        return switch (tag) {
            case "HARD" -> 3;
            case "POTENTIAL" -> 2;
            case "SOFT" -> 1;
            default -> 0;
        };
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (transition.closing() || !transition.inputReady()) return true;
        if (event.key() == GLFW.GLFW_KEY_Z && (event.modifiers() & 2) != 0 && !(searchBox != null && searchBox.isFocused())) {
            parent.performUndo();
            refreshCatalogs();
            refreshWidgets();
            return true;
        }
        return super.keyPressed(event);
    }

    Screen kbo$parent() { return parent; }

    void refreshCatalogs() {
        parent.refreshCoexistence();
        rebuildRows();
    }

}

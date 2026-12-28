package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pair-level marking, restore, import/export and reset. Also reachable with filtering off. */
public class CoexistenceScreen extends Screen {
    private static final int ROW_H = 34;

    private final KeybindOverviewScreen parent;
    private final String focusRuleId;
    private final Anim.Transition transition = new Anim.Transition(220, 110);
    private final List<RowModel> rows = new ArrayList<>();
    private int scroll;
    private int visibleRows;
    private int listTop;
    private String message;
    private int messageColor;
    private long messageUntil;
    private long messageStartMs;

    private record RowModel(CoexistencePair pair, String firstName, String secondName,
                            String signature, CoexistenceRules.RuleView view) {}

    public CoexistenceScreen(KeybindOverviewScreen parent, String focusRuleId) {
        super(Component.translatable("gui.keybindoverview.coexistence_title"));
        this.parent = parent;
        this.focusRuleId = focusRuleId;
    }

    @Override
    protected void init() {
        rebuildRows();
        int w = Ui.wideW(this.width);
        int x = Ui.wideX(this.width);
        Button toggle = Button.builder(toggleLabel(), b -> {
            if (CoexistenceStore.setEnabled(!CoexistenceStore.isEnabled())) {
                parent.refreshCoexistence();
                b.setMessage(toggleLabel());
            } else {
                sayError();
            }
        }).bounds(x, 28, w, Ui.BTN_H).build();
        toggle.setTooltip(Tooltip.create(Component.translatable("gui.keybindoverview.smart_filter_desc")));
        addRenderableWidget(toggle);

        int gap = Ui.S4;
        int bw = Math.max(28, (w - 3 * gap) / 4);
        addRenderableWidget(Button.builder(Component.translatable("gui.keybindoverview.import_btn"),
                b -> onImport()).bounds(x, 52, bw, Ui.BTN_H).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.keybindoverview.export_short"),
                b -> onExport()).bounds(x + bw + gap, 52, bw, Ui.BTN_H).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.keybindoverview.coexistence_reset"),
                b -> onReset()).bounds(x + 2 * (bw + gap), 52, bw, Ui.BTN_H).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.keybindoverview.back"),
                b -> onClose()).bounds(x + 3 * (bw + gap), 52, bw, Ui.BTN_H).build());

        listTop = 96;
        visibleRows = Math.max(1, (this.height - listTop - 28) / ROW_H);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visibleRows)));
        int actionW = Math.max(48, Math.min(64, w / 7));
        int deleteW = Math.max(42, Math.min(56, w / 8));
        for (int i = scroll; i < Math.min(rows.size(), scroll + visibleRows); i++) {
            RowModel row = rows.get(i);
            int y = listTop + (i - scroll) * ROW_H + 3;
            CoexistenceRules.RuleView view = row.view();
            boolean hasDelete = view != null && view.deletable();
            int actionX = x + w - actionW - (hasDelete ? deleteW + gap : 0);
            String actionKey = view == null ? "gui.keybindoverview.coexistence_mark"
                    : view.active() ? "gui.keybindoverview.coexistence_disable"
                    : "gui.keybindoverview.coexistence_restore";
            addRenderableWidget(Button.builder(Component.translatable(actionKey), b -> onPrimary(row))
                    .bounds(actionX, y, actionW, Ui.BTN_H).build());
            if (hasDelete) {
                addRenderableWidget(Button.builder(Component.translatable("gui.keybindoverview.preset_delete"),
                        b -> onDelete(row)).bounds(x + w - deleteW, y, deleteW, Ui.BTN_H).build());
            }
        }
    }

    private Component toggleLabel() {
        return Component.literal(Ui.toggle(CoexistenceStore.isEnabled())
                + I18n.get("gui.keybindoverview.smart_filter"));
    }

    private void rebuildRows() {
        rows.clear();
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, String> signatures = new LinkedHashMap<>();
        List<CoexistenceFilter.Binding> bindings = new ArrayList<>();
        for (KeybindGroups.Group group : parent.currentGroups()) {
            for (KeybindGroups.BindEntry entry : group.entries()) {
                names.put(entry.ruleId(), entry.display());
                String signature = entry.unbound() ? "" : KeybindGroups.comboSignature(entry.saveKey(), entry.extraKeys());
                signatures.put(entry.ruleId(), signature);
                bindings.add(new CoexistenceFilter.Binding(entry.ruleId(), group.groupKey(),
                        entry.keySet(), signature, entry.source() != null));
            }
        }
        Map<String, CoexistencePair> pairs = new LinkedHashMap<>();
        for (CoexistenceFilter.Relationship relation : CoexistenceFilter.relationships(bindings)) {
            pairs.put(relation.pair().key(), relation.pair());
        }
        for (CoexistenceRules.RuleView view : CoexistenceStore.allRules()) {
            pairs.putIfAbsent(view.pair().key(), view.pair());
        }
        for (CoexistencePair pair : pairs.values().stream().sorted().toList()) {
            if (focusRuleId != null && !pair.contains(focusRuleId)) continue;
            String signature = signatures.getOrDefault(pair.firstId(), signatures.getOrDefault(pair.secondId(), ""));
            rows.add(new RowModel(pair,
                    names.getOrDefault(pair.firstId(), pair.firstId()),
                    names.getOrDefault(pair.secondId(), pair.secondId()),
                    signature, CoexistenceStore.find(pair)));
        }
        rows.sort(Comparator.comparing(RowModel::pair));
    }

    private void onPrimary(RowModel row) {
        boolean ok;
        if (row.view() == null) ok = CoexistenceStore.mark(row.pair().firstId(), row.pair().secondId());
        else if (row.view().active()) ok = CoexistenceStore.disable(row.pair());
        else ok = CoexistenceStore.restore(row.pair());
        if (!ok) {
            sayError();
            return;
        }
        parent.refreshCoexistence();
        say(I18n.get(row.view() == null ? "gui.keybindoverview.coexistence_marked"
                : row.view().active() ? "gui.keybindoverview.coexistence_disabled"
                : "gui.keybindoverview.coexistence_restored"), Ui.OK);
        refreshWidgets();
    }

    private void onDelete(RowModel row) {
        this.minecraft.setScreen(new ConfirmScreen(this,
                Component.translatable("gui.keybindoverview.confirm_title"),
                Component.translatable("gui.keybindoverview.coexistence_confirm_delete"),
                Component.translatable("gui.keybindoverview.confirm_action_delete"),
                Component.translatable("gui.keybindoverview.cancel"), () -> {
            this.minecraft.setScreen(this);
            if (CoexistenceStore.deleteUser(row.pair())) {
                parent.refreshCoexistence();
                say(I18n.get("gui.keybindoverview.coexistence_deleted"), Ui.OK);
            } else sayError();
            refreshWidgets();
        }, true));
    }

    private void onReset() {
        this.minecraft.setScreen(new ConfirmScreen(this,
                Component.translatable("gui.keybindoverview.confirm_title"),
                Component.translatable("gui.keybindoverview.coexistence_confirm_reset"),
                Component.translatable("gui.keybindoverview.coexistence_reset"),
                Component.translatable("gui.keybindoverview.cancel"), () -> {
            this.minecraft.setScreen(this);
            if (CoexistenceStore.resetRules()) {
                parent.refreshCoexistence();
                say(I18n.get("gui.keybindoverview.coexistence_reset_done"), Ui.OK);
            } else sayError();
            refreshWidgets();
        }, true));
    }

    private void onExport() {
        var exported = CoexistenceStore.exportFile();
        if (exported == null) sayError();
        else say(I18n.get("gui.keybindoverview.coexistence_exported", exported.getFileName().toString()), Ui.OK);
    }

    private void onImport() {
        List<java.nio.file.Path> candidates = CoexistenceStore.importCandidates();
        if (candidates.isEmpty()) {
            say(I18n.get("gui.keybindoverview.coexistence_import_none"), Ui.FAIL);
            return;
        }
        java.nio.file.Path source = candidates.get(0);
        this.minecraft.setScreen(new ConfirmScreen(this,
                Component.translatable("gui.keybindoverview.confirm_title"),
                Component.translatable("gui.keybindoverview.coexistence_confirm_import",
                        source.getFileName().toString()),
                Component.translatable("gui.keybindoverview.confirm_action_import"),
                Component.translatable("gui.keybindoverview.cancel"), () -> {
            this.minecraft.setScreen(this);
            if (CoexistenceStore.importFile(source)) {
                parent.refreshCoexistence();
                say(I18n.get("gui.keybindoverview.coexistence_imported"), Ui.OK);
            } else sayError();
            refreshWidgets();
        }, true));
    }

    private void sayError() {
        String code = CoexistenceStore.lastError();
        if (code == null || !List.of("parse", "type", "version", "io", "missing").contains(code)) code = "io";
        say(I18n.get("gui.keybindoverview.coexistence_error." + code), Ui.FAIL);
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
        if (old != scroll) refreshWidgets();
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
        g.drawString(this.font, I18n.get("gui.keybindoverview.coexistence_list", rows.size()),
                x, 80, Ui.TEXT_DIM, false);
        if (rows.isEmpty()) {
            g.drawString(this.font, I18n.get("gui.keybindoverview.coexistence_empty"),
                    x, listTop, Ui.TEXT_FAINT, false);
        }
        int actionW = Math.max(48, Math.min(64, w / 7));
        int deleteW = Math.max(42, Math.min(56, w / 8));
        for (int i = scroll; i < Math.min(rows.size(), scroll + visibleRows); i++) {
            RowModel row = rows.get(i);
            int y = listTop + (i - scroll) * ROW_H;
            boolean hasDelete = row.view() != null && row.view().deletable();
            int textW = Math.max(30, w - actionW - (hasDelete ? deleteW + Ui.S4 : 0) - Ui.S12);
            if (i % 2 == 0) g.fill(x - 2, y, x + w, y + ROW_H - 2, 0x18FFFFFF);
            String names = row.firstName() + "  ↔  " + row.secondName();
            g.drawString(this.font, KeybindOverviewScreen.clip(this.font, names, textW),
                    x, y + 3, Ui.TEXT, false);
            String status = switch (row.view() == null ? 0 : row.view().active() ? 1 : 2) {
                case 0 -> I18n.get("gui.keybindoverview.coexistence_status_unconfirmed");
                case 1 -> I18n.get(row.view().origin() == CoexistenceRules.Origin.BUILT_IN
                        ? "gui.keybindoverview.coexistence_status_builtin"
                        : "gui.keybindoverview.coexistence_status_user");
                default -> I18n.get("gui.keybindoverview.coexistence_status_disabled");
            };
            String detail = row.view() != null && row.view().builtIn() != null
                    ? I18n.get(row.view().builtIn().reasonKey()) : row.signature();
            String line = status + (detail.isBlank() ? "" : " · " + detail);
            g.drawString(this.font, KeybindOverviewScreen.clip(this.font, line, textW),
                    x, y + 17, row.view() != null && row.view().active() ? Ui.OK : Ui.TEXT_DIM, false);
        }
        if (message != null && Util.getMillis() < messageUntil) {
            Ui.pill(g, this.font, this.width / 2, this.height - Ui.S12 - (this.font.lineHeight + Ui.S4),
                    KeybindOverviewScreen.clip(this.font, message, this.width - 4 * Ui.S16), messageColor,
                    Anim.window(Util.getMillis(), messageStartMs, messageUntil, 100L, 180L));
        } else {
            g.drawCenteredString(this.font, I18n.get("gui.keybindoverview.coexistence_footer"),
                    this.width / 2, this.height - Ui.S16, Ui.TEXT_DIM);
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) g.fill(0, 0, this.width, this.height, overlay);
    }
}

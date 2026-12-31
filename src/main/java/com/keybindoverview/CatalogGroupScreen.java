package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Unified dual-pane coexistence group builder.
 *
 * <p>Pick functions on the left (1-click toggle, full SearchUtil pinyin/key/comment search,
 * plus All / Conflicts / Same-key filters) and review the group on the right (auto-named if
 * left blank, live conflict-reduction preview, 1-click remove). Supports both direct quick-save
 * into the enabled personal quick catalog and classic callback mode for CatalogEditScreen.
 */
public final class CatalogGroupScreen extends Screen {
    private static final int LEFT_ROW_H = 26;
    private static final int RIGHT_ROW_H = 24;

    private final Screen parent;
    private final Consumer<CoexistenceCatalogs.Group> onSave;
    private final KeybindOverviewScreen quickUndoOwner;
    private final Runnable onQuickSaved;
    private final boolean quickMode;
    private final String id;
    private final String initialRuleId;
    private final boolean editingExistingGroup;
    private final Anim.Transition transition = new Anim.Transition(180, 100);

    private final LinkedHashMap<String, CoexistenceCatalogs.FunctionRef> selectedMap = new LinkedHashMap<>();
    private final List<Choice> allChoices = new ArrayList<>();
    private final Map<String, Choice> choiceByRefKey = new HashMap<>();
    private List<Choice> filteredChoices = List.of();
    private final List<ButtonFlow.Rect> leftRowRects = new ArrayList<>();
    private final List<ButtonFlow.Rect> rightRowRects = new ArrayList<>();
    private final List<ButtonFlow.Rect> rightRemoveRects = new ArrayList<>();
    private final List<CoexistenceCatalogs.FunctionRef> rightRenderedRefs = new ArrayList<>();

    private EditBox nameBox;
    private EditBox descriptionBox;
    private EditBox searchBox;
    private Button filterAllBtn;
    private Button filterConflictBtn;
    private Button filterSameKeyBtn;
    private Button saveBtn;

    private String nameValue;
    private String descriptionValue;
    private String searchValue = "";
    /** 0 = all, 1 = conflicts only, 2 = same key as selected. */
    private int filterMode = 0;
    private int leftScroll = 0;
    private int rightScroll = 0;
    private boolean initializedFocus = false;

    private int leftX, leftY, leftW, leftH;
    private int rightX, rightY, rightW, rightH;
    private String error = null;

    private record Choice(CoexistenceCatalogs.FunctionRef ref, KeybindGroups.Group group,
                          KeybindGroups.BindEntry entry, int modColor, Set<String> keys) {
        String key() { return ref.key(); }
        boolean conflicting() {
            return entry.conflict() == KeybindGroups.ConflictLevel.HARD
                    || entry.conflict() == KeybindGroups.ConflictLevel.POTENTIAL;
        }
    }

    /** Callback constructor used by CatalogEditScreen. */
    public CatalogGroupScreen(Screen parent, CoexistenceCatalogs.Group group,
                              Consumer<CoexistenceCatalogs.Group> onSave) {
        this(parent, group, onSave, null);
    }

    public CatalogGroupScreen(Screen parent, CoexistenceCatalogs.Group group,
                              Consumer<CoexistenceCatalogs.Group> onSave, String initialRuleId) {
        super(ModLanguage.text(group == null ? "gui.keybindoverview.catalog_group_add"
                : "gui.keybindoverview.catalog_group_edit"));
        this.parent = Ui.collapseParent(parent, getClass());
        this.onSave = onSave;
        this.quickUndoOwner = null;
        this.onQuickSaved = null;
        this.quickMode = false;
        this.initialRuleId = initialRuleId;
        this.editingExistingGroup = group != null;
        this.id = group == null ? "group-" + Long.toString(System.currentTimeMillis(), 36) : group.id();
        this.nameValue = group == null ? "" : group.name();
        this.descriptionValue = group == null ? "" : group.description();
        if (group != null) {
            for (CoexistenceCatalogs.FunctionRef ref : group.functions()) {
                selectedMap.put(ref.key(), ref);
            }
        }
    }

    /** Quick-add constructor: saves straight to the enabled personal catalog with undo support. */
    public static CatalogGroupScreen quickAdd(Screen parent, KeybindOverviewScreen undoOwner,
                                              String initialRuleId, Runnable onSaved) {
        return new CatalogGroupScreen(parent, undoOwner, initialRuleId, onSaved);
    }

    private CatalogGroupScreen(Screen parent, KeybindOverviewScreen undoOwner,
                               String initialRuleId, Runnable onSaved) {
        super(ModLanguage.text("gui.keybindoverview.quick_group_title"));
        this.parent = Ui.collapseParent(parent, getClass());
        this.onSave = null;
        this.quickUndoOwner = undoOwner;
        this.onQuickSaved = onSaved;
        this.quickMode = true;
        this.initialRuleId = initialRuleId;
        this.editingExistingGroup = false;
        this.id = "group-" + Long.toString(System.currentTimeMillis(), 36);
        this.nameValue = "";
        this.descriptionValue = "";
        this.filterMode = (initialRuleId != null && !initialRuleId.isBlank()) ? 2 : 1;
    }

    @Override
    protected void init() {
        loadChoices();
        if (!initializedFocus) {
            initializedFocus = true;
            if (!editingExistingGroup && initialRuleId != null && !initialRuleId.isBlank()) {
                for (Choice c : allChoices) {
                    if (initialRuleId.equals(c.entry().ruleId())) {
                        selectedMap.put(c.key(), c.ref());
                        break;
                    }
                }
                if (selectedMap.isEmpty()) filterMode = 1;
            }
            // If no conflicts exist, fall back cleanly to "All" so the list isn't empty on open.
            if (filterMode == 1 && allChoices.stream().noneMatch(Choice::conflicting)) {
                filterMode = 0;
            }
            if (filterMode == 2 && selectedMap.isEmpty()) {
                filterMode = allChoices.stream().anyMatch(Choice::conflicting) ? 1 : 0;
            }
        }

        int x = Ui.wideX(width);
        int w = Ui.wideW(width);
        boolean stackedTop = w < 440;
        int topY = 28;
        int nameW = stackedTop ? w : (w - Ui.S8) * 55 / 100;
        int descX = stackedTop ? x : x + nameW + Ui.S8;
        int descY = stackedTop ? topY + Ui.BTN_H + Ui.S4 + 10 : topY;
        int descW = stackedTop ? w : w - nameW - Ui.S8;

        nameBox = new EditBox(font, x, topY + 10, nameW, Ui.BTN_H, Component.empty());
        nameBox.setMaxLength(120);
        nameBox.setValue(nameValue);
        nameBox.setResponder(v -> {
            nameValue = v;
            error = null;
        });
        Ui.tooltip(nameBox, "gui.keybindoverview.tooltip.catalog_group_name");
        addRenderableWidget(nameBox);
        updateNameHint();

        descriptionBox = new EditBox(font, descX, descY + 10, descW, Ui.BTN_H, Component.empty());
        descriptionBox.setMaxLength(256);
        descriptionBox.setValue(descriptionValue);
        descriptionBox.setHint(ModLanguage.text("gui.keybindoverview.quick_group_note_hint"));
        descriptionBox.setResponder(v -> descriptionValue = v);
        Ui.tooltip(descriptionBox, "gui.keybindoverview.tooltip.catalog_group_description");
        addRenderableWidget(descriptionBox);

        int afterTopY = descY + 10 + Ui.BTN_H + Ui.S8;
        int bottomBarY = height - Ui.BTN_H - Ui.S8;

        // Dual pane on wide screens, stacked vertically on compact windows.
        boolean dualPane = w >= 460;
        if (dualPane) {
            leftW = (w - Ui.S8) * 59 / 100;
            rightW = w - leftW - Ui.S8;
            leftX = x;
            rightX = x + leftW + Ui.S8;
        } else {
            leftX = x;
            rightX = x;
            leftW = w;
            rightW = w;
        }

        // Filter bar above left pane
        Component allLabel = filterChipLabel(0, "gui.keybindoverview.filter_all");
        Component conflictLabel = filterChipLabel(1, "gui.keybindoverview.filter_conflicts");
        Component sameKeyLabel = filterChipLabel(2, "gui.keybindoverview.quick_filter_same_key");
        int wAll = Math.max(40, font.width(allLabel) + Ui.S12);
        int wConf = Math.max(48, font.width(conflictLabel) + Ui.S12);
        int wSame = Math.max(48, font.width(sameKeyLabel) + Ui.S12);
        ButtonFlow.Result filterFlow = ButtonFlow.flow(List.of(wAll, wConf, wSame),
                leftX, afterTopY, leftW, Ui.S4, Ui.BTN_H);
        filterAllBtn = addRenderableWidget(Ui.button(font, allLabel,
                "gui.keybindoverview.tooltip.quick_filter_all",
                filterFlow.rects().get(0).x(), filterFlow.rects().get(0).y(),
                filterFlow.rects().get(0).width(), Ui.BTN_H, b -> setFilterMode(0)));
        filterConflictBtn = addRenderableWidget(Ui.button(font, conflictLabel,
                "gui.keybindoverview.tooltip.quick_filter_conflicts",
                filterFlow.rects().get(1).x(), filterFlow.rects().get(1).y(),
                filterFlow.rects().get(1).width(), Ui.BTN_H, b -> setFilterMode(1)));
        filterSameKeyBtn = addRenderableWidget(Ui.button(font, sameKeyLabel,
                "gui.keybindoverview.tooltip.quick_filter_same_key",
                filterFlow.rects().get(2).x(), filterFlow.rects().get(2).y(),
                filterFlow.rects().get(2).width(), Ui.BTN_H, b -> setFilterMode(2)));

        int searchY = filterFlow.bottom() + Ui.S4;
        searchBox = new EditBox(font, leftX, searchY, leftW, Ui.BTN_H, Component.empty());
        searchBox.setMaxLength(128);
        searchBox.setValue(searchValue);
        searchBox.setHint(ModLanguage.text("gui.keybindoverview.catalog_function_search_hint"));
        searchBox.setResponder(v -> {
            searchValue = v;
            applyFilter();
        });
        Ui.tooltip(searchBox, "gui.keybindoverview.tooltip.catalog_function_search");
        addRenderableWidget(searchBox);

        int paneTop = searchY + Ui.BTN_H + Ui.S4;
        int paneBottom = Math.max(paneTop + 36, bottomBarY - Ui.S8);
        if (dualPane) {
            leftY = paneTop;
            leftH = paneBottom - paneTop;
            rightY = afterTopY + 14;
            rightH = paneBottom - rightY;
        } else {
            int totalH = Math.max(64, paneBottom - paneTop);
            leftY = paneTop;
            leftH = Math.max(36, totalH * 58 / 100);
            rightY = leftY + leftH + 18;
            rightH = Math.max(32, paneBottom - rightY);
        }

        // Bottom actions
        String saveKey = quickMode ? "gui.keybindoverview.quick_group_save" : "gui.keybindoverview.save";
        List<Component> btnLabels = List.of(
                ModLanguage.text(saveKey),
                ModLanguage.text("gui.keybindoverview.quick_group_clear"),
                ModLanguage.text("gui.keybindoverview.cancel"));
        ButtonFlow.Result actions = ButtonFlow.flow(
                btnLabels.stream().map(c -> Ui.measuredWidth(font, c)).toList(),
                x, bottomBarY, w, Ui.S4, Ui.BTN_H);
        saveBtn = addRenderableWidget(Ui.button(font, btnLabels.get(0),
                quickMode ? "gui.keybindoverview.tooltip.quick_group_save" : "gui.keybindoverview.tooltip.save",
                actions.rects().get(0).x(), actions.rects().get(0).y(),
                actions.rects().get(0).width(), Ui.BTN_H, b -> save()));
        addRenderableWidget(Ui.button(font, btnLabels.get(1),
                "gui.keybindoverview.tooltip.quick_group_clear",
                actions.rects().get(1).x(), actions.rects().get(1).y(),
                actions.rects().get(1).width(), Ui.BTN_H, b -> {
            selectedMap.clear();
            error = null;
            updateNameHint();
            updateSaveButton();
            applyFilter();
        }));
        addRenderableWidget(Ui.button(font, btnLabels.get(2),
                "gui.keybindoverview.tooltip.cancel",
                actions.rects().get(2).x(), actions.rects().get(2).y(),
                actions.rects().get(2).width(), Ui.BTN_H, b -> onClose()));

        applyFilter();
        updateSaveButton();
    }

    private void loadChoices() {
        allChoices.clear();
        choiceByRefKey.clear();
        List<KeybindGroups.Group> groups = KeybindGroups.collect(minecraft);
        KeybindColors.assignGroupColors(groups.stream().map(KeybindGroups.Group::groupKey).toList());
        for (int i = 0; i < groups.size(); i++) {
            KeybindGroups.Group g = groups.get(i);
            int color = KeybindColors.colorFor(g.groupKey(), i);
            for (KeybindGroups.BindEntry e : g.entries()) {
                var ref = new CoexistenceCatalogs.FunctionRef(e.functionModId(), e.ruleId());
                Choice choice = new Choice(ref, g, e, color, new HashSet<>(e.keySet()));
                allChoices.add(choice);
                choiceByRefKey.putIfAbsent(choice.key(), choice);
            }
        }
    }

    private void setFilterMode(int mode) {
        filterMode = mode;
        leftScroll = 0;
        if (filterAllBtn != null) filterAllBtn.setMessage(filterChipLabel(0, "gui.keybindoverview.filter_all"));
        if (filterConflictBtn != null) filterConflictBtn.setMessage(filterChipLabel(1, "gui.keybindoverview.filter_conflicts"));
        if (filterSameKeyBtn != null) filterSameKeyBtn.setMessage(filterChipLabel(2, "gui.keybindoverview.quick_filter_same_key"));
        applyFilter();
    }

    private Component filterChipLabel(int mode, String key) {
        return Component.literal(Ui.toggle(filterMode == mode) + ModLanguage.get(key));
    }

    private Set<String> selectedKeys() {
        Set<String> keys = new HashSet<>();
        for (String refKey : selectedMap.keySet()) {
            Choice c = choiceByRefKey.get(refKey);
            if (c != null) keys.addAll(c.keys());
        }
        return keys;
    }

    private boolean sharesKeyWithSelected(Choice choice, Set<String> selKeys) {
        if (choice.keys().isEmpty() || selKeys.isEmpty()) return false;
        if (selectedMap.containsKey(choice.key())) return false;
        for (String k : choice.keys()) {
            if (selKeys.contains(k)) return true;
        }
        return false;
    }

    private void applyFilter() {
        String q = searchBox == null ? searchValue : searchBox.getValue();
        boolean queryActive = q != null && !q.trim().isEmpty();
        Set<String> selKeys = selectedKeys();

        List<Choice> strong = new ArrayList<>();
        List<Choice> weak = new ArrayList<>();
        for (Choice c : allChoices) {
            if (filterMode == 1 && !c.conflicting() && !selectedMap.containsKey(c.key())) continue;
            if (filterMode == 2 && !selectedMap.containsKey(c.key()) && !sharesKeyWithSelected(c, selKeys)) continue;
            if (queryActive) {
                int quality = SearchUtil.entryQuality(q, c.entry(), c.group());
                if (quality == 0) continue;
                if (quality >= 2) strong.add(c);
                else weak.add(c);
            } else {
                strong.add(c);
            }
        }
        List<Choice> merged = new ArrayList<>(strong);
        for (Choice w : weak) if (!merged.contains(w)) merged.add(w);
        List<Choice> result = merged;
        // Sort same-key matches first, then conflicting entries, then bound, then alphabetically.
        result.sort(Comparator
                .comparing((Choice c) -> !strong.contains(c))
                .thenComparing(c -> !sharesKeyWithSelected(c, selKeys))
                .thenComparing(c -> !selectedMap.containsKey(c.key()))
                .thenComparing(c -> !c.conflicting())
                .thenComparing(c -> c.entry().unbound())
                .thenComparing(c -> MalilibCompat.stripFormatting(c.entry().display()), String.CASE_INSENSITIVE_ORDER));
        filteredChoices = List.copyOf(result);
        leftScroll = Math.max(0, Math.min(leftScroll, Math.max(0, filteredChoices.size() - visibleLeft())));
    }

    private int visibleLeft() { return Math.max(1, (leftH - 4) / LEFT_ROW_H); }
    private int visibleRight() { return Math.max(1, (rightH - 4) / RIGHT_ROW_H); }

    private String autoGroupName() {
        if (selectedMap.isEmpty()) return ModLanguage.get("gui.keybindoverview.catalog_group_name");
        List<String> parts = new ArrayList<>(2);
        for (String refKey : selectedMap.keySet()) {
            Choice c = choiceByRefKey.get(refKey);
            String label = c != null ? MalilibCompat.stripFormatting(c.entry().display())
                    : selectedMap.get(refKey).keybindingId();
            if (!label.isBlank()) parts.add(label);
            if (parts.size() >= 2) break;
        }
        if (parts.isEmpty()) return ModLanguage.get("gui.keybindoverview.catalog_group_name");
        String joined = String.join(" + ", parts);
        if (selectedMap.size() > 2) joined += " +" + (selectedMap.size() - 2);
        return joined;
    }

    private void updateNameHint() {
        if (nameBox != null) {
            nameBox.setHint(Component.literal(autoGroupName()));
        }
    }

    private void updateSaveButton() {
        if (saveBtn != null) {
            saveBtn.active = selectedMap.size() >= 2;
        }
    }

    private int countResolvedConflictPairs() {
        if (selectedMap.size() < 2) return 0;
        List<Choice> sel = new ArrayList<>();
        for (String refKey : selectedMap.keySet()) {
            Choice c = choiceByRefKey.get(refKey);
            if (c != null) sel.add(c);
        }
        List<CoexistenceFilter.Binding> bindings = new ArrayList<>();
        for (Choice c : sel) {
            KeybindGroups.BindEntry e = c.entry();
            if (e.unbound() || e.saveKey() == null || e.saveKey().isBlank()) continue;
            bindings.add(new CoexistenceFilter.Binding(c.key(), c.group().groupKey(), e.keySet(),
                    KeybindGroups.comboSignature(e.saveKey(), e.extraKeys()), e.source() != null,
                    e.modifierAware(), e.functionModId() != null ? e.functionModId() : c.group().groupKey()));
        }
        return CoexistenceFilter.countResolvedConflictPairs(bindings, CoexistenceStore.confirmedPairs());
    }

    private void toggleChoice(Choice choice) {
        if (selectedMap.containsKey(choice.key())) selectedMap.remove(choice.key());
        else selectedMap.put(choice.key(), choice.ref());
        error = null;
        updateNameHint();
        updateSaveButton();
        applyFilter();
    }

    private void save() {
        if (selectedMap.size() < 2) {
            error = ModLanguage.get("gui.keybindoverview.catalog_invalid_group");
            return;
        }
        String finalName = nameBox != null ? nameBox.getValue().trim() : nameValue.trim();
        if (finalName.isEmpty()) finalName = autoGroupName();
        String finalDesc = descriptionBox != null ? descriptionBox.getValue().trim() : descriptionValue.trim();
        List<CoexistenceCatalogs.FunctionRef> refs = List.copyOf(selectedMap.values());
        if (refs.stream().anyMatch(f -> !f.valid())) {
            error = ModLanguage.get("gui.keybindoverview.catalog_invalid_group");
            return;
        }
        CoexistenceCatalogs.Group group = new CoexistenceCatalogs.Group(id, finalName, finalDesc, refs);
        if (quickMode) {
            CoexistenceCatalogStore.QuickSaveResult saved = CoexistenceCatalogStore.saveQuickGroup(group);
            if (saved == null) {
                String detail = CoexistenceCatalogStore.lastErrorDetail();
                error = ModLanguage.get("gui.keybindoverview.catalog_error",
                        ModLanguage.get("gui.keybindoverview.coexistence_error.io"),
                        detail == null ? "" : detail);
                return;
            }
            KeybindOverviewScreen.recordCatalogUndo(saved.catalogId(), saved.before(), saved.beforePersonal());
            if (onQuickSaved != null) onQuickSaved.run();
            if (quickUndoOwner != null) {
                String savedMsg = ModLanguage.get("gui.keybindoverview.quick_group_saved", finalName);
                if (!CoexistenceCatalogStore.catalogEnabled(saved.catalogId())) {
                    savedMsg += " (" + ModLanguage.get("gui.keybindoverview.catalog_state_disabled") + ")";
                }
                quickUndoOwner.showMessage(savedMsg, Ui.OK);
            }
            closeBack();
            return;
        }
        onSave.accept(group);
    }

    private void closeBack() {
        if (transition.closing()) return;
        transition.startClose(() -> {
            if (minecraft != null && minecraft.screen == this) minecraft.setScreen(parent);
        });
    }

    @Override
    public void onClose() {
        closeBack();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int x = Math.max(0, Ui.wideX(width) - Ui.S8);
        int w = Math.min(width - x, Ui.wideW(width) + 2 * Ui.S8);
        Ui.panel(g, x, Ui.S4, w, height - 2 * Ui.S4, transition.visibility());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (transition.tick() || !transition.inputReady()) return true;
        if (doubled) return true;
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int i = 0; i < leftRowRects.size(); i++) {
                if (leftRowRects.get(i).contains(event.x(), event.y())) {
                    int idx = leftScroll + i;
                    if (idx >= 0 && idx < filteredChoices.size()) {
                        toggleChoice(filteredChoices.get(idx));
                        return true;
                    }
                }
            }
            for (int i = 0; i < rightRemoveRects.size(); i++) {
                if (rightRemoveRects.get(i).contains(event.x(), event.y())
                        || rightRowRects.get(i).contains(event.x(), event.y())) {
                    selectedMap.remove(rightRenderedRefs.get(i).key());
                    error = null;
                    updateNameHint();
                    updateSaveButton();
                    applyFilter();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (transition.tick() || !transition.inputReady()) return true;
        int delta = scrollY > 0 ? -1 : 1;
        if (mouseX >= leftX && mouseX < leftX + leftW && mouseY >= leftY && mouseY < leftY + leftH) {
            leftScroll = Math.max(0, Math.min(Math.max(0, filteredChoices.size() - visibleLeft()), leftScroll + delta));
            return true;
        }
        if (mouseX >= rightX && mouseX < rightX + rightW && mouseY >= rightY && mouseY < rightY + rightH) {
            rightScroll = Math.max(0, Math.min(Math.max(0, selectedMap.size() - visibleRight()), rightScroll + delta));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        transition.tick();
        super.render(g, mouseX, mouseY, delta);
        float v = transition.visibility();

        g.drawCenteredString(font, title, width / 2, Ui.S8, Anim.alpha(Ui.TEXT, v));
        Ui.accentRule(g, width / 2, Ui.S8 + font.lineHeight + 2, Anim.alpha(Ui.ACCENT, v));

        // Field labels
        g.drawString(font, ModLanguage.get("gui.keybindoverview.quick_group_name_label"),
                nameBox.getX(), nameBox.getY() - 10, Anim.alpha(Ui.TEXT_DIM, v), false);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_group_description"),
                descriptionBox.getX(), descriptionBox.getY() - 10, Anim.alpha(Ui.TEXT_DIM, v), false);

        // Inner framed panes
        Ui.innerBox(g, leftX, leftY, leftW, leftH, v);
        Ui.innerBox(g, rightX, rightY, rightW, rightH, v);

        renderLeftPane(g, mouseX, mouseY, v);
        renderRightPane(g, mouseX, mouseY, v);

        if (error != null) {
            int toastMaxW = Math.max(60, width - 4 * Ui.S16);
            Ui.pill(g, font, width / 2, Math.max(24, Math.min(height - Ui.BTN_H - 28, Ui.toastY(height, font.lineHeight))),
                    KeybindOverviewScreen.clip(font, error, toastMaxW - Ui.S16 - Ui.S8), Ui.FAIL, 1f, toastMaxW);
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) g.fill(0, 0, width, height, overlay);
    }

    private void renderLeftPane(GuiGraphics g, int mouseX, int mouseY, float v) {
        leftRowRects.clear();
        Set<String> selKeys = selectedKeys();
        int visible = visibleLeft();
        leftScroll = Math.max(0, Math.min(Math.max(0, filteredChoices.size() - visible), leftScroll));

        if (filteredChoices.isEmpty()) {
            String emptyKey = filterMode == 2 && selectedMap.isEmpty()
                    ? "gui.keybindoverview.quick_same_key_empty"
                    : "gui.keybindoverview.catalog_function_empty";
            g.drawCenteredString(font,
                    KeybindOverviewScreen.clip(font, ModLanguage.get(emptyKey), leftW - 12),
                    leftX + leftW / 2, leftY + Math.max(8, leftH / 2 - 4), Anim.alpha(Ui.TEXT_FAINT, v));
            return;
        }

        for (int slot = 0; slot < visible && leftScroll + slot < filteredChoices.size(); slot++) {
            Choice c = filteredChoices.get(leftScroll + slot);
            int y = leftY + 2 + slot * LEFT_ROW_H;
            ButtonFlow.Rect rect = new ButtonFlow.Rect(leftX + 2, y, leftW - 4, LEFT_ROW_H - 2);
            leftRowRects.add(rect);

            boolean checked = selectedMap.containsKey(c.key());
            boolean sameKey = sharesKeyWithSelected(c, selKeys);
            boolean hover = rect.contains(mouseX, mouseY);
            if (checked) {
                g.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), Anim.alpha(0x2866CCFF, v));
                g.fill(rect.x(), rect.y(), rect.x() + 2, rect.bottom(), Anim.alpha(Ui.ACCENT, v));
            } else if (sameKey) {
                g.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), Anim.alpha(0x1FFFA94D, v));
            } else if (hover) {
                g.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), Anim.alpha(0x1CFFFFFF, v));
            }

            // Toggle marker
            g.drawString(font, checked ? "✓" : "+", rect.x() + 5, y + 7,
                    Anim.alpha(checked ? Ui.OK : Ui.TEXT_DIM, v), false);
            // Mod color dot
            Ui.swatch(g, rect.x() + 15, y + 8, 6, Anim.alpha(c.modColor(), v));

            // Right-side keycap badge
            String keyLabel = c.entry().keyText();
            int maxChipW = Math.max(36, rect.width() / 3);
            String clippedKey = KeybindOverviewScreen.clip(font, keyLabel, maxChipW - Ui.S8);
            int chipW = font.width(clippedKey) + Ui.S8;
            int chipH = font.lineHeight + 3;
            int chipX = rect.right() - chipW - 4;
            int chipEdge = c.entry().conflict() == KeybindGroups.ConflictLevel.HARD ? Ui.HARD
                    : c.entry().conflict() == KeybindGroups.ConflictLevel.POTENTIAL ? Ui.POTENTIAL
                    : Ui.CHIP_EDGE;
            int keyCol = c.entry().unbound() ? Ui.TEXT_FAINT : Ui.TEXT;
            Ui.keycap(g, font, chipX, y + (LEFT_ROW_H - 2 - chipH) / 2, chipH, clippedKey,
                    Anim.alpha(chipEdge, v), Anim.alpha(keyCol, v));

            // Optional "同键" pill
            int tagSpace = 0;
            if (sameKey) {
                String tag = ModLanguage.get("gui.keybindoverview.quick_same_key_badge");
                int tw = font.width(tag) + 6;
                int tx = chipX - tw - 4;
                g.fill(tx, y + 6, tx + tw, y + 17, Anim.alpha(0x40FFA94D, v));
                g.drawString(font, tag, tx + 3, y + 7, Anim.alpha(Ui.POTENTIAL, v), false);
                tagSpace = tw + 6;
            }

            // Name & mod subtitle
            int textX = rect.x() + 25;
            int textMax = Math.max(20, chipX - textX - tagSpace - 6);
            boolean hasDesc = c.entry().description() != null && !c.entry().description().isBlank();
            int nameMax = hasDesc ? Math.max(12, textMax - 12) : textMax;
            String clippedName = KeybindOverviewScreen.clip(font, c.entry().display(), nameMax);
            g.drawString(font, clippedName, textX, y + 2, Anim.alpha(Ui.functionNameColor(), v), true);
            if (hasDesc) {
                int bwX = textX + Math.min(font.width(clippedName), nameMax) + 3;
                if (bwX + 8 <= chipX - tagSpace - 2) {
                    Ui.commentBadge(g, font, bwX, y + 1, 10, Anim.alpha(Ui.ACCENT, v * 0.8f));
                }
            }
            String sub = c.group().displayName();
            g.drawString(font, KeybindOverviewScreen.clip(font, sub, textMax),
                    textX, y + 13, Anim.alpha(Ui.TEXT_DIM, v), false);

            if (hover) {
                g.setComponentTooltipForNextFrame(font, buildTooltip(c, checked), mouseX, mouseY);
            }
        }

        // Scroll indicator
        if (filteredChoices.size() > visible) {
            int trackH = Math.max(12, leftH - 4);
            int thumbH = Math.max(10, trackH * visible / filteredChoices.size());
            int maxS = filteredChoices.size() - visible;
            int thumbY = leftY + 2 + (trackH - thumbH) * leftScroll / Math.max(1, maxS);
            g.fill(leftX + leftW - 3, thumbY, leftX + leftW - 1, thumbY + thumbH, Anim.alpha(0x888A94AC, v));
        }
    }

    private void renderRightPane(GuiGraphics g, int mouseX, int mouseY, float v) {
        rightRowRects.clear();
        rightRemoveRects.clear();
        rightRenderedRefs.clear();

        int resolved = countResolvedConflictPairs();
        String header = selectedMap.size() < 2
                ? ModLanguage.get("gui.keybindoverview.quick_selected_need", selectedMap.size(), Math.max(0, 2 - selectedMap.size()))
                : resolved > 0
                ? ModLanguage.get("gui.keybindoverview.quick_selected_resolved", selectedMap.size(), resolved)
                : ModLanguage.get("gui.keybindoverview.quick_selected_ready", selectedMap.size());
        int headerColor = selectedMap.size() < 2 ? Ui.WARN : Ui.OK;
        g.drawString(font, KeybindOverviewScreen.clip(font, header, rightW),
                rightX, rightY - 11, Anim.alpha(headerColor, v), false);

        List<CoexistenceCatalogs.FunctionRef> refs = new ArrayList<>(selectedMap.values());
        if (refs.isEmpty()) {
            String empty = ModLanguage.get("gui.keybindoverview.quick_selected_empty");
            List<FormattedCharSequence> lines = font.split(Component.literal(empty), Math.max(40, rightW - 16));
            int ey = rightY + Math.max(8, rightH / 2 - lines.size() * (font.lineHeight + 2) / 2);
            for (FormattedCharSequence line : lines) {
                g.drawCenteredString(font, line, rightX + rightW / 2, ey, Anim.alpha(Ui.TEXT_FAINT, v));
                ey += font.lineHeight + 2;
            }
            return;
        }

        int visible = visibleRight();
        rightScroll = Math.max(0, Math.min(Math.max(0, refs.size() - visible), rightScroll));
        for (int slot = 0; slot < visible && rightScroll + slot < refs.size(); slot++) {
            CoexistenceCatalogs.FunctionRef ref = refs.get(rightScroll + slot);
            Choice c = choiceByRefKey.get(ref.key());
            int y = rightY + 2 + slot * RIGHT_ROW_H;
            ButtonFlow.Rect rect = new ButtonFlow.Rect(rightX + 2, y, rightW - 4, RIGHT_ROW_H - 2);
            ButtonFlow.Rect rmRect = new ButtonFlow.Rect(rect.right() - 16, y + 3, 14, RIGHT_ROW_H - 8);
            rightRowRects.add(rect);
            rightRemoveRects.add(rmRect);
            rightRenderedRefs.add(ref);

            boolean hover = rect.contains(mouseX, mouseY);
            if (hover) g.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), Anim.alpha(0x1CFFFFFF, v));
            else g.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), Anim.alpha(0x14FFFFFF, v));

            int textX = rect.x() + 5;
            if (c != null) {
                Ui.swatch(g, textX, y + 7, 6, Anim.alpha(c.modColor(), v));
                textX += 10;
            }
            int textMax = Math.max(20, rmRect.x() - textX - 4);
            String titleLine = c != null ? c.entry().display()
                    : ModLanguage.get("gui.keybindoverview.catalog_function_missing", ref.modId());
            String subLine = c != null
                    ? c.group().displayName() + " · " + c.entry().keyText()
                    : ref.keybindingId();
            g.drawString(font, KeybindOverviewScreen.clip(font, titleLine, textMax),
                    textX, y + 2, Anim.alpha(c != null ? Ui.functionNameColor() : Ui.WARN, v), true);
            g.drawString(font, KeybindOverviewScreen.clip(font, subLine, textMax),
                    textX, y + 12, Anim.alpha(Ui.TEXT_DIM, v), false);

            g.drawCenteredString(font, "×", rmRect.x() + rmRect.width() / 2, y + 6,
                    Anim.alpha(rmRect.contains(mouseX, mouseY) ? Ui.FAIL : Ui.TEXT_DIM, v));
            if (hover) {
                Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.catalog_function_selected_row",
                        mouseX, mouseY);
            }
        }
    }

    private List<Component> buildTooltip(Choice c, boolean checked) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(c.entry().display()));
        lines.add(Component.literal(c.group().displayName() + " · " + c.entry().keyText())
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        String desc = c.entry().description();
        if (desc != null && !desc.isBlank()) {
            lines.add(Component.empty());
            int wrapW = Math.min(280, Math.max(120, width - 40));
            for (String para : desc.split("\n")) {
                if (para.isBlank()) continue;
                for (FormattedCharSequence seq : font.split(Component.literal(para.trim()), wrapW)) {
                    lines.add(Component.literal(seqToString(seq)).withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            }
        }
        lines.add(Component.empty());
        lines.add(ModLanguage.text(checked
                ? "gui.keybindoverview.tooltip.quick_click_remove"
                : "gui.keybindoverview.tooltip.quick_click_add"));
        return lines;
    }

    static String seqToString(FormattedCharSequence seq) {
        StringBuilder sb = new StringBuilder();
        final String[] lastCode = {""};
        seq.accept((index, style, codePoint) -> {
            String code = styleToCode(style);
            if (!code.equals(lastCode[0])) {
                if (!lastCode[0].isEmpty()) sb.append("\u00A7r");
                if (!code.isEmpty()) sb.append(code);
                lastCode[0] = code;
            }
            sb.appendCodePoint(codePoint);
            return true;
        });
        return sb.toString();
    }

    private static String styleToCode(net.minecraft.network.chat.Style style) {
        if (style == null || style.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        var color = style.getColor();
        if (color != null) {
            sb.append(switch (color.serialize()) {
                case "black" -> "\u00A70";
                case "dark_blue" -> "\u00A71";
                case "dark_green" -> "\u00A72";
                case "dark_aqua" -> "\u00A73";
                case "dark_red" -> "\u00A74";
                case "dark_purple" -> "\u00A75";
                case "gold" -> "\u00A76";
                case "gray" -> "\u00A77";
                case "dark_gray" -> "\u00A78";
                case "blue" -> "\u00A79";
                case "green" -> "\u00A7a";
                case "aqua" -> "\u00A7b";
                case "red" -> "\u00A7c";
                case "light_purple" -> "\u00A7d";
                case "yellow" -> "\u00A7e";
                case "white" -> "\u00A7f";
                default -> "";
            });
        }
        if (style.isBold()) sb.append("\u00A7l");
        if (style.isItalic()) sb.append("\u00A7o");
        return sb.toString();
    }


    Screen kbo$parent() { return parent; }
}

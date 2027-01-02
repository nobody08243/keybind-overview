package com.keybindoverview;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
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
 * Unified coexistence group builder (Add Group / Quick Save Group).
 */
public final class CatalogGroupScreen extends Screen {
    private static final int LEFT_ROW_H = 26;
    private static final int TOOLBAR_H = 20;
    private static final String PRE = "gui.keybindoverview.";
    /** In-memory session flag only: never written into config JSON or to disk. Resets on game restart. */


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

    private EditBox nameBox;
    private EditBox descriptionBox;
    private EditBox searchBox;
    private Button filterCycleBtn;
    private Button saveBtn;
    private Button clearBtn;
    private Button cancelBtn;
    private CatalogGroupLayout.Layout lay;

    private String nameValue;
    private String descriptionValue;
    private String searchValue = "";
    /** 0 = all, 1 = hard conflicts only, 2 = hard + potential conflicts. */
    private int filterMode = 1;
    private final SmoothScroll leftSmooth = new SmoothScroll();
    private double renderedLeftScroll;
    private final SmoothScroll chipSmooth = new SmoothScroll();
    private double renderedChipScroll;
    private final Map<String, IndexMarquee.Clock> chipMarquees = new HashMap<>();
    private boolean initializedFocus = false;

    private int leftX, leftY, leftW, leftH;
    private int chipRowH = CatalogGroupLayout.CHIP_ROW_H;
    private String error = null;

    private boolean tipInitialized = false;
    private boolean tipVisible = true;
    private boolean tipSuppressChecked = false;
    private long tipOpenedAt = 0L;
    private CatalogGroupLayout.Rect tipBox = null;
    private CatalogGroupLayout.Rect tipCloseRect = null;
    private CatalogGroupLayout.Rect tipCheckRect = null;

    public CatalogGroupScreen withErrorMessage(String message) { this.error = message; return this; }

    private record Choice(CoexistenceCatalogs.FunctionRef ref, KeybindGroups.Group group,
                          KeybindGroups.BindEntry entry, int modColor, Set<String> keys) {
        String key() { return ref.key(); }
        boolean hardConflict() {
            return entry.conflict() == KeybindGroups.ConflictLevel.HARD;
        }
        boolean conflicting() {
            return entry.conflict() == KeybindGroups.ConflictLevel.HARD
                    || entry.conflict() == KeybindGroups.ConflictLevel.POTENTIAL;
        }
    }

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
            }
            if (filterMode == 1 && allChoices.stream().noneMatch(Choice::hardConflict)) filterMode = 0;
            if (filterMode == 2 && allChoices.stream().noneMatch(Choice::conflicting)) filterMode = 0;
        }

        if (!tipInitialized) {
            tipInitialized = true;
            tipOpenedAt = System.currentTimeMillis();
            CatalogGroupLayout.syncSessionToken(net.minecraft.client.Minecraft.getInstance() != null ? net.minecraft.client.Minecraft.getInstance().level : null);
            tipSuppressChecked = CatalogGroupLayout.sessionTipSuppressed();
            tipVisible = CatalogGroupLayout.initialTipVisible(tipSuppressChecked);
        }

        String saveKey = quickMode ? "gui.keybindoverview.quick_group_save" : "gui.keybindoverview.save";
        Component saveLabel = ModLanguage.text(saveKey);
        Component clearLabel = ModLanguage.text("gui.keybindoverview.quick_group_clear");
        Component cancelLabel = ModLanguage.text("gui.keybindoverview.cancel");
        int maxFilterText = Math.max(font.width(ModLanguage.get(filterKey(0))),
                Math.max(font.width(ModLanguage.get(filterKey(1))), font.width(ModLanguage.get(filterKey(2)))));
        int filterBtnW = Math.max(44, maxFilterText + 14);
        int saveW = Math.max(44, font.width(saveLabel) + 14);
        int clearW = Math.max(44, font.width(clearLabel) + 14);
        int cancelW = Math.max(44, font.width(cancelLabel) + 14);

        lay = CatalogGroupLayout.compute(width, height, filterBtnW, saveW, clearW, cancelW, TOOLBAR_H);
        chipRowH = lay.chipRowH();
        leftX = lay.leftPane().x();
        leftY = lay.leftPane().y();
        leftW = lay.leftPane().width();
        leftH = lay.leftPane().height();

        nameBox = new EditBox(font, lay.nameBox().x(), lay.nameBox().y(), lay.nameBox().width(), TOOLBAR_H, Component.empty());
        nameBox.setMaxLength(120);
        nameBox.setValue(nameValue);
        nameBox.setTooltip(null);
        nameBox.setResponder(v -> { nameValue = v; error = null; });
        addRenderableWidget(nameBox);
        updateNameHint();

        descriptionBox = new EditBox(font, lay.descBox().x(), lay.descBox().y(), lay.descBox().width(), TOOLBAR_H, Component.empty());
        descriptionBox.setMaxLength(256);
        descriptionBox.setValue(descriptionValue);
        descriptionBox.setHint(ModLanguage.text("gui.keybindoverview.quick_group_note_hint"));
        descriptionBox.setTooltip(null);
        descriptionBox.setResponder(v -> descriptionValue = v);
        addRenderableWidget(descriptionBox);

        searchBox = new EditBox(font, lay.searchBox().x(), lay.searchBox().y(), lay.searchBox().width(), TOOLBAR_H, Component.empty());
        searchBox.setMaxLength(128);
        searchBox.setValue(searchValue);
        searchBox.setHint(ModLanguage.text("gui.keybindoverview.catalog_function_search_hint"));
        searchBox.setTooltip(null);
        searchBox.setResponder(v -> { searchValue = v; applyFilter(); });
        addRenderableWidget(searchBox);

        filterCycleBtn = quietButton(Component.literal(ModLanguage.get(filterKey(filterMode))), lay.filterButton(),
                b -> setFilterMode((filterMode + 1) % 3, true));
        saveBtn = quietButton(saveLabel, lay.saveButton(), b -> save());
        clearBtn = quietButton(clearLabel, lay.clearButton(), b -> {
            selectedMap.clear();
            error = null;
            updateNameHint();
            updateSaveButton();
            applyFilter();
        });
        cancelBtn = quietButton(cancelLabel, lay.cancelButton(), b -> onClose());

        applyFilter();
        updateSaveButton();
    }

    private Button quietButton(Component label, CatalogGroupLayout.Rect r, Button.OnPress press) {
        Button b = Ui.button(font, label, PRE + "tooltip.quick_click_add", r.x(), r.y(), r.width(), r.height(), press);
        b.setTooltip(null);
        addRenderableWidget(b);
        return b;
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

    private void setFilterMode(int mode, boolean userTriggered) {
        filterMode = ((mode % 3) + 3) % 3;
        if (filterCycleBtn != null) {
            filterCycleBtn.setMessage(Component.literal(CatalogGroupLayout.formatFilterLabel(ModLanguage.get(filterKey(filterMode)))));
        }
        if (userTriggered) leftSmooth.setImmediate(0);
        applyFilter();
    }

    private static String filterTipKey(int mode) {
        return switch (mode) {
            case 1 -> PRE + "tooltip.quick_filter_conflicts";
            case 2 -> PRE + "tooltip.quick_filter_potential";
            default -> PRE + "tooltip.quick_filter_all";
        };
    }

    private static String filterKey(int mode) {
        return switch (mode) {
            case 1 -> PRE + "filter_conflict_short";
            case 2 -> PRE + "filter_potential_short";
            default -> "gui.keybindoverview.filter_all";
        };
    }

    private Choice referenceChoice() {
        if (initialRuleId == null || initialRuleId.isBlank()) return null;
        for (Choice c : allChoices) if (initialRuleId.equals(c.entry().ruleId())) return c;
        return null;
    }

    private boolean sharesKeyWithSelected(Choice choice) {
        if (selectedMap.containsKey(choice.key()) || choice.entry().unbound()) return false;
        KeybindGroups.BindEntry e = choice.entry();
        Choice ref = referenceChoice();
        if (ref != null && !ref.entry().unbound() && !ref.key().equals(choice.key())) {
            return CatalogGroupLayout.isExactSameKey(e.saveKey(), e.extraKeys(), ref.entry().saveKey(), ref.entry().extraKeys());
        }
        for (String refKey : selectedMap.keySet()) {
            Choice other = choiceByRefKey.get(refKey);
            if (other == null || other.entry().unbound() || other.key().equals(choice.key())) continue;
            if (CatalogGroupLayout.isExactSameKey(e.saveKey(), e.extraKeys(), other.entry().saveKey(), other.entry().extraKeys())) return true;
        }
        return false;
    }

    private String modNameFor(Choice c) {
        String mid = c.entry().functionModId() != null ? c.entry().functionModId() : c.group().groupKey();
        if (mid != null) {
            var mc = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(mid);
            if (mc.isPresent() && mc.get().getMetadata().getName() != null) return mc.get().getMetadata().getName();
        }
        return c.group().displayName();
    }
    private void applyFilter() {
        String q = searchBox == null ? searchValue : searchBox.getValue();
        boolean queryActive = q != null && !q.trim().isEmpty();
        List<Choice> strong = new ArrayList<>();
        List<Choice> weak = new ArrayList<>();
        for (Choice c : allChoices) {
            if (filterMode == 1 && !c.hardConflict()) continue;
            if (filterMode == 2 && !c.conflicting()) continue;
            if (queryActive) {
                int quality = SearchUtil.entryQuality(q, c.entry(), c.group());
                if (quality == 0) continue;
                if (quality >= 2) strong.add(c); else weak.add(c);
            } else {
                strong.add(c);
            }
        }
        List<Choice> result = new ArrayList<>(strong);
        for (Choice w : weak) if (!result.contains(w)) result.add(w);
        // Order never depends on selection state, so clicking rows never reorders the list.
        result.sort(Comparator
                .comparing((Choice c) -> !strong.contains(c))
                .thenComparing(c -> !c.conflicting())
                .thenComparing(c -> c.entry().unbound())
                .thenComparing(c -> MalilibCompat.stripFormatting(c.entry().display()), String.CASE_INSENSITIVE_ORDER));
        filteredChoices = List.copyOf(result);
        leftSmooth.setBounds(filteredChoices.size() * LEFT_ROW_H, Math.max(1, leftH - 4));
    }

    private int visibleLeft() { return Math.max(1, (leftH - 4) / LEFT_ROW_H); }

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
        if (nameBox != null) nameBox.setHint(Component.literal(autoGroupName()));
    }

    private void updateSaveButton() {
        if (saveBtn != null) saveBtn.active = selectedMap.size() >= 2;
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

    private void removeSelected(String refKey) {
        if (selectedMap.remove(refKey) != null) {
            error = null;
            updateNameHint();
            updateSaveButton();
            applyFilter();
        }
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
                if ("group_name_exists".equals(CoexistenceCatalogStore.lastQuickError())) { error = ModLanguage.get("gui.keybindoverview.group_name_exists"); return; }
                String detail = CoexistenceCatalogStore.lastErrorDetail();
                error = ModLanguage.get("gui.keybindoverview.catalog_error",
                        ModLanguage.get("gui.keybindoverview.coexistence_error.io"),
                        detail == null ? "" : CatalogErrorText.fileNameOf(detail));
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

    private boolean tipShowing() {
        boolean active = CatalogGroupLayout.tipActive(tipOpenedAt, System.currentTimeMillis(), !tipVisible);
        if (!active) tipVisible = false;
        return active;
    }

    private void closeTip() {
        tipVisible = false;
    }

    private record ChipHit(CatalogGroupLayout.Rect rect, String key) {}
    private record ChipLayout(List<ChipHit> hits, int contentHeight, int viewportHeight, int maxScroll) {}

    private String chipLabelFor(String refKey, CoexistenceCatalogs.FunctionRef ref) {
        Choice c = choiceByRefKey.get(refKey);
        String base = c != null ? MalilibCompat.stripFormatting(c.entry().display()) : ref.keybindingId();
        return MalilibCompat.stripFormatting(base == null ? refKey : base);
    }

    private boolean isInChipViewport(double mx, double my) {
        if (lay == null) return false;
        CatalogGroupLayout.Rect a = lay.chipArea();
        return mx >= a.x() && mx < a.right() - 5 && my >= a.y() + 2 && my < a.bottom() - 2;
    }

    private ChipLayout layoutChips() {
        CatalogGroupLayout.Rect area = lay.chipArea();
        List<ChipHit> hits = new ArrayList<>();
        int vpH = Math.max(1, area.height() - 4);
        int vpTop = area.y() + 2;
        int ch = chipRowH - 2;
        int cx = area.x() + 3, relY = 0, contentH = 0;
        for (Map.Entry<String, CoexistenceCatalogs.FunctionRef> e : new ArrayList<>(selectedMap.entrySet())) {
            String name = chipLabelFor(e.getKey(), e.getValue());
            int cw = CatalogGroupLayout.chipWidth(font.width(name), area.width());
            if (cx + cw > area.right() - 5 && cx > area.x() + 3) { cx = area.x() + 3; relY += chipRowH; }
            int y = (int) Math.round(vpTop + relY - renderedChipScroll);
            hits.add(new ChipHit(new CatalogGroupLayout.Rect(cx, y, cw, ch), e.getKey()));
            contentH = relY + ch;
            cx += cw + 4;
        }
        chipSmooth.setBounds(contentH, vpH);
        return new ChipLayout(hits, contentH, vpH, (int) Math.ceil(chipSmooth.maxScroll()));
    }

    private void renderChips(GuiGraphics g, float v) {
        CatalogGroupLayout.Rect area = lay.chipArea();
        int vpTop = area.y() + 2, vpBottom = area.bottom() - 2;
        layoutChips();
        renderedChipScroll = chipSmooth.update(System.currentTimeMillis());
        ChipLayout cl = layoutChips();
        g.fill(area.x(), area.y(), area.right(), area.bottom(), Anim.alpha(0x14000000, v));
        g.renderOutline(area.x(), area.y(), area.width(), area.height(), Anim.alpha(0x33424C66, v));
        long nowMs = System.currentTimeMillis();
        g.enableScissor(area.x() + 1, vpTop, area.right() - 2, vpBottom);
        try {
            for (ChipHit hit : cl.hits()) {
                CatalogGroupLayout.Rect r = hit.rect();
                if (r.bottom() <= vpTop || r.y() >= vpBottom) continue;
                boolean hover = isInChipViewport(lastMouseX, lastMouseY) && r.contains(lastMouseX, lastMouseY) && !CatalogGroupLayout.tipSuppressesHover(tipShowing(), tipBox, lastMouseX, lastMouseY);
                g.fill(r.x(), r.y(), r.right(), r.bottom(), Anim.alpha(hover ? 0xFF34415A : 0xFF242B3A, v));
                g.renderOutline(r.x(), r.y(), r.width(), r.height(), Anim.alpha(hover ? 0xFF6FB7FF : 0xFF49546E, v));
                CoexistenceCatalogs.FunctionRef ref = selectedMap.get(hit.key());
                String label = ref != null ? chipLabelFor(hit.key(), ref) : hit.key();
                int ty = r.y() + (r.height() - font.lineHeight) / 2 + 1;
                int textW = Math.max(10, r.width() - 21);
                IndexMarquee.Clock clock = chipMarquees.computeIfAbsent(hit.key(), k -> new IndexMarquee.Clock());
                IndexMarquee.draw(g, font, label, r.x() + 5, ty, textW, Anim.alpha(Ui.TEXT, v), false, nowMs, false, clock);
                String cross = "\u00d7";
                int cx = r.right() - font.width(cross) - 4;
                g.drawString(font, cross, cx, ty, Anim.alpha(hover ? 0xFFFFFFFF : Ui.TEXT_DIM, v), false);
            }
        } finally {
            g.disableScissor();
        }
        if (cl.maxScroll() > 0) {
            int trackH = Math.max(1, vpBottom - vpTop);
            int thumbH = Math.max(8, trackH * trackH / Math.max(trackH, cl.contentHeight()));
            int ty = vpTop + (int) Math.round((trackH - thumbH) * (renderedChipScroll / chipSmooth.maxScroll()));
            g.fill(area.right() - 4, vpTop, area.right() - 2, vpBottom, Anim.alpha(0x33000000, v));
            g.fill(area.right() - 4, ty, area.right() - 2, Math.min(vpBottom, ty + thumbH), Anim.alpha(Ui.ACCENT, v));
        }
        if (selectedMap.isEmpty()) {
            String guide = ModLanguage.get("gui.keybindoverview.quick_selected_empty");
            g.drawString(font, KeybindOverviewScreen.clip(font, guide, area.width() - 10),
                    area.x() + 5, area.y() + (area.height() - font.lineHeight) / 2 + 1, Anim.alpha(Ui.TEXT_FAINT, v), false);
        }
    }
    private int lastMouseX, lastMouseY;

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (transition.tick() || !transition.inputReady()) return true;
        if (doubled) return true;
        boolean tipUp = tipShowing();
        CatalogGroupLayout.TipMouseRoute tipRoute = CatalogGroupLayout.tipMouseRoute(
                tipUp, tipBox, tipCloseRect, tipCheckRect, event.x(), event.y(),
                event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT);
        if (tipRoute == CatalogGroupLayout.TipMouseRoute.TIP_CLOSE) {
            closeTip();
            return true;
        }
        if (tipRoute == CatalogGroupLayout.TipMouseRoute.TIP_TOGGLE_CHECK) {
            tipSuppressChecked = !tipSuppressChecked;
            CatalogGroupLayout.setSessionTipSuppressed(tipSuppressChecked);
            return true;
        }
        if (tipRoute == CatalogGroupLayout.TipMouseRoute.TIP_CONSUME) return true;
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (lay != null && isInChipViewport(event.x(), event.y())) {
                for (ChipHit hit : layoutChips().hits()) {
                    if (hit.rect().contains(event.x(), event.y())) {
                        removeSelected(hit.key());
                        return true;
                    }
                }
                return true;
            }

            if (lay != null && mouseInLeftPane(event.x(), event.y())) {
                int idx = SmoothScroll.rowIndexAt(event.y(), leftY + 2, LEFT_ROW_H, renderedLeftScroll);
                if (idx >= 0 && idx < filteredChoices.size()) {
                    toggleChoice(filteredChoices.get(idx));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubled);
    }

    private boolean mouseInLeftPane(double mx, double my) {
        return mx >= leftX + 2 && mx <= leftX + leftW - 2 && my >= leftY + 2 && my < leftY + leftH - 2;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (tipShowing() && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            closeTip();
            return true;
        }
        return super.keyPressed(event);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (transition.tick() || !transition.inputReady()) return true;
        if (tipShowing() && tipBox != null && tipBox.contains(mouseX, mouseY)) return true;
        if (lay != null && lay.chipArea().contains(mouseX, mouseY)) {
            ChipLayout cl = layoutChips();
            if (cl.maxScroll() > 0) {
                chipSmooth.setBounds(cl.contentHeight(), cl.viewportHeight());
                chipSmooth.onWheel(scrollY, chipRowH * SmoothScroll.DEFAULT_STEP_LINES);
            }
            return true;
        }
        if (mouseX >= leftX && mouseX < leftX + leftW && mouseY >= leftY && mouseY < leftY + leftH) {
            leftSmooth.setBounds(filteredChoices.size() * LEFT_ROW_H, Math.max(1, leftH - 4)); leftSmooth.onWheel(scrollY, LEFT_ROW_H * SmoothScroll.DEFAULT_STEP_LINES);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        transition.tick();
        super.render(g, mouseX, mouseY, delta);
        float v = transition.visibility();

        g.drawCenteredString(font, title, width / 2, Ui.S8, Anim.alpha(Ui.TEXT, v));
        Ui.accentRule(g, width / 2, Ui.S8 + font.lineHeight + 2, Anim.alpha(Ui.ACCENT, v));

        g.drawString(font, KeybindOverviewScreen.clip(font, ModLanguage.get("gui.keybindoverview.quick_group_name_label"), nameBox.getWidth()),
                nameBox.getX(), lay.nameLabel().y() + 1, Anim.alpha(Ui.TEXT_DIM, v), false);
        g.drawString(font, KeybindOverviewScreen.clip(font, ModLanguage.get("gui.keybindoverview.catalog_group_description"), descriptionBox.getWidth()),
                descriptionBox.getX(), lay.descLabel().y() + 1, Anim.alpha(Ui.TEXT_DIM, v), false);

        if (lay != null) {
            int splitX = (lay.filterButton().right() + lay.clearButton().x()) / 2;
            Ui.vDivider(g, splitX, lay.filterButton().y() + 3, lay.filterButton().height() - 6, v);
        }
        Ui.innerBox(g, leftX, leftY, leftW, leftH, v);
        renderLeftPane(g, mouseX, mouseY, v);
        renderStatusLine(g, v);
        renderChips(g, v);

        if (error != null) {
            int toastMaxW = Math.max(60, Math.min(leftW, width - 4 * Ui.S16));
            int pillY = Math.max(leftY + 4, lay.statusRow().y() - font.lineHeight - Ui.S8);
            Ui.pill(g, font, width / 2, pillY,
                    KeybindOverviewScreen.clip(font, error, toastMaxW - Ui.S16 - Ui.S8), Ui.FAIL, 1f, toastMaxW);
        }
        if (lay != null && selectedMap.size() >= 2) {
            CatalogGroupLayout.Rect sb = lay.saveButton();
            g.renderOutline(sb.x() - 1, sb.y() - 1, sb.width() + 2, sb.height() + 2, Anim.alpha(Ui.ACCENT, v));
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) g.fill(0, 0, width, height, overlay);
        boolean tipUpNow = tipShowing();
        if (tipUpNow) renderTipOverlay(g);
        if (!CatalogGroupLayout.tipSuppressesHover(tipUpNow, tipBox, mouseX, mouseY)) {
            String sk = simpleTipKey(mouseX, mouseY);
            if (sk != null) {
                Ui.hoverTooltip(g, font, sk, mouseX, mouseY);
            } else {
                List<Component> tip = computeHoverTip(mouseX, mouseY);
                if (tip != null && !tip.isEmpty()) drawHoverTip(g, tip, mouseX, mouseY);
            }
        }
    }

    private void renderTipOverlay(GuiGraphics g) {
        int boxMaxW = (int) (width * 0.86);
        int textW = Math.max(160, Math.min(Math.min(480, (int) (width * 0.56)), boxMaxW - 32));
        List<FormattedCharSequence> bodySeqs = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            bodySeqs.addAll(font.split(Component.literal(ModLanguage.get(PRE + "tip_overlay_l" + i)), Math.max(80, textW)));
        }

        boolean tight = height < 300;
        int lineStep = font.lineHeight + (tight ? 2 : 3);
        long remSec = CatalogGroupLayout.tipRemainingSeconds(tipOpenedAt, System.currentTimeMillis());
        String countdown = ModLanguage.get(PRE + "tip_countdown", String.valueOf(remSec));
        String checkLabel = ModLanguage.get(PRE + "tip_suppress_checkbox");
        String title = ModLanguage.get(PRE + "tip_overlay_title");

        int wantedH = 12 + font.lineHeight + (tight ? 3 : 6)
                + bodySeqs.size() * lineStep + 6 + lineStep + 4 + 18 + 8;
        CatalogGroupLayout.Rect box = CatalogGroupLayout.tipRect(width, height, textW + 14, wantedH);
        int innerW = box.width() - 24;
        if (innerW < textW) {
            bodySeqs.clear();
            for (int i = 1; i <= 5; i++) {
                bodySeqs.addAll(font.split(Component.literal(ModLanguage.get(PRE + "tip_overlay_l" + i)), Math.max(60, innerW)));
            }
            wantedH = 12 + font.lineHeight + 3 + bodySeqs.size() * lineStep + 6 + lineStep + 4 + 18 + 8;
            box = CatalogGroupLayout.tipRect(width, height, box.width() - 32, wantedH);
        }
        tipBox = box;
        tipCloseRect = CatalogGroupLayout.tipCloseRect(box);
        tipCheckRect = CatalogGroupLayout.tipCheckRect(box, font.width(checkLabel));

        g.fill(box.x() + 3, box.y() + 3, box.right() + 3, box.bottom() + 3, 0x77000000);
        g.fill(box.x(), box.y(), box.right(), box.bottom(), 0xFF1B2030);
        g.renderOutline(box.x(), box.y(), box.width(), box.height(), 0xFF5B8DEF);

        int textX = box.x() + 11;
        int y = box.y() + 8;
        g.drawString(font, KeybindOverviewScreen.clip(font, title, box.width() - 44), textX, y, 0xFF7FD0FF, false);
        y += font.lineHeight + (tight ? 3 : 6);

        for (FormattedCharSequence seq : bodySeqs) {
            if (y + font.lineHeight > tipCheckRect.y() - lineStep - 3) break;
            g.drawString(font, Component.literal(seqToString(seq)), textX, y, 0xFFF2F5FA, false);
            y += lineStep;
        }

        int cdY = tipCheckRect.y() - lineStep - 1;
        g.drawString(font, KeybindOverviewScreen.clip(font, countdown, box.width() - 24), textX, cdY, 0xFFFFD97A, false);

        int sq = 11;
        int sqY = tipCheckRect.y() + (tipCheckRect.height() - sq) / 2;
        g.fill(tipCheckRect.x(), sqY, tipCheckRect.x() + sq, sqY + sq, 0xFF0E111A);
        g.renderOutline(tipCheckRect.x(), sqY, sq, sq, 0xFFD0D8E8);
        if (tipSuppressChecked) {
            g.drawString(font, "\u2713", tipCheckRect.x() + 1, sqY + 1, 0xFFA0E8A0, false);
        }
        g.drawString(font, KeybindOverviewScreen.clip(font, checkLabel, box.width() - 40),
                tipCheckRect.x() + sq + 6, sqY + 1, 0xFFE8E8E8, false);

        boolean closeHover = tipCloseRect.contains(lastMouseX, lastMouseY);
        g.fill(tipCloseRect.x(), tipCloseRect.y(), tipCloseRect.right(), tipCloseRect.bottom(), closeHover ? 0xFF55627E : 0xFF353D4F);
        g.renderOutline(tipCloseRect.x(), tipCloseRect.y(), tipCloseRect.width(), tipCloseRect.height(), closeHover ? 0xFFFFFFFF : 0xFFB8C4D8);
        Component xText = Component.literal("X").withStyle(ChatFormatting.BOLD);
        int tw = font.width(xText);
        g.drawString(font, xText, tipCloseRect.x() + (tipCloseRect.width() - tw) / 2,
                tipCloseRect.y() + (tipCloseRect.height() - font.lineHeight) / 2, 0xFFFFFFFF, false);
    }

    private List<Component> computeHoverTip(int mouseX, int mouseY) {
        if (lay == null) return null;
        if (lay.filterButton().contains(mouseX, mouseY)) {
            return List.of(Component.literal(ModLanguage.get(filterTipKey(filterMode))),
                    Component.literal(ModLanguage.get("gui.keybindoverview.quick_filter_tip")));
        }
        if (lay.saveButton().contains(mouseX, mouseY)) return List.of(Component.literal(ModLanguage.get(quickMode ? PRE + "tooltip.quick_group_save" : PRE + "tooltip.save")));
        if (lay.clearButton().contains(mouseX, mouseY)) return List.of(Component.literal(ModLanguage.get(PRE + "tooltip.quick_group_clear")));
        if (lay.statusRow().contains(mouseX, mouseY)) {
            List<Component> st = new ArrayList<>(); st.add(Component.literal(ModLanguage.get("gui.keybindoverview.tooltip.quick_selected_status"))); st.add(Component.literal(ModLanguage.get("gui.keybindoverview.quick_selected_ready", selectedMap.size()))); return wrapComponents(st, Math.min(300, Math.max(80, width - 24)));
        }
        if (isInChipViewport(mouseX, mouseY)) {
            for (ChipHit hit : layoutChips().hits()) {
                if (hit.rect().contains(mouseX, mouseY)) {
                    Choice c = choiceByRefKey.get(hit.key());
                    CoexistenceCatalogs.FunctionRef ref = selectedMap.get(hit.key());
                    String full = ref != null ? chipLabelFor(hit.key(), ref) : hit.key();
                    if (c != null) {
                        return wrapComponents(BindingTooltip.build(font, full, modNameFor(c), c.entry().keyText(), c.entry().conflict(), c.entry().description(), "gui.keybindoverview.tooltip.quick_click_remove", Math.min(280, Math.max(120, width - 40))), Math.min(300, Math.max(80, width - 24)));
                    }
                    List<Component> lines = new ArrayList<>();
                    lines.add(Component.literal(full));
                    lines.add(Component.empty());
                    lines.add(ModLanguage.text("gui.keybindoverview.tooltip.quick_click_remove"));
                    return wrapComponents(lines, Math.min(300, Math.max(80, width - 24)));
                }
            }
        }
        if (mouseInLeftPane(mouseX, mouseY)) {
            int idx = SmoothScroll.rowIndexAt(mouseY, leftY + 2, LEFT_ROW_H, renderedLeftScroll);
            if (idx >= 0 && idx < filteredChoices.size()) {
                Choice c = filteredChoices.get(idx);
                return buildTooltip(c, selectedMap.containsKey(c.key()));
            }
        }
        return null;
    }
    private String simpleTipKey(int mx, int my) {
        if (lay == null) return null;
        if (lay.cancelButton().contains(mx, my)) return PRE + "tooltip.cancel";
        if (lay.nameBox().contains(mx, my)) return PRE + "tooltip.catalog_group_name";
        if (lay.descBox().contains(mx, my)) return PRE + "tooltip.catalog_group_description";
        if (lay.searchBox().contains(mx, my)) return PRE + "tooltip.catalog_function_search";
        return null;
    }

    private List<Component> wrapComponents(List<Component> src, int wrapW) {
        List<Component> out = new ArrayList<>();
        for (Component c : src) {
            for (FormattedCharSequence seq : font.split(c, Math.max(60, wrapW))) {
                out.add(Component.literal(seqToString(seq)));
            }
        }
        return out;
    }

    private void drawHoverTip(GuiGraphics g, List<Component> lines, int mx, int my) {
        int wrapW = Math.min(300, Math.max(80, width - 24));
        List<Component> wrapped = wrapComponents(lines, wrapW);
        int maxW = 0;
        for (Component c : wrapped) maxW = Math.max(maxW, font.width(c));
        int w = Math.min(width - 8, maxW + 14);
        int lineStep = font.lineHeight + 2;
        int h = Math.min(height - 8, wrapped.size() * lineStep + 10);
        CatalogGroupLayout.Rect hoveredChip = null;
        if (lay != null && isInChipViewport(mx, my)) {
            for (ChipHit hit : layoutChips().hits()) {
                if (hit.rect().contains(mx, my)) { hoveredChip = hit.rect(); break; }
            }
        }
        CatalogGroupLayout.Rect r = CatalogGroupLayout.hoverChipTipRect(width, height, w, h, mx, my, hoveredChip, lay != null ? lay.statusRow() : null);
        g.fill(r.x() - 1, r.y() - 1, r.right() + 1, r.bottom() + 1, 0xFF6A7B9A);
        g.fill(r.x(), r.y(), r.right(), r.bottom(), 0xFF10141C);
        int y = r.y() + 5;
        int maxLines = Math.max(1, (r.height() - 8) / lineStep);
        for (int i = 0; i < Math.min(wrapped.size(), maxLines); i++) {
            g.drawString(font, wrapped.get(i), r.x() + 7, y, 0xFFE8E8E8, false);
            y += lineStep;
        }
    }
    private void renderLeftPane(GuiGraphics g, int mouseX, int mouseY, float v) {
        int visible = visibleLeft();
        leftSmooth.setBounds(filteredChoices.size() * LEFT_ROW_H, Math.max(1, leftH - 4));
        double ls = leftSmooth.update(System.currentTimeMillis());
        renderedLeftScroll = ls;
        int vpTop = leftY + 2;
        int vpBottom = vpTop + Math.max(1, leftH - 4);
        int startIdx = SmoothScroll.firstDrawnIndex(ls, LEFT_ROW_H, filteredChoices.size());
        int endIdx = SmoothScroll.lastDrawnExclusive(ls, LEFT_ROW_H, Math.max(1, leftH - 4), filteredChoices.size());

        if (filteredChoices.isEmpty()) {
            String emptyKey = "gui.keybindoverview.catalog_function_empty";
            g.drawCenteredString(font,
                    KeybindOverviewScreen.clip(font, ModLanguage.get(emptyKey), leftW - 12),
                    leftX + leftW / 2, leftY + Math.max(8, leftH / 2 - 4), Anim.alpha(Ui.TEXT_FAINT, v));
            return;
        }

        g.enableScissor(leftX + 2, vpTop, leftX + leftW - 2, vpBottom);
        try {
        for (int index = startIdx; index < endIdx; index++) {
            Choice c = filteredChoices.get(index);
            int y = SmoothScroll.rowScreenY(vpTop, LEFT_ROW_H, index, ls);
            boolean checked = selectedMap.containsKey(c.key());
            boolean sameKey = sharesKeyWithSelected(c);
            boolean hover = !CatalogGroupLayout.tipSuppressesHover(tipShowing(), tipBox, mouseX, mouseY) && mouseY >= vpTop && mouseY < vpBottom && mouseX >= leftX + 2 && mouseX <= leftX + leftW - 2 && mouseY >= y && mouseY < y + LEFT_ROW_H - 2;
            int rx = leftX + 2, rw = leftW - 4, rb = y + LEFT_ROW_H - 2;
            if (checked) {
                g.fill(rx, y, rx + rw, rb, Anim.alpha(0x2E66CCFF, v));
                g.fill(rx, y, rx + 2, rb, Anim.alpha(Ui.ACCENT, v));
            } else if (sameKey) {
                g.fill(rx, y, rx + rw, rb, Anim.alpha(0x1FFFA94D, v));
            } else if (hover) {
                g.fill(rx, y, rx + rw, rb, Anim.alpha(0x1CFFFFFF, v));
            }

            g.drawString(font, checked ? "\u2713" : "+", rx + 5, y + (LEFT_ROW_H - 2 - font.lineHeight) / 2,
                    Anim.alpha(checked ? Ui.OK : Ui.TEXT_DIM, v), false);
            Ui.swatch(g, rx + 15, y + 8, 6, Anim.alpha(c.modColor(), v));

            String keyLabel = c.entry().keyText();
            int maxChipW = Math.max(36, rw / 3);
            String clippedKey = KeybindOverviewScreen.clip(font, keyLabel, maxChipW - Ui.S8);
            int chipW = font.width(clippedKey) + Ui.S8;
            int chipH = font.lineHeight + 3;
            int chipX = (rx + rw) - chipW - 4;
            int chipEdge = c.entry().conflict() == KeybindGroups.ConflictLevel.HARD ? Ui.HARD
                    : c.entry().conflict() == KeybindGroups.ConflictLevel.POTENTIAL ? Ui.POTENTIAL
                    : Ui.CHIP_EDGE;
            int keyCol = c.entry().unbound() ? Ui.TEXT_FAINT : Ui.TEXT;
            Ui.keycap(g, font, chipX, y + (LEFT_ROW_H - 2 - chipH) / 2, chipH, clippedKey,
                    Anim.alpha(chipEdge, v), Anim.alpha(keyCol, v));

            int tagSpace = 0;
            if (sameKey) {
                String tag = ModLanguage.get("gui.keybindoverview.quick_same_key_badge");
                int tw = font.width(tag) + 6;
                int tx = chipX - tw - 4;
                g.fill(tx, y + 6, tx + tw, y + 17, Anim.alpha(0x40FFA94D, v));
                g.drawString(font, tag, tx + 3, y + 7, Anim.alpha(Ui.POTENTIAL, v), false);
                tagSpace = tw + 6;
            }

            int textX = rx + 25;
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
        }
        } finally { g.disableScissor(); }

        if (filteredChoices.size() > visible) {
            Ui.scrollbar(g, leftX + leftW - 4, vpTop, vpBottom, ls, leftScrollMax(),
                    filteredChoices.size() * LEFT_ROW_H, Math.max(1, leftH - 4), false, v);
        }
    }

    private double leftScrollMax() {
        return leftSmooth.maxScroll();
    }

    private void renderStatusLine(GuiGraphics g, float v) {
        int resolved = countResolvedConflictPairs();
        int n = selectedMap.size();
        String header = n < 2
                ? ModLanguage.get("gui.keybindoverview.quick_selected_need", n, Math.max(0, 2 - n))
                : resolved > 0
                ? ModLanguage.get("gui.keybindoverview.quick_selected_resolved", n, resolved)
                : ModLanguage.get("gui.keybindoverview.quick_selected_ok_short", n);
        int headerColor = n < 2 ? Ui.WARN : Ui.OK;
        g.drawString(font, KeybindOverviewScreen.clip(font, header, lay.statusRow().width()),
                lay.statusRow().x(), lay.statusRow().y(), Anim.alpha(headerColor, v), false);
    }

    private List<Component> buildTooltip(Choice c, boolean checked) {
        String full = MalilibCompat.stripFormatting(c.entry().display());
        return wrapComponents(BindingTooltip.build(font, full, modNameFor(c), c.entry().keyText(), c.entry().conflict(), c.entry().description(), checked ? "gui.keybindoverview.tooltip.quick_click_remove" : "gui.keybindoverview.tooltip.quick_click_add", Math.min(280, Math.max(120, width - 40))), Math.min(300, Math.max(80, width - 24)));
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

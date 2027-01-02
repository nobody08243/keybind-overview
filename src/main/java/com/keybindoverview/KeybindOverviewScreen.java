package com.keybindoverview;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import com.keybindoverview.mixin.AbstractWidgetTooltipAccessor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The list view: every keybinding grouped by owning mod, with search, filters,
 * press-to-find, rebind capture, undo, snapshot export/import and named presets.
 */
public class KeybindOverviewScreen extends Screen {

    private static final int INDEX_BAR_WIDTH = 120;
    private static final int ITEM_HEIGHT = 18;
    /** Ignores the click that opened a capture, so a double click cannot rebind. */
    private static final long CAPTURE_CLICK_GUARD_MS = 350;
    /** Clicks and the wheel are ignored while the entrance is still moving. */
    private static final long INPUT_LOCK_MS = 220;
    /** How long a pending key waits for a second key before it is committed alone. */
    private static final long PENDING_GRACE_MS = 700;
    /** Esc / Backspace / Delete must be pressed twice to be bound; otherwise they act. */
    private static final long SPECIAL_WINDOW_MS = 1200;
    /** A modifier must be pressed twice to be bound on its own. */
    private static final long MODIFIER_DOUBLE_MS = 1200;
    private static final int UNDO_LIMIT = 20;

    private static final int TOAST_OK = 0xFFA0E8A0;
    private static final int TOAST_WARN = 0xFFFFD97A;
    private static final int TOAST_FAIL = 0xFFFF7777;

    private final Screen parent;
    private EditBox searchBox;
    private Button findButton;
    private Button hideUnboundButton;
    private Button undoButton;
    private Button smartFilterButton;
    private Button hiddenCoexistenceButton;
    private Button hintButton;
    private int toolbarRow1Y = 26;
    private int toolbarRow2Y = 49;
    private int toolbarRow2SplitX = -1;
    private int toolbarBottom = 67;
    private int baseListTop = 76;
    private KeybindListWidget list;
    private int rowWidth = 100;
    private int barX;
    private int barY;
    private int barRowHeight = 14;
    private final SmoothScroll barSmooth = new SmoothScroll();
    private double barScrollPos;
    private int barVisibleRows = 0;
    private int lastCurrentGroup = -1;
    private final List<int[]> barArrowRects = new ArrayList<>();
    private int hoveredBarIndex = -1;
    private int hoveredNameTooltipIndex = -1;
    private long openMs;
    /** Set in added() so the row stagger plays on every open, but not again on a resize. */
    private boolean freshOpen = true;
    private final Anim.Transition transition = new Anim.Transition(180, 100);

    private boolean findMode = false;
    private List<String> findKeys = null;
    private final String initialFindKey;
    private final List<Integer> pendingFindCodes = new ArrayList<>();
    private long pendingFindAt = 0;

    // ---- capture state ----
    private KeybindGroups.BindEntry capturing = null;
    private long captureStartMs = 0;
    private final List<Integer> pendingCodes = new ArrayList<>();
    private long pendingAt = 0;
    private int specialKey = -1;
    private long specialAt = 0;
    private int lastModifierCode = -1;
    private long lastModifierAt = 0;

    private String toastText = null;
    private String footerErrorCode = null;
    private long footerErrorStartMs = 0L;
    private int toastColor = TOAST_OK;
    private long toastUntil = 0;
    private long toastStartMs = 0;

    private record UndoAction(KeyMapping vanilla, String oldVanillaKey, AmecsCompat.Modifiers oldAmecs,
                              Object malilib, String oldMalilibStr) {}
    private record CatalogUndo(String id, CoexistenceCatalogs.Catalog before, boolean beforePersonal) {
        boolean restore() {
            if (CoexistenceDeletion.isDefaultCatalogId(id)) {
                return CoexistenceCatalogStore.restoreDefaultUndoSnapshot(before, beforePersonal);
            }
            if (before == null) return CoexistenceCatalogStore.archive(id);
            CoexistenceCatalogStore.clearDefaultSuppression();
            if (!beforePersonal) { CoexistenceCatalogs.View cur = CoexistenceCatalogStore.find(id); if (cur != null && cur.file() != null) return CoexistenceCatalogStore.setEnabled(id, before.enabled()); return true; }
            CoexistenceCatalogs.View current = CoexistenceCatalogStore.find(id);
            return current == null ? CoexistenceCatalogStore.saveNew(before)
                    : CoexistenceCatalogStore.saveExisting(before);
        }
    }
    public record FileMoveUndo(java.nio.file.Path movedTo, java.nio.file.Path original) {}
    public record SharedUndoResult(boolean hadAny, int restored, int failed) {}
    private record UndoBatch(List<UndoAction> bindings, CatalogUndo catalog, CoexistenceRules.State rulesBefore,
                             List<CatalogUndo> catalogBatch, List<FileMoveUndo> fileMoves) {
        UndoBatch(List<UndoAction> b, CatalogUndo c, CoexistenceRules.State r) { this(b, c, r, List.of(), List.of()); }
        int size() { return bindings.size() + (catalog == null ? 0 : 1) + (rulesBefore == null ? 0 : 1) + catalogBatch.size() + fileMoves.size(); }
    }

    public static String classifyUndoOutcome(SharedUndoResult r) {
        return UndoHistory.classifyOutcome(r != null && r.hadAny(), r == null ? 0 : r.restored(), r == null ? 0 : r.failed());
    }

    public static boolean hasSharedUndo() { return UNDO_STACK.canUndo(); }
    public static int sharedUndoDepth() { return UNDO_STACK.size(); }

    public static void recordCatalogBatchUndo(List<CoexistenceCatalogs.Catalog> beforeList) {
        if (beforeList == null || beforeList.isEmpty()) return;
        List<CatalogUndo> items = new ArrayList<>();
        for (CoexistenceCatalogs.Catalog c : beforeList) if (c != null) items.add(new CatalogUndo(c.id(), c, true));
        if (!items.isEmpty()) UNDO_STACK.push(new UndoBatch(List.of(), null, null, List.copyOf(items), List.of()));
    }

    public static void recordFileMoveUndo(List<FileMoveUndo> moves) {
        if (moves == null || moves.isEmpty()) return;
        UNDO_STACK.push(new UndoBatch(List.of(), null, null, List.of(), List.copyOf(moves)));
    }

    /** Shared session undo core. Failed remainders are pushed back so history never vanishes. */
    public static SharedUndoResult performSharedUndo() {
        UndoBatch batch = UNDO_STACK.pop();
        if (batch == null) return new SharedUndoResult(false, 0, 0);
        int restored = 0, failed = 0;
        boolean vanillaTouched = false;
        List<UndoAction> remBindings = new ArrayList<>();
        List<CatalogUndo> remCats = new ArrayList<>();
        List<FileMoveUndo> remMoves = new ArrayList<>();
        List<UndoAction> bindings = batch.bindings();
        for (int i = bindings.size() - 1; i >= 0; i--) {
            UndoAction act = bindings.get(i);
            boolean itemOk = false;
            try {
                if (act.vanilla() != null) {
                    act.vanilla().setKey(InputConstants.getKey(act.oldVanillaKey()));
                    itemOk = AmecsCompat.restoreBoundModifiers(act.vanilla(), act.oldAmecs());
                    vanillaTouched = true;
                } else if (act.malilib() != null) {
                    String oldRaw = act.oldMalilibStr();
                    String curRaw = MalilibCompat.getHotkeyStringValue(act.malilib());
                    var action = KeybindSnapshots.undoMalilibAction(oldRaw, curRaw);
                    boolean applied = false;
                    if (action == KeybindSnapshots.RestoreAction.UNBIND) applied = MalilibCompat.unbindLive(act.malilib());
                    else if (action != KeybindSnapshots.RestoreAction.SKIP && oldRaw != null) applied = MalilibCompat.setHotkeyStringValue(act.malilib(), oldRaw);
                    itemOk = KeybindSnapshots.countUndoRestored(applied, action) > 0;
                }
            } catch (Throwable ignored) { itemOk = false; }
            if (itemOk) restored++; else { failed++; remBindings.add(0, act); }
        }
        if (batch.catalog() != null) {
            boolean ok;
            try { ok = batch.catalog().restore(); } catch (Throwable t) { ok = false; }
            if (ok) restored++; else { failed++; remCats.add(batch.catalog()); }
        }
        for (int i = batch.catalogBatch().size() - 1; i >= 0; i--) {
            CatalogUndo cu = batch.catalogBatch().get(i);
            boolean ok;
            try { ok = cu.restore(); } catch (Throwable t) { ok = false; }
            if (ok) restored++; else { failed++; remCats.add(0, cu); }
        }
        CoexistenceRules.State remRules = null;
        if (batch.rulesBefore() != null) {
            boolean ok;
            try { ok = CoexistenceStore.restoreState(batch.rulesBefore()); } catch (Throwable t) { ok = false; }
            if (ok) restored++; else { failed++; remRules = batch.rulesBefore(); }
        }
        for (int i = batch.fileMoves().size() - 1; i >= 0; i--) {
            FileMoveUndo m = batch.fileMoves().get(i);
            String err;
            try { err = DefaultCatalogRepair.undoRepair(m.movedTo(), m.original(), CoexistenceCatalogStore.backupDir()); }
            catch (Throwable t) { err = "io"; }
            if (err == null) restored++; else { failed++; remMoves.add(0, m); }
        }
        if (vanillaTouched) {
            try { KeyMapping.resetMapping(); Minecraft mc = Minecraft.getInstance(); if (mc != null && mc.options != null) mc.options.save(); } catch (Throwable ignored) {}
        }
        if (!remBindings.isEmpty() || !remCats.isEmpty() || !remMoves.isEmpty() || remRules != null) {
            UNDO_STACK.requeue(new UndoBatch(List.copyOf(remBindings), null, remRules, List.copyOf(remCats), List.copyOf(remMoves)));
        }
        if (!batch.fileMoves().isEmpty()) { try { CoexistenceCatalogStore.reload(); } catch (Throwable ignored) {} }
        return new SharedUndoResult(true, restored, failed);
    }
    private static final UndoHistory<UndoBatch> UNDO_STACK = new UndoHistory<>(UNDO_LIMIT);
    private static List<UndoAction> openBatch = null;

    private List<KeybindGroups.Group> groups = List.of();
    private final List<Integer> headerRowByGroup = new ArrayList<>();
    private final List<String> visibleGroupNames = new ArrayList<>();
    private final List<String> visibleGroupKeys = new ArrayList<>();
    private final Map<String, IndexMarquee.Clock> indexMarqueeClocks = new HashMap<>();
    private List<KeybindListWidget.Row> rowModel = new ArrayList<>();
    private String focusedRowId = null;
    private String flashId = null;
    private long flashUntil = 0;
    private Double scrollTarget = null;
    private long lastScrollFrameMs = 0L;
    private long captureFeedbackUntil = 0L;
    private int captureFeedbackColor = TOAST_OK;
    private int hiddenUnbound = 0;
    private int hiddenByFilter = 0;
    /** Matches that were dropped only because "Hide unbound" is on. */
    private int hiddenMatched = 0;
    private List<String> internalKeyMods = List.of();
    private int hardConflicts = 0;
    private int hardConflictEntries = 0;
    private boolean rtl = false;
    private String lastRebuildKey = null;
    private String searchCacheLang = null;

    private int ovW;
    private int ovH;
    private int ovX;
    private int ovY;
    /** Real vanilla button for "Unbind" - positioned every frame while a capture is open. */
    private Button unbindButton;
    private float renderDelta = 0f;
    private int lastMouseX;
    private int lastMouseY;

    private final KeybindSnapshots.UndoSink undoSink = new KeybindSnapshots.UndoSink() {
        @Override
        public void begin() {
            beginUndoBatch();
        }

        @Override
        public void record(KeybindGroups.BindEntry entry) {
            recordUndo(entry);
        }

        @Override
        public void end() {
            endUndoBatch();
        }
    };

    public KeybindOverviewScreen(Screen parent) {
        this(parent, null);
    }

    public KeybindOverviewScreen(Screen parent, String initialFindKey) {
        super(ModLanguage.text("gui.keybindoverview.title"));
        this.parent = parent instanceof KeybindKeyboardScreen ? parent : Ui.collapseParent(parent, getClass());
        this.initialFindKey = initialFindKey;
        if (initialFindKey != null && !initialFindKey.isBlank()) {
            this.findMode = true;
            this.findKeys = List.of(initialFindKey);
        }
    }

    void enableFindKeyMode() {
        findMode = true;
        findKeys = null;
        pendingFindCodes.clear();
        pendingFindAt = 0;
        if (findButton != null) findButton.setMessage(Ui.fittedLabel(font, findLabel(), findButton.getWidth()));
        rebuild(false);
    }

    private boolean inputLocked() {
        return Util.getMillis() - openMs < INPUT_LOCK_MS;
    }

    /** Lets another screen hand a message over that survives the screen switch. */
    public void showMessage(String text, int color) {
        toastText = text;
        toastColor = color;
        toastStartMs = Util.getMillis();
        toastUntil = toastStartMs + 5000;
    }

    private static boolean isRtlLanguage() {
        try {
            String lang = Minecraft.getInstance().getLanguageManager().getSelected();
            if (lang == null) return false;
            return lang.startsWith("ar") || lang.startsWith("he") || lang.startsWith("fa")
                    || lang.startsWith("ur") || lang.startsWith("yi");
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    protected void init() {
        KeybindColors.setSaveSuccessCallback(this::clearCachedFooterError);
        clearCachedFooterError();
        toolbarOriginalTooltips.clear();
        toolbarTooltipWidgets.clear();
        toolbarTipsSuppressed = false;
        openToolbarMenu = null;
        groups = KeybindGroups.collect(this.minecraft);
        String searchLang = this.minecraft != null ? this.minecraft.getLanguageManager().getSelected() : "";
        if (!searchLang.equals(searchCacheLang)) { searchCacheLang = searchLang; SearchUtil.invalidateCaches(); }
        if (freshOpen) {
            // added() runs just before init(), so this is a real open and not a resize
            freshOpen = false;
            openMs = Util.getMillis();
            KeybindListWidget.startEntryAnimation();
        }
        rtl = isRtlLanguage();
        internalKeyMods = KeybindGroups.loadedInternalKeyMods(KeybindGroups.modContainersById());
        countHardConflicts();

        int contentW = Ui.wideW(this.width);
        int contentX = Ui.wideX(this.width);
        // Row 1: Search (dominant) | Filter | Find Key | Keyboard View
        double[] row1Weights = {
            Ui.measuredWidth(font, filterLabel()),
            Ui.measuredWidth(font, findLabel()),
            Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.view_keyboard"))
        };
        // Row 2: [Hide Unbound, Undo]  |  [Smart Filter, Groups, More]
        double[] row2Weights = {
            Ui.measuredWidth(font, hideUnboundLabel()),
            Ui.measuredWidth(font, undoLabel()),
            Ui.measuredWidth(font, smartFilterLabel()),
            Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.menu_groups")) + 10,
            Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.menu_more")) + 10
        };
        MainToolbarLayout.Layout layout = MainToolbarLayout.computeSplit(contentX, contentW, this.height,
                Ui.BTN_H, 5, 0.48, row1Weights, row2Weights, 2, true, 22);
        List<MainToolbarLayout.Rect> r1 = layout.row1();
        List<MainToolbarLayout.Rect> r2 = layout.row2();
        toolbarRow1Y = r1.get(0).y();
        toolbarRow2Y = r2.get(0).y();
        toolbarRow2SplitX = layout.row2SplitX();

        MainToolbarLayout.Rect sr = r1.get(0);
        searchBox = new EditBox(font, sr.x(), sr.y(), sr.width(), Ui.BTN_H, Component.empty());
        searchBox.setHint(ModLanguage.text("gui.keybindoverview.search_hint"));
        searchBox.setMaxLength(80);
        searchBox.setValue(initialFindKey != null ? "" : SessionState.searchQuery);
        searchBox.setResponder(q -> {
            if (initialFindKey == null) SessionState.searchQuery = q;
            rebuild(false);
        });
        Ui.tooltip(searchBox, "gui.keybindoverview.tooltip.search_mod");
        addRenderableWidget(searchBox);

        MainToolbarLayout.Rect fr = r1.get(1);
        Button filterButton = Ui.button(font, Ui.fittedLabel(font, filterLabel(), fr.width()), "gui.keybindoverview.tooltip.filter",
                fr.x(), fr.y(), fr.width(), fr.height(), b -> {
            int next = (SessionState.filterMode + 1) % 5;
            SessionState.filterMode = next;
            b.setMessage(Ui.fittedLabel(font, filterLabel(), b.getWidth()));
            rebuild(false);
        });
        addRenderableWidget(filterButton);

        MainToolbarLayout.Rect findR = r1.get(2);
        findButton = Ui.button(font, Ui.fittedLabel(font, findLabel(), findR.width()), "gui.keybindoverview.tooltip.find_key",
                findR.x(), findR.y(), findR.width(), findR.height(), b -> {
            findMode = !findMode;
            if (!findMode) {
                findKeys = null;
                pendingFindCodes.clear();
                pendingFindAt = 0;
            }
            b.setMessage(Ui.fittedLabel(font, findLabel(), b.getWidth()));
            rebuild(false);
        });
        addRenderableWidget(findButton);

        MainToolbarLayout.Rect kr = r1.get(3);
        Button keyboardButton = Ui.button(font, Ui.fittedLabel(font, ModLanguage.text("gui.keybindoverview.view_keyboard"), kr.width()),
                "gui.keybindoverview.tooltip.view_keyboard", kr.x(), kr.y(), kr.width(), kr.height(),
                b -> closeTo(new KeybindKeyboardScreen(this)));
        addRenderableWidget(keyboardButton);

        // Row 2 left cluster: list visibility & undo
        hideUnboundButton = Ui.button(font, Ui.fittedLabel(font, hideUnboundLabel(), r2.get(0).width()), "gui.keybindoverview.tooltip.hide_unbound",
                r2.get(0).x(), r2.get(0).y(), r2.get(0).width(), r2.get(0).height(), b -> {
            SessionState.hideUnbound = !SessionState.hideUnbound;
            SessionState.forceShow.clear();
            SessionState.pinned.clear();
            b.setMessage(Ui.fittedLabel(font, hideUnboundLabel(), b.getWidth()));
            rebuild(false);
        });
        addRenderableWidget(hideUnboundButton);
        undoButton = Ui.button(font, Ui.fittedLabel(font, undoLabel(), r2.get(1).width()), "gui.keybindoverview.tooltip.undo",
                r2.get(1).x(), r2.get(1).y(), r2.get(1).width(), r2.get(1).height(), b -> performUndo());
        updateUndoButton();
        addRenderableWidget(undoButton);

        // Row 2 right cluster: smart filter, groups dropdown, more dropdown (export/presets/colorblind)
        MainToolbarLayout.Rect smr = r2.get(2);
        smartFilterButton = Ui.button(font, Ui.fittedLabel(font, smartFilterLabel(), smr.width()), "gui.keybindoverview.tooltip.smart_filter",
                smr.x(), smr.y(), smr.width(), smr.height(), b -> {
            if (CoexistenceStore.setEnabled(!CoexistenceStore.isEnabled())) refreshCoexistence();
            else fail("gui.keybindoverview.coexistence_error." + safeCoexistenceError());
        });
        addRenderableWidget(smartFilterButton);

        MainToolbarLayout.Rect gr = r2.get(3);
        groupsMenuButton = Ui.button(font, Ui.fittedLabel(font, dropdownLabel("gui.keybindoverview.menu_groups"), gr.width()),
                "gui.keybindoverview.tooltip.menu_groups", gr.x(), gr.y(), gr.width(), gr.height(),
                b -> toggleToolbarMenu("groups"));
        addRenderableWidget(groupsMenuButton);

        MainToolbarLayout.Rect ioR = r2.get(4);
        ioMenuButton = Ui.button(font, Ui.fittedLabel(font, dropdownLabel("gui.keybindoverview.menu_more"), ioR.width()),
                "gui.keybindoverview.tooltip.menu_more", ioR.x(), ioR.y(), ioR.width(), ioR.height(),
                b -> toggleToolbarMenu("io"));
        addRenderableWidget(ioMenuButton);

        // Compact "?" help button in the header top-right (reclaims space from row 2)
        MainToolbarLayout.Rect hr = layout.hintButton();
        hintButton = Ui.button(font, Component.literal("?"), "gui.keybindoverview.tooltip.hints_button",
                hr.x(), hr.y(), hr.width(), hr.height(), b -> closeTo(new HintsScreen(this)));
        addRenderableWidget(hintButton);
        toolbarTooltipWidgets.clear();
        toolbarOriginalTooltips.clear();
        toolbarTipsSuppressed = false;
        toolbarTooltipWidgets.addAll(List.of(searchBox, filterButton, findButton, keyboardButton,
                hideUnboundButton, undoButton, smartFilterButton, groupsMenuButton, ioMenuButton, hintButton));

        unbindButton = Ui.button(font, ModLanguage.text("gui.keybindoverview.unbind"),
                "gui.keybindoverview.tooltip.unbind", 0, 0,
                Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.unbind")), Ui.BTN_H, b -> {
            if (capturing != null && capturing.canRebind()) {
                KeybindGroups.BindEntry e = capturing;
                cancelCapture();
                unbind(e);
            }
        });

        toolbarBottom = r2.get(0).bottom();
        baseListTop = layout.listTop();
        int listWidth = Math.max(120, contentW - INDEX_BAR_WIDTH);
        int footerReserve = footerReservedHeight();
        int listHeight = Math.max(ITEM_HEIGHT * 2, ((this.height - baseListTop - footerReserve) / ITEM_HEIGHT) * ITEM_HEIGHT);
        list = new KeybindListWidget(this.minecraft, listWidth, listHeight, baseListTop, ITEM_HEIGHT);
        list.setX(rtl ? contentX + INDEX_BAR_WIDTH : contentX);
        list.setRtl(rtl);
        addRenderableWidget(list);
        rowWidth = list.getRowWidth();
        barX = rtl ? contentX + 6 : contentX + contentW - INDEX_BAR_WIDTH + 6;
        // A brand-new widget has no rows - never let the rebuild cache skip filling it.
        lastRebuildKey = null;
        SessionState.pinned.clear(); // a pin belongs to the search it was made in
        rebuild(false);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        // The framework calls this exactly once per frame, before render() - so this stays a
        // single blur pass (SmoothGUI/Blur safe) while still sitting behind the widgets.
        super.renderBackground(g, mouseX, mouseY, delta);
        int x = Math.max(0, Ui.wideX(this.width) - Ui.S8);
        int w = Math.min(this.width - x, Ui.wideW(this.width) + 2 * Ui.S8);
        Ui.panel(g, x, Ui.S4, w, this.height - 2 * Ui.S4, transition.visibility());
    }

    @Override
    public void tick() {
        super.tick();
        if (capturing == null && list != null
                && (IpnAdapter.pollIfChanged() || LpctoolsCompat.pollIfChanged())) {
            refreshModel();
        }
    }

    @Override
    public void added() {
        super.added();
        freshOpen = true;
    }

    @Override
    public void resize(int width, int height) {
        closeToolbarMenus();
        String q = searchBox != null ? searchBox.getValue() : "";
        super.resize(width, height);
        searchBox.setValue(q);
    }
    /** Plays the exit animation, then swaps - only if this screen is still the active one. */
    private void closeTo(Screen target) {
        if (transition.closing()) return;
        transition.startClose(() -> {
            if (this.minecraft != null && this.minecraft.screen == this) {
                this.minecraft.setScreen(target);
            }
        });
    }

    @Override
    public void onClose() {
        closeTo(parent);
    }

    /** Groups currently in the model - used by the regroup picker. */
    List<KeybindGroups.Group> currentGroups() {
        return groups;
    }

    /**
     * Called after something outside this screen changed the model (e.g. a regroup).
     * The moved entry is pinned so it stays in the current result and flashes once.
     */
    public void refreshAfterExternalChange(String changedEntryId) {
        KeybindGroups.invalidate();
        lastRebuildKey = null;
        if (changedEntryId != null) {
            SessionState.pinned.add(changedEntryId);
            flashId = changedEntryId;
            flashUntil = Util.getMillis() + 2500;
        }
        groups = KeybindGroups.collect(this.minecraft);
        countHardConflicts();
        rebuild(true);
    }

    private void countHardConflicts() {
        // The title counts colliding key signatures (a pair counts once); the filter lists the
        // affected entries - both numbers are shown so the two never look contradictory.
        hardConflicts = KeybindGroups.countHardConflictSignatures(groups);
        int entries = 0;
        for (KeybindGroups.Group g : groups) {
            for (KeybindGroups.BindEntry e : g.entries()) {
                if (e.conflict() == KeybindGroups.ConflictLevel.HARD) entries++;
            }
        }
        hardConflictEntries = entries;
    }

    // ------------------------------------------------------------------ toasts

    private static String tr(String key, Object... args) {
        return args.length == 0 ? ModLanguage.get(key) : ModLanguage.text(key, args).getString();
    }

    private void toast(String key, Object... args) {
        toastWithDuration(tr(key, args), TOAST_OK, 3500);
    }

    private void toastWithDuration(String text, int color, long durationMs) {
        toastText = text;
        toastColor = color;
        toastStartMs = Util.getMillis();
        toastUntil = toastStartMs + durationMs;
    }

    private void warn(String key, Object... args) {
        toastText = tr(key, args);
        toastColor = TOAST_WARN;
        if (capturing != null) {
            captureFeedbackColor = TOAST_WARN;
            captureFeedbackUntil = Util.getMillis() + 360L;
        }
        toastStartMs = Util.getMillis();
        toastUntil = toastStartMs + 4500;
    }

    private void fail(String key, Object... args) {
        toastText = tr(key, args);
        toastColor = TOAST_FAIL;
        if (capturing != null) {
            captureFeedbackColor = TOAST_FAIL;
            captureFeedbackUntil = Util.getMillis() + 360L;
        }
        toastStartMs = Util.getMillis();
        toastUntil = toastStartMs + 5000;
    }

    // ------------------------------------------------------------------ model

    /** One entry that survived filtering, with how well it matched. */
    private record Cand(KeybindGroups.Group group, KeybindGroups.BindEntry entry,
                        int quality, boolean groupMatches) {}

    private void rebuild(boolean keepScroll) {
        String q = searchBox.getValue();
        boolean queryActive = !q.trim().isEmpty();
        boolean findActive = findMode && findKeys != null && !findKeys.isEmpty();
        String rebuildKey = q + "|" + findActive + "|" + findKeys + "|" + SessionState.filterMode
                + "|" + SessionState.hideUnbound + "|" + SessionState.collapsed.hashCode()
                + "|" + SessionState.collapsed.size()
                + "|" + SessionState.forceShow.size() + "|" + SessionState.pinned.size()
                + "|" + groups.size() + "|" + groups.hashCode()
                + "|" + KeybindColors.isColorblind() + "|" + parentChainKey();
        if (!keepScroll && rebuildKey.equals(lastRebuildKey)) return;
        lastRebuildKey = rebuildKey;

        double oldScroll = list.scrollAmount();
        scrollTarget = null;
        headerRowByGroup.clear();
        visibleGroupNames.clear();
        visibleGroupKeys.clear();
        hiddenUnbound = 0;
        hiddenByFilter = 0;
        hiddenMatched = 0;

        boolean narrowing = findActive || queryActive || SessionState.filterMode != 0 || SessionState.hideUnbound;

        List<Cand> cands = new ArrayList<>();
        boolean anyStrongMatch = false;
        for (KeybindGroups.Group g : groups) {
            boolean groupMatches = !findActive && queryActive && SearchUtil.matchesGroup(q, g);
            for (KeybindGroups.BindEntry e : g.entries()) {
                int quality;
                if (findActive) {
                    quality = matchesFind(e) ? 2 : 0;
                } else if (!queryActive) {
                    quality = 2;
                } else if (groupMatches) {
                    quality = 2;
                } else {
                    quality = SearchUtil.entryQuality(q, e, g);
                }
                boolean pinned = SessionState.pinned.contains(e.id());

                boolean wanted = pinned || (findActive
                        ? quality > 0
                        : (filterAccepts(e) && quality > 0));
                if (!wanted) {
                    hiddenByFilter++;
                    continue;
                }
                // "Hide unbound" is an explicit toggle and always wins - no query and no filter
                // may quietly bring unbound entries back. Matches it swallows are counted so the
                // UI can say so instead of leaving the player wondering.
                boolean hide = SessionState.hideUnbound && e.unbound() && !pinned
                        && !SessionState.forceShow.contains(e.id());
                if (hide) {
                    hiddenUnbound++;
                    if (queryActive || SessionState.filterMode != 0 || groupMatches) hiddenMatched++;
                    continue;
                }
                if (quality >= 2 && !pinned) anyStrongMatch = true;
                cands.add(new Cand(g, e, quality, groupMatches));
            }
        }

        // Strong matches stay ahead (quality sort below); weak/pinyin matches are kept after them.

        Map<KeybindGroups.Group, List<Cand>> byGroup = new java.util.LinkedHashMap<>();
        for (Cand c : cands) {
            byGroup.computeIfAbsent(c.group(), k -> new ArrayList<>()).add(c);
        }

        List<KeybindListWidget.Row> rows = new ArrayList<>();
        for (KeybindGroups.Group g : groups) {
            List<Cand> list = byGroup.get(g);
            String dn = g.displayName();
            if (list == null || list.isEmpty()) continue;
            list.sort((a, b) -> Integer.compare(b.quality(), a.quality()));

            int totalBound = 0;
            for (KeybindGroups.BindEntry e : g.entries()) {
                if (!e.unbound()) totalBound++;
            }
            int totalShown = list.size();

            boolean isCollapsed = SessionState.collapsed.contains(g.groupKey()) && !narrowing;
            List<KeybindListWidget.Row> groupRows = new ArrayList<>();
            if (!isCollapsed) {
                for (Cand c : list) groupRows.add(makeBindRow(c.entry(), dn));
            }
            String countText;
            if (narrowing) {
                countText = " (" + totalShown + ")";
            } else if (totalBound < g.entries().size()) {
                countText = " (" + totalBound + "/" + g.entries().size() + ")";
            } else {
                countText = " (" + g.entries().size() + ")";
            }
            addGroup(rows, dn, countText, groupRows, g.groupKey(), isCollapsed);
        }

        // drop pins that no longer resolve to a row
        if (!SessionState.pinned.isEmpty()) {
            Set<String> live = new HashSet<>();
            for (KeybindListWidget.Row r : rows) live.add(r.rowId());
            SessionState.pinned.retainAll(live);
        }
        rowModel = rows;
        this.list.setRows(rows);
        updateListBounds();
        indexMarqueeClocks.keySet().retainAll(visibleGroupKeys);
        restoreFocus();
        if (keepScroll) this.list.setScrollAmount(oldScroll);
    }

    private void addGroup(List<KeybindListWidget.Row> rows, String groupDisplayName, String countText,
                          List<KeybindListWidget.Row> groupRows,
                          String groupKey, boolean collapsedHere) {
        headerRowByGroup.add(rows.size());
        visibleGroupNames.add(groupDisplayName);
        visibleGroupKeys.add(groupKey);
        rows.add(new KeybindListWidget.HeaderRow(groupDisplayName, countText,
                KeybindColors.colorFor(groupKey, 0), rowWidth, groupKey,
                collapsedHere, this::toggleCollapse));
        rows.addAll(groupRows);
    }

    private void toggleCollapse(String groupKey) {
        if (!SessionState.collapsed.remove(groupKey)) SessionState.collapsed.add(groupKey);
        rebuild(true);
    }

    private KeybindListWidget.BindRow makeBindRow(KeybindGroups.BindEntry e, String modDisplayName) {
        // Only the chip outline and the badge carry state; the text itself stays neutral so a
        // long list does not turn into a wall of coloured words.
        int keyColor = Ui.TEXT;
        int chipEdge = Ui.CHIP_EDGE;
        String badge = null;
        int badgeColor = 0;
        if (e.unbound()) {
            keyColor = Ui.TEXT_FAINT;
        } else if (e.conflict() == KeybindGroups.ConflictLevel.HARD) {
            chipEdge = Ui.HARD;
            badge = "!";
            badgeColor = Ui.HARD;
        } else if (e.conflict() == KeybindGroups.ConflictLevel.POTENTIAL) {
            keyColor = Ui.TEXT_DIM;
            chipEdge = Ui.POTENTIAL;
            badge = "?";
            badgeColor = Ui.POTENTIAL;
        } else if (e.conflict() == KeybindGroups.ConflictLevel.SOFT) {
            keyColor = Ui.TEXT_DIM;
            chipEdge = Ui.SOFT;
            badge = "~";
            badgeColor = Ui.SOFT;
        } else if (Boolean.FALSE.equals(e.isDefault())) {
            chipEdge = Ui.MODIFIED;
            badge = "*";
            badgeColor = Ui.MODIFIED;
        }
        KeybindListWidget.BindRow row = new KeybindListWidget.BindRow(
                e.display(), e.keyText(), keyColor, rowWidth,
                e.canRebind() ? v -> startCapture(e) : v -> showReadOnlyHint(), badge, badgeColor);
        row.setChipEdge(chipEdge);
        row.setRowId(e.id());
        row.setRawName(e.rawName());
        row.setRuleId(e.ruleId());
        row.setMetadata(modDisplayName, e.description(), e.conflict(), e.unbound(), e.canRebind());
        return row;
    }

    private boolean hasHintLine() {
        return hiddenMatched > 0 || hiddenUnbound > 0;
    }

    private Button ioMenuButton, groupsMenuButton;
    private String openToolbarMenu;
    private final java.util.List<MainToolbarLayout.Rect> menuItemRects = new java.util.ArrayList<>();
    private final java.util.List<String[]> menuItemKeys = new java.util.ArrayList<>();
    private final java.util.List<Runnable> menuItemActions = new java.util.ArrayList<>();
    private final java.util.List<String> menuItemTipKeys = new java.util.ArrayList<>();
    private final ToolbarMenuTips.HoverState menuTipHover = new ToolbarMenuTips.HoverState();
    private int footerReservedHeight() {
        return Ui.S16 + 10;
    }

    /** Dynamically adjusts list bounds so hints above and notices/footer below never overlap rows. */
    private void updateListBounds() {
        if (list == null) return;
        int top = baseListTop + (hasHintLine() ? 13 : 0);
        int bottomReserve = footerReservedHeight();
        int h = Math.max(ITEM_HEIGHT * 2, ((this.height - top - bottomReserve) / ITEM_HEIGHT) * ITEM_HEIGHT);
        if (list.getY() != top || list.getHeight() != h) {
            list.setY(top);
            list.setHeight(h);
        }
    }

    private void showReadOnlyHint() {
        warn("gui.keybindoverview.readonly_hint");
    }

    private boolean filterAccepts(KeybindGroups.BindEntry e) {
        return switch (SessionState.filterMode) {
            case 1 -> Boolean.TRUE.equals(e.isDefault());
            case 2 -> Boolean.FALSE.equals(e.isDefault());
            // Same wording as the title counter: "conflicts" means hard conflicts only.
            case 3 -> e.conflict() == KeybindGroups.ConflictLevel.HARD;
            case 4 -> e.conflict() == KeybindGroups.ConflictLevel.POTENTIAL;
            default -> true;
        };
    }

    private Component filterLabel() {
        return switch (SessionState.filterMode) {
            case 1 -> ModLanguage.text("gui.keybindoverview.filter_default");
            case 2 -> ModLanguage.text("gui.keybindoverview.filter_modified");
            case 3 -> ModLanguage.text("gui.keybindoverview.filter_conflicts");
            case 4 -> ModLanguage.text("gui.keybindoverview.filter_potential");
            default -> ModLanguage.text("gui.keybindoverview.filter_all");
        };
    }

    private Component smartFilterLabel() {
        return Component.literal(Ui.toggle(CoexistenceStore.isEnabled())
                + ModLanguage.get("gui.keybindoverview.smart_filter"));
    }

    private Component hiddenCoexistenceLabel() {
        return Component.literal(ModLanguage.get("gui.keybindoverview.coexistence_hidden",
                KeybindGroups.hiddenCoexistencePairs())).withStyle(net.minecraft.ChatFormatting.AQUA);
    }

    private static String safeCoexistenceError() {
        String code = CoexistenceStore.lastError();
        return code != null && List.of("parse", "type", "version", "io", "missing").contains(code)
                ? code : "io";
    }

    /** Rebuild immediately after a mark/restore/toggle, even when the new count is zero. */
    void refreshCoexistence() {
        KeybindGroups.invalidate();
        groups = KeybindGroups.collect(this.minecraft);
        countHardConflicts();
        lastRebuildKey = null;
        if (smartFilterButton != null) smartFilterButton.setMessage(Ui.fittedLabel(font, smartFilterLabel(), smartFilterButton.getWidth()));
        if (hiddenCoexistenceButton != null) hiddenCoexistenceButton.setMessage(hiddenCoexistenceLabel());
        rebuild(true);
    }

    private Component hideUnboundLabel() {
        return Component.literal(Ui.toggle(SessionState.hideUnbound)
                + ModLanguage.get("gui.keybindoverview.hide_unbound"));
    }

    private Component undoLabel() {
        return ModLanguage.text("gui.keybindoverview.undo");
    }

    private static Component dropdownLabel(String key) {
        return Component.literal(ModLanguage.get(key) + " \u25BE");
    }

    private Component colorblindLabel() {
        return Component.literal(Ui.toggle(KeybindColors.isColorblind())
                + ModLanguage.get("gui.keybindoverview.colorblind_short"));
    }

    // ------------------------------------------------------------------ undo

    private UndoAction undoSnapshot(KeybindGroups.BindEntry e) {
        if (e.source() != null) {
            return new UndoAction(e.source(), e.source().saveString(),
                    AmecsCompat.readBoundModifiers(e.source()), null, null);
        }
        if (e.liveHotkey() != null) {
            return new UndoAction(null, null, null, e.liveHotkey(),
                    MalilibCompat.getHotkeyStringValue(e.liveHotkey()));
        }
        return null;
    }

    void recordUndo(KeybindGroups.BindEntry e) {
        recordUndoSnapshot(undoSnapshot(e));
    }

    private void recordUndoSnapshot(UndoAction action) {
        if (action == null) return;
        if (openBatch != null) openBatch.add(action);
        else pushUndo(List.of(action));
        updateUndoButton();
    }

    private static void pushUndo(List<UndoAction> batch) {
        if (!batch.isEmpty()) UNDO_STACK.push(new UndoBatch(List.copyOf(batch), null, null));
    }

    /** Records a successful catalog save as one chronological undo step. */
    public static void recordCatalogUndo(String id, CoexistenceCatalogs.Catalog before, boolean beforePersonal) {
        UNDO_STACK.push(new UndoBatch(List.of(), new CatalogUndo(id, before, beforePersonal), null));
    }

    /** Records a coexistence rules edit as one chronological undo step. */
    public static void recordCoexistenceUndo(CoexistenceRules.State before) {
        if (before != null) UNDO_STACK.push(new UndoBatch(List.of(), null, before.copy()));
    }

    void beginUndoBatch() {
        if (openBatch == null) openBatch = new ArrayList<>();
    }

    void endUndoBatch() {
        List<UndoAction> batch = openBatch;
        openBatch = null;
        if (batch != null) pushUndo(batch);
        updateUndoButton();
    }

    private void updateUndoButton() {
        if (undoButton != null) {
            undoButton.active = UNDO_STACK.canUndo();
            undoButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(ModLanguage.text(
                    !UNDO_STACK.canUndo() ? "gui.keybindoverview.tooltip.undo_empty"
                            : "gui.keybindoverview.tooltip.undo_ready")));
        }
    }

    void performUndo() {
        SharedUndoResult r = performSharedUndo();
        updateUndoButton();
        refreshCoexistence();
        refreshModel();
        switch (classifyUndoOutcome(r)) {
            case "ok" -> toast("gui.keybindoverview.undo_done", r.restored());
            case "partial" -> warnToast("gui.keybindoverview.undo_partial", r.restored(), r.failed());
            case "fail" -> fail("gui.keybindoverview.undo_failed", r.failed());
            default -> warnToast("gui.keybindoverview.undo_nothing");
        }
    }

    private void warnToast(String key, Object... args) {
        toastText = tr(key, args);
        toastColor = TOAST_WARN;
        toastStartMs = Util.getMillis();
        toastUntil = toastStartMs + 3500;
    }
    private boolean matchesFind(KeybindGroups.BindEntry e) {
        if (findKeys == null || findKeys.isEmpty()) return true;
        List<String> keys = e.keySet();
        if (keys.isEmpty()) return false;
        for (String k : findKeys) {
            if (!keys.contains(k)) return false;
        }
        return true;
    }

    private Component findLabel() {
        return Component.literal(Ui.toggle(findMode) + ModLanguage.get("gui.keybindoverview.find_key"));
    }

    // ------------------------------------------------------------------ rebind

    private void startCapture(KeybindGroups.BindEntry e) {
        capturing = e;
        captureStartMs = Util.getMillis();
        captureFeedbackUntil = 0L;
        pendingCodes.clear();
        pendingAt = 0;
        specialKey = -1;
        lastModifierCode = -1;
    }

    private void cancelCapture() {
        capturing = null;
        pendingCodes.clear();
        pendingAt = 0;
        specialKey = -1;
        lastModifierCode = -1;
    }

    /** Escape closes only the capture overlay, synchronously; the Overview stays open. */
    private void cancelCaptureImmediately() {
        if (capturing == null) return;
        cancelCapture();
        captureFeedbackUntil = 0L;
        warn("gui.keybindoverview.capture_cancelled");
    }

    private static void addOnce(List<Integer> list, int value) {
        if (!list.contains(value)) list.add(value);
    }

    private static void addModifierPair(List<Integer> into, int left, int right) {
        // Never turn "Right Ctrl" into "Left Ctrl + Right Ctrl".
        if (into.contains(left) || into.contains(right)) return;
        into.add(left);
    }

    private static void addHeldModifiers(int modifiers, List<Integer> into) {
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            addModifierPair(into, GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL);
        }
        if ((modifiers & GLFW.GLFW_MOD_SHIFT) != 0) {
            addModifierPair(into, GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT);
        }
        if ((modifiers & GLFW.GLFW_MOD_ALT) != 0) {
            addModifierPair(into, GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT);
        }
        if ((modifiers & GLFW.GLFW_MOD_SUPER) != 0) {
            addModifierPair(into, GLFW.GLFW_KEY_LEFT_SUPER, GLFW.GLFW_KEY_RIGHT_SUPER);
        }
    }

    private void rebind(KeybindGroups.BindEntry e, String newSaveKey, int rawCode) {
        if (e.source() != null && newSaveKey.equals(e.source().saveString())) {
            cancelCapture();
            return;
        }
        if (e.liveHotkey() != null && e.extraKeys().isEmpty() && newSaveKey.equals(e.saveKey())) {
            cancelCapture();
            return;
        }
        UndoAction undo = undoSnapshot(e);
        boolean ok = true;
        if (e.source() != null) {
            KeyMapping km = e.source();
            InputConstants.Key key = InputConstants.getKey(newSaveKey);
            km.setKey(key.equals(InputConstants.UNKNOWN) ? km.getDefaultKey() : key);
            KeyMapping.resetMapping();
            this.minecraft.options.save();
        } else if (e.liveHotkey() != null && rawCode >= 0) {
            ok = MalilibCompat.rebindLive(e.liveHotkey(), rawCode);
        }
        if (ok) recordUndoSnapshot(undo);
        String id = e.id();
        refreshModel();
        KeybindGroups.BindEntry now = findById(id);
        if (!ok) {
            fail("gui.keybindoverview.rebind_failed", e.display());
        } else if (now != null && now.hasConflict()) {
            warn("gui.keybindoverview.rebind_conflict", now.display());
        } else {
            toast("gui.keybindoverview.rebind_done", e.display());
        }
    }

    private void rebindMalilibCombo(KeybindGroups.BindEntry e, List<Integer> codes) {
        if (e.liveHotkey() == null || codes.isEmpty()) return;
        if (codes.size() == 1 && e.extraKeys().isEmpty()
                && InputConstants.Type.KEYSYM.getOrCreate(codes.get(0)).getName().equals(e.saveKey())) {
            return; // same single key - nothing to undo
        }
        UndoAction undo = undoSnapshot(e);
        int[] arr = new int[codes.size()];
        for (int i = 0; i < codes.size(); i++) arr[i] = codes.get(i);
        boolean ok = MalilibCompat.rebindLiveCombo(e.liveHotkey(), arr);
        if (ok) recordUndoSnapshot(undo);
        refreshModel();
        if (ok) toast("gui.keybindoverview.rebind_done", e.display());
        else fail("gui.keybindoverview.rebind_failed", e.display());
    }

    private void commitCodes(List<Integer> codes) {
        KeybindGroups.BindEntry e = capturing;
        if (e == null || codes.isEmpty()) return;
        cancelCapture();
        if (e.source() != null) {
            if (codes.size() > 1) {
                // Vanilla bindings cannot express combos; refuse instead of destroying the bind.
                warn("gui.keybindoverview.combo_unsupported");
                startCapture(e);
                return;
            }
            int code = codes.get(0);
            rebind(e, InputConstants.Type.KEYSYM.getOrCreate(code).getName(), code);
        } else {
            rebindMalilibCombo(e, codes);
        }
    }

    private KeybindGroups.BindEntry findById(String id) {
        for (KeybindGroups.Group g : groups) {
            for (KeybindGroups.BindEntry e : g.entries()) {
                if (e.id().equals(id)) return e;
            }
        }
        return null;
    }

    private void restoreDefault(KeybindGroups.BindEntry e) {
        if (Boolean.TRUE.equals(e.isDefault())) {
            cancelCapture();
            return;
        }
        UndoAction undo = undoSnapshot(e);
        boolean ok = true;
        if (e.source() != null) {
            e.source().setKey(e.source().getDefaultKey());
            KeyMapping.resetMapping();
            this.minecraft.options.save();
        } else if (e.liveHotkey() != null) {
            ok = MalilibCompat.restoreDefaultLive(e.liveHotkey());
        }
        if (ok) recordUndoSnapshot(undo);
        refreshModel();
        if (ok) toast("gui.keybindoverview.reset_done", e.display());
        else fail("gui.keybindoverview.reset_failed", e.display());
    }

    private void unbind(KeybindGroups.BindEntry e) {
        UndoAction undo = undoSnapshot(e);
        boolean ok = true;
        if (e.source() != null) {
            e.source().setKey(InputConstants.UNKNOWN);
            KeyMapping.resetMapping();
            this.minecraft.options.save();
        } else if (e.liveHotkey() != null) {
            ok = MalilibCompat.unbindLive(e.liveHotkey());
        }
        // Keep the row on screen even while "hide unbound" is on.
        SessionState.forceShow.add(e.id());
        if (ok) recordUndoSnapshot(undo);
        refreshModel();
        if (!ok) fail("gui.keybindoverview.unbind_failed", e.display());
        else toast("gui.keybindoverview.unbind_done", e.display());
    }

    private void refreshModel() {
        KeybindGroups.invalidate();
        groups = KeybindGroups.collect(this.minecraft);
        countHardConflicts();
        rebuild(true);
    }

    // ------------------------------------------------------------------ snapshots / presets

    private String lastExportMessage = null;

    String lastExportMessage() {
        return lastExportMessage;
    }

    static String formatExportMessage(String relativePath, int[] skipped) {
        int skippedGroups = skipped != null && skipped.length > 0 ? skipped[0] : 0;
        int skippedEntries = skipped != null && skipped.length > 1 ? skipped[1] : 0;
        if (skippedGroups > 0 || skippedEntries > 0) {
            return tr("gui.keybindoverview.exported_skipped", skippedGroups, skippedEntries) + " " + relativePath;
        }
        return tr("gui.keybindoverview.exported", relativePath);
    }

    /** @return true when the snapshot really landed on disk. */
    boolean exportSnapshot() {
        lastExportMessage = null;
        try {
            var f = KeybindSnapshots.exportSnapshot(this.minecraft, groups);
            if (f == null || !java.nio.file.Files.isRegularFile(f)) {
                fail("gui.keybindoverview.export_failed", "not written");
                lastExportMessage = toastText;
                return false;
            }
            String rel = CatalogErrorText.relativeConfigPath(f, net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir());
            int[] skipped = KeybindSnapshots.exportSkippedCounts(groups);
            String msg = formatExportMessage(rel, skipped);
            toastWithDuration(msg, TOAST_OK, 5000);
            lastExportMessage = msg;
            return true;
        } catch (Throwable t) {
            // Never surface the raw exception: it contains absolute paths.
            fail("gui.keybindoverview.export_failed", t.getClass().getSimpleName());
            lastExportMessage = toastText;
            return false;
        }
    }

    KeybindSnapshots.ApplyResult importSnapshot() {
        var res = KeybindSnapshots.applyBest(this.minecraft, groups,
                KeybindSnapshots.importCandidates(), undoSink);
        refreshModel();
        if (!res.ok()) {
            fail("gui.keybindoverview.import_failed." + res.errorCode());
        } else if (res.applied() == 0 || res.failed() > 0 || res.skipped() > 0
                || res.missing() > 0 || res.backup() == null) {
            // partially useful, partially broken - must not read as a clean success
            warn("gui.keybindoverview.import_done", res.source(), res.applied(),
                    res.skipped(), res.missing(), res.failed(), res.backup() == null ? "-" : res.backup());
        } else {
            toast("gui.keybindoverview.import_done", res.source(), res.applied(),
                    res.skipped(), res.missing(), res.failed(), res.backup() == null ? "-" : res.backup());
        }
        return res;
    }

    /** @return the sanitized name, or null when it cannot be used. */
    String saveProfile(String name) {
        try {
            String safe = KeybindSnapshots.saveProfile(this.minecraft, groups, name);
            toast("gui.keybindoverview.preset_saved", safe);
            return safe;
        } catch (Throwable t) {
            fail("gui.keybindoverview.preset_save_failed", t.getClass().getSimpleName());
            return null;
        }
    }

    KeybindSnapshots.ApplyResult loadProfile(String name) {
        var f = KeybindSnapshots.resolveProfile(name);
        if (f == null) {
            fail("gui.keybindoverview.import_failed.missing");
            return new KeybindSnapshots.ApplyResult(0, 0, 0, 0, "missing", name, null);
        }
        var res = KeybindSnapshots.apply(this.minecraft, groups, f, undoSink);
        refreshModel();
        if (!res.ok()) {
            fail("gui.keybindoverview.import_failed." + res.errorCode());
        } else {
            toast("gui.keybindoverview.preset_loaded", ToastFormats.shortPresetName(name), res.applied(),
                    res.skipped(), res.missing(), res.failed());
        }
        return res;
    }

    boolean deleteProfile(String name) {
        boolean gone = KeybindSnapshots.deleteProfile(name);
        if (gone) toast("gui.keybindoverview.preset_deleted", name);
        else fail("gui.keybindoverview.preset_delete_failed", name);
        return gone;
    }

    // ------------------------------------------------------------------ navigation

    private int currentVisibleGroup() {
        double scroll = list.scrollAmount();
        int current = 0;
        for (int i = 0; i < headerRowByGroup.size(); i++) {
            if (headerRowByGroup.get(i) * ITEM_HEIGHT <= scroll + 1) current = i;
        }
        return current;
    }

    private void jumpToVisible(int visibleIndex) {
        if (visibleIndex < 0 || visibleIndex >= headerRowByGroup.size()) return;
        scrollTarget = null;
        double target = headerRowByGroup.get(visibleIndex) * (double) ITEM_HEIGHT;
        list.setScrollAmount(Math.min(target, Math.max(0, list.maxScrollAmount())));
    }

    private void moveFocus(int delta) {
        if (rowModel.isEmpty()) return;
        int cur = list.focusedIndex();
        int next;
        if (cur < 0) next = delta > 0 ? 0 : rowModel.size() - 1;
        else next = Math.max(0, Math.min(rowModel.size() - 1, cur + delta));
        setFocus(next);
    }

    private void setFocus(int index) {
        if (index < 0 || index >= rowModel.size()) {
            list.setFocusedIndex(-1);
            focusedRowId = null;
            return;
        }
        list.setFocusedIndex(index);
        focusedRowId = rowModel.get(index).rowId();
        ensureRowVisible(index);
    }

    private void restoreFocus() {
        if (focusedRowId == null) {
            list.setFocusedIndex(-1);
            return;
        }
        for (int i = 0; i < rowModel.size(); i++) {
            if (focusedRowId.equals(rowModel.get(i).rowId())) {
                list.setFocusedIndex(i);
                return;
            }
        }
        // the focused row is gone (filtered out) - fall back to the same position
        if (!rowModel.isEmpty()) {
            int idx = Math.min(rowModel.size() - 1, Math.max(0, list.focusedIndex()));
            list.setFocusedIndex(idx);
            focusedRowId = rowModel.get(idx).rowId();
        } else {
            list.setFocusedIndex(-1);
        }
    }

    private void ensureRowVisible(int index) {
        scrollTarget = null;
        double target = index * (double) ITEM_HEIGHT;
        double scroll = list.scrollAmount();
        int viewH = list.getHeight();
        if (target < scroll) {
            list.setScrollAmount(target);
        } else if (target + ITEM_HEIGHT > scroll + viewH) {
            list.setScrollAmount(Math.min(target + ITEM_HEIGHT - viewH, list.maxScrollAmount()));
        }
    }

    private void activateFocused() {
        int i = list.focusedIndex();
        if (i < 0 || i >= rowModel.size()) return;
        rowModel.get(i).activate();
    }

    private boolean overIndexBar(double mouseX, double mouseY) {
        return (list == null || !list.isScrollbarAt(mouseX, mouseY))
                && mouseX >= barX - 4 && mouseX < barX + INDEX_BAR_WIDTH - 8
                && mouseY >= barY - 12 && mouseY < barY + barRowHeight * barVisibleRows + 12;
    }

    private int barIndexAt(double mouseX, double mouseY) {
        int barWidth = INDEX_BAR_WIDTH - 12;
        int idx = SmoothScroll.rowIndexAt(mouseY, barY, barRowHeight, barScrollPos);
        if (mouseX < barX || mouseX >= barX + barWidth || mouseY < barY || mouseY >= barY + barRowHeight * barVisibleRows
                || idx < 0 || idx >= visibleGroupNames.size()) return -1;
        return idx;
    }

    private String shortIndexLabel(String full, int maxW) {
        if (full == null || full.isEmpty()) return "?";
        return clip(this.font, full.trim(), maxW);
    }

    private String parentChainKey() {
        StringBuilder sb = new StringBuilder();
        net.minecraft.client.gui.screens.Screen s = parent;
        for (int i = 0; s != null && i < 8; i++) {
            sb.append(s.getClass().getSimpleName()).append(">");
            s = Ui.parentScreenOf(s);
        }
        return sb.toString();
    }

    private int barNameTooltipAt(double mouseX, double mouseY) {
        int idx = barIndexAt(mouseX, mouseY);
        if (idx < 0) return -1;
        int barWidth = INDEX_BAR_WIDTH - 12;
        int rowTop = SmoothScroll.rowScreenY(barY, barRowHeight, idx, barScrollPos);
        int textWidth = this.font.width(visibleGroupNames.get(idx));
        return IndexBarHitMath.nameTextAt(mouseX, mouseY, barX, barX + barWidth, textWidth,
                rowTop, barRowHeight, this.font.lineHeight) ? idx : -1;
    }

    // ------------------------------------------------------------------ events

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        SessionState.mouseButtons.noteButton(event.button());
        double mx = event.x();
        double my = event.y();
        if (openToolbarMenu != null) {
            if (handleToolbarMenuClick(mx, my, event.button())) return true;
        }
        // Capture owns input even during an old transition or the entrance lock.
        if (capturing != null) {
            return handleCaptureClick(event, doubled, mx, my);
        }
        if (transition.tick()) return true;
        if (transition.closing()) return true;
        // Rows and the index bar are still moving during the entrance - ignore clicks so a
        // hit never lands on a position the player cannot see yet.
        if (inputLocked()) return true;
        if (findMode && !searchBox.isFocused()) {
            boolean overToolbar = false;
            for (var child : this.children()) {
                if (child != list && child.isMouseOver(mx, my)) {
                    overToolbar = true;
                    if (child != findButton) {
                        exitFindMode();
                    }
                    break;
                }
            }
            if (!overToolbar && !overIndexBar(mx, my)) {
                findKeys = List.of(InputConstants.Type.MOUSE.getOrCreate(event.button()).getName());
                pendingFindCodes.clear();
                pendingFindAt = 0;
                rebuild(true);
                return true;
            }
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            // Right click opens pair management; left click remains the existing rebind path.
            for (KeybindListWidget.Row r : rowModel) {
                if (r instanceof KeybindListWidget.BindRow br && my >= list.getY() && my < list.getY() + list.getHeight() && br.isMouseOver(mx, my)) {
                    closeTo(new CoexistenceGroupWizardScreen(this, this, br.ruleId(), this::refreshCoexistence));
                    return true;
                }
            }
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            // Middle click a bind row to move it to another group.
            for (KeybindListWidget.Row r : rowModel) {
                if (r instanceof KeybindListWidget.BindRow br && my >= list.getY() && my < list.getY() + list.getHeight() && br.isMouseOver(mx, my)) {
                    closeTo(new GroupPickerScreen(this, br.rawName(), br.nameText(), br.rowId()));
                    return true;
                }
            }
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (list != null && list.isScrollbarAt(mx, my)) {
                // The shifted thumb slightly overlaps the old index hit rectangle. The visible
                // slider owns that whole area, including its right edge and the arrow rows.
                scrollTarget = null;
                return super.mouseClicked(event, doubled);
            }
            for (int[] r : barArrowRects) {
                if (mx >= r[0] && mx <= r[2] && my >= r[1] && my <= r[3]) {
                    barSmooth.scrollByPixels(r[4] * barRowHeight * SmoothScroll.DEFAULT_STEP_LINES);
                    return true;
                }
            }
            if (overIndexBar(mx, my)) {
                int idx = barIndexAt(mx, my);
                if (idx >= 0 && idx < headerRowByGroup.size() && idx < visibleGroupKeys.size()) jumpToVisible(idx);
                // Track, arrows and blank/clipped space never activate a mod or a list row.
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    private boolean handleCaptureClick(MouseButtonEvent event, boolean doubled, double mx, double my) {
        int b = event.button();
        if (doubled || Util.getMillis() - captureStartMs < CAPTURE_CLICK_GUARD_MS) {
            return true;
        }
        computeOverlay();
        int[] ub = unbindRect();
        if (b == GLFW.GLFW_MOUSE_BUTTON_LEFT && capturing.canRebind()
                && mx >= ub[0] && mx <= ub[2] && my >= ub[1] && my <= ub[3]) {
            KeybindGroups.BindEntry e = capturing;
            cancelCapture();
            unbind(e);
            return true;
        }
        boolean inside = mx >= ovX && mx <= ovX + ovW && my >= ovY && my <= ovY + ovH;
        if (!inside) {
            cancelCapture();
            warn("gui.keybindoverview.capture_cancelled");
            return true;
        }
        if (capturing.source() != null) {
            List<Integer> held = new ArrayList<>(pendingCodes);
            addHeldModifiers(event.modifiers(), held);
            if (!held.isEmpty()) {
                pendingCodes.clear();
                pendingAt = 0;
                warn("gui.keybindoverview.combo_unsupported");
                return true;
            }
            KeybindGroups.BindEntry e = capturing;
            cancelCapture();
            rebind(e, InputConstants.Type.MOUSE.getOrCreate(b).getName(), 100 + b);
            return true;
        }
        warn("gui.keybindoverview.malilib_no_mouse");
        return true;
    }

    private void exitFindMode() {
        findMode = false;
        findKeys = null;
        pendingFindCodes.clear();
        pendingFindAt = 0;
        if (findButton != null) findButton.setMessage(Ui.fittedLabel(font, findLabel(), findButton.getWidth()));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        EscNavigation.Step escStep = key == GLFW.GLFW_KEY_ESCAPE
                ? EscNavigation.resolve(openToolbarMenu != null, false, capturing != null, findMode,
                        searchBox != null && searchBox.isFocused())
                : null;
        if (openToolbarMenu != null) { if (key == GLFW.GLFW_KEY_ESCAPE) closeToolbarMenus(); else if (key == GLFW.GLFW_KEY_Z && event.modifiers() != 0) { closeToolbarMenus(); performUndo(); } return true; }
        if (escStep == EscNavigation.Step.CANCEL_CAPTURE) {
            cancelCaptureImmediately();
            return true;
        }
        if (transition.tick()) return true;
        if (transition.closing()) return capturing != null && handleCaptureKey(event);
        if (capturing != null) {
            return handleCaptureKey(event);
        }
        if (key == GLFW.GLFW_KEY_Z && (event.modifiers() & 2) != 0 && !searchBox.isFocused()) {
            performUndo();
            return true;
        }
        if (findMode && !searchBox.isFocused()) {
            if (escStep == EscNavigation.Step.EXIT_FIND) {
                exitFindMode();
                rebuild(false);
                return true;
            }
            if (key != GLFW.GLFW_KEY_TAB && key != GLFW.GLFW_KEY_UNKNOWN) {
                String saveKey = InputConstants.Type.KEYSYM.getOrCreate(key).getName();
                if (KeybindGroups.isModifierKey(saveKey)) {
                    addOnce(pendingFindCodes, key);
                    pendingFindAt = Util.getMillis() + PENDING_GRACE_MS;
                    return true;
                }
                List<Integer> codes = new ArrayList<>(pendingFindCodes);
                addHeldModifiers(event.modifiers(), codes);
                addOnce(codes, key);
                commitFind(codes);
                return true;
            }
        }
        if (!searchBox.isFocused()) {
            boolean rowFocused = list.focusedIndex() >= 0;
            if (key == GLFW.GLFW_KEY_UP) {
                moveFocus(-1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_DOWN) {
                moveFocus(1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_PAGE_UP) {
                moveFocus(-Math.max(1, list.getHeight() / ITEM_HEIGHT));
                return true;
            }
            if (key == GLFW.GLFW_KEY_PAGE_DOWN) {
                moveFocus(Math.max(1, list.getHeight() / ITEM_HEIGHT));
                return true;
            }
            if (key == GLFW.GLFW_KEY_HOME) {
                setFocus(0);
                return true;
            }
            if (key == GLFW.GLFW_KEY_END) {
                setFocus(rowModel.size() - 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE) {
                if (rowFocused) {
                    activateFocused();
                    return true;
                }
            }
            // Tab only steals group jumping while a row is focused; otherwise it keeps
            // moving focus across the toolbar so the whole screen is keyboard reachable.
            if (key == GLFW.GLFW_KEY_TAB && rowFocused && !visibleGroupNames.isEmpty()) {
                int dir = (event.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1;
                int n = visibleGroupNames.size();
                jumpToVisible(Math.floorMod(currentVisibleGroup() + dir, n));
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private void commitFind(List<Integer> codes) {
        List<String> keys = new ArrayList<>(codes.size());
        for (int code : codes) {
            String name = InputConstants.Type.KEYSYM.getOrCreate(code).getName();
            if (!keys.contains(name)) keys.add(name);
        }
        findKeys = keys;
        pendingFindCodes.clear();
        pendingFindAt = 0;
        rebuild(true);
    }

    private boolean handleCaptureKey(KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_UNKNOWN) return true;
        long now = Util.getMillis();
        String saveKey = InputConstants.Type.KEYSYM.getOrCreate(key).getName();
        boolean isModifier = KeybindGroups.isModifierKey(saveKey);
        boolean isSpecial = key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE;

        if (isSpecial) {
            if (specialKey == key && now - specialAt < SPECIAL_WINDOW_MS) {
                commitCodes(List.of(key));
                return true;
            }
            specialKey = key;
            specialAt = now;
            warn("gui.keybindoverview.special_key_hint", saveKey);
            return true;
        }
        specialKey = -1;

        if (isModifier) {
            if (lastModifierCode == key && now - lastModifierAt < MODIFIER_DOUBLE_MS) {
                commitCodes(List.of(key));
                return true;
            }
            lastModifierCode = key;
            lastModifierAt = now;
            addOnce(pendingCodes, key);
            pendingAt = now + PENDING_GRACE_MS;
            return true;
        }

        boolean vanilla = capturing.source() != null;
        List<Integer> codes = new ArrayList<>(pendingCodes);
        addHeldModifiers(event.modifiers(), codes);
        if (vanilla) {
            if (!codes.isEmpty()) {
                pendingCodes.clear();
                pendingAt = 0;
                warn("gui.keybindoverview.combo_unsupported");
                return true;
            }
            commitCodes(List.of(key));
            return true;
        }

        // malilib: an entry that already has a combo must not be silently reduced to one key,
        // so the first key waits for a possible second one.
        boolean hasCombo = !capturing.extraKeys().isEmpty();
        if (!hasCombo && codes.isEmpty()) {
            commitCodes(List.of(key));
            return true;
        }
        addOnce(codes, key);
        if (hasCombo || !pendingCodes.isEmpty()) {
            pendingCodes.clear();
            pendingCodes.addAll(codes);
            pendingAt = now + PENDING_GRACE_MS;
            return true;
        }
        commitCodes(codes);
        return true;
    }

    private void commitPending() {
        List<Integer> codes = new ArrayList<>(pendingCodes);
        pendingCodes.clear();
        pendingAt = 0;
        if (capturing == null || codes.isEmpty()) return;
        // A lone modifier tap must never bind anything: binding a modifier on its own takes a
        // deliberate double press, otherwise a casual tap silently rewrites a keybind.
        boolean onlyModifiers = true;
        for (int c : codes) {
            if (!KeybindGroups.isModifierKey(InputConstants.Type.KEYSYM.getOrCreate(c).getName())) {
                onlyModifiers = false;
                break;
            }
        }
        if (onlyModifiers) {
            warn("gui.keybindoverview.modifier_not_bound");
            return;
        }
        commitCodes(codes);
    }

    private void expireSpecialKey() {
        int key = specialKey;
        specialKey = -1;
        if (capturing == null) return;
        if (key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) {
            KeybindGroups.BindEntry e = capturing;
            cancelCapture();
            restoreDefault(e);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // Capture owns the wheel before any entrance/close gate: no queued key may leak out.
        if (capturing != null) return true;
        if (openToolbarMenu != null) return true;
        if (transition.tick() || transition.closing() || inputLocked()) return true;
        if (overIndexBar(mouseX, mouseY) && !visibleGroupNames.isEmpty()) {
            barSmooth.setBounds(visibleGroupNames.size() * barRowHeight, barRowHeight * barVisibleRows);
            barSmooth.onWheel(scrollY, barRowHeight * SmoothScroll.DEFAULT_STEP_LINES);
            return true;
        }
        if (list.isMouseOver(mouseX, mouseY) && Anim.enabled() && !list.isScrollbarDragging()) {
            double cur = scrollTarget != null ? scrollTarget : list.scrollAmount();
            double next = Math.max(0, Math.min(list.maxScrollAmount(), cur - scrollY * 24));
            scrollTarget = next;
            return true;
        }
        scrollTarget = null;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** Time-based smoothing: equal elapsed time produces equal motion at any frame rate. */
    private void tickSmoothScroll() {
        long now = Util.getMillis();
        if (lastScrollFrameMs == 0L) lastScrollFrameMs = now - 16L;
        float dt = Math.min(0.05f, (now - lastScrollFrameMs) / 1000f);
        lastScrollFrameMs = now;
        if (dt <= 0f) return;
        if (list == null) return;
        if (list.isScrollbarDragging()) {
            // A drag owns the scroll position; an older wheel target must never pull it back.
            scrollTarget = null;
            return;
        }
        if (scrollTarget == null) return;
        double current = list.scrollAmount();
        double target = scrollTarget;
        double next = Anim.damp((float) current, (float) target, 22f, dt);
        if (Math.abs(next - target) < 0.2) {
            list.setScrollAmount(target);
            scrollTarget = null;
        } else {
            list.setScrollAmount(next);
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        // typing is never locked: it must keep reaching the search box during the entrance
        if (transition.closing()) return true;
        if (capturing != null || (findMode && !searchBox.isFocused())) return true;
        if (!searchBox.isFocused() && !visibleGroupNames.isEmpty()) {
            String s = event.codepointAsString().toLowerCase(Locale.ROOT);
            if (!s.isBlank()) {
                char c = s.charAt(0);
                for (int i = 0; i < visibleGroupNames.size(); i++) {
                    String dn = visibleGroupNames.get(i).toLowerCase(Locale.ROOT);
                    if (!dn.isBlank() && dn.charAt(0) == c) {
                        jumpToVisible(i);
                        return true;
                    }
                }
            }
        }
        return super.charTyped(event);
    }

    // ------------------------------------------------------------------ render

    /** One logical overlay line with its colour. */
    private record OvLine(String text, int color) {}

    private List<OvLine> overlayLines() {
        boolean isVanilla = capturing.source() != null;
        List<OvLine> lines = new ArrayList<>();
        lines.add(new OvLine(ModLanguage.get("gui.keybindoverview.capturing_title", capturing.display()), 0xFFFFFFA0));
        lines.add(new OvLine(capturing.keyText(), 0xFF66CCFF));
        lines.add(new OvLine(ModLanguage.get(isVanilla
                ? "gui.keybindoverview.capturing_hint"
                : "gui.keybindoverview.capturing_hint_kb_only"), 0xFFC8C8C8));

        List<String> conflictNames = collectConflictNames(capturing, 3);
        if (!conflictNames.isEmpty()) {
            lines.add(new OvLine(ModLanguage.get("gui.keybindoverview.conflict_with",
                    String.join(", ", conflictNames)), 0xFFFF7777));
            String free = findOneFreeKey();
            if (free != null) {
                lines.add(new OvLine(ModLanguage.get("gui.keybindoverview.suggest_free",
                        KeybindGroups.keyDisplay(free)), 0xFFA0E8A0));
            }
        } else if (isVanilla) {
            lines.add(new OvLine(ModLanguage.get("gui.keybindoverview.combo_unsupported_short"), 0xFF8A8A8A));
        }
        if (!pendingCodes.isEmpty()) {
            lines.add(new OvLine(ModLanguage.get("gui.keybindoverview.pending_keys"), 0xFFFFE066));
        }
        return lines;
    }

    private final List<FormattedCharSequence> ovWrapped = new ArrayList<>();
    private final List<Integer> ovColors = new ArrayList<>();
    private boolean ovTruncated = false;

    private void computeOverlay() {
        ovW = Math.min(390, Math.max(150, this.width - 16));
        int innerW = Math.max(60, ovW - 16);
        ovWrapped.clear();
        ovColors.clear();
        for (OvLine l : overlayLines()) {
            for (FormattedCharSequence part : this.font.split(Component.literal(l.text()), innerW)) {
                ovWrapped.add(part);
                ovColors.add(l.color());
            }
        }
        int lineH = this.font.lineHeight + 3;
        boolean unbind = capturing != null && capturing.canRebind();
        // In a very small window the content can be taller than the screen: keep only the
        // lines that fit instead of pushing the Unbind button off the bottom.
        int reserved = (unbind ? Ui.BTN_H + Ui.S8 : 0) + 2 * Ui.S8;
        int maxLines = Math.max(1, (Math.max(40, this.height - 2 * Ui.S8) - reserved) / lineH);
        ovTruncated = ovWrapped.size() > maxLines;
        while (ovWrapped.size() > maxLines) {
            ovWrapped.remove(ovWrapped.size() - 1);
            ovColors.remove(ovColors.size() - 1);
        }
        int wanted = Ui.S8 + ovWrapped.size() * lineH + (unbind ? Ui.BTN_H + Ui.S8 : 0) + Ui.S8;
        // grow with the content so wrapped lines never push into the Unbind button
        ovH = Math.min(wanted, Math.max(60, this.height - Ui.S8));
        ovX = (this.width - ovW) / 2;
        ovY = Math.max(2, Math.min(this.height - ovH - 2, this.height / 2 - ovH / 2));
        if (unbind) {
            int bw = Math.min(72, ovW - 2 * Ui.S8);
            unbindButton.setX(ovX + (ovW - bw) / 2);
            unbindButton.setY(ovY + ovH - Ui.BTN_H - Ui.S8);
            unbindButton.setWidth(bw);
        }
    }

    private int[] unbindRect() {
        return new int[]{unbindButton.getX(), unbindButton.getY(),
                unbindButton.getX() + unbindButton.getWidth(),
                unbindButton.getY() + unbindButton.getHeight()};
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        // Do not return early when the switch fires: renderBackground() has already drawn the
        // panel this frame, so bailing out leaves a blank panel for one frame.
        transition.tick();
        long now = Util.getMillis();
        if (capturing != null && pendingAt > 0 && now >= pendingAt) {
            commitPending();
        }
        if (capturing != null && specialKey != -1 && now - specialAt >= SPECIAL_WINDOW_MS) {
            expireSpecialKey();
        }
        if (findMode && pendingFindAt > 0 && now >= pendingFindAt && !pendingFindCodes.isEmpty()) {
            commitFind(new ArrayList<>(pendingFindCodes));
        }

        renderDelta = delta;
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        float v = transition.visibility();
        int tx = Ui.wideX(this.width);
        int tw = Ui.wideW(this.width);
        // Draw the toolbar band before widgets so its fill/outline never dims buttons or labels.
        Ui.toolbarBand(g, tx - 3, toolbarRow1Y - 2, tw + 6, (toolbarBottom + 2) - (toolbarRow1Y - 2), v * 0.72f);
        super.render(g, mouseX, mouseY, delta);
        tickSmoothScroll();
        renderTitle(g);
        if (toolbarRow2SplitX > 0) {
            Ui.vDivider(g, toolbarRow2SplitX, toolbarRow2Y + 3, Ui.BTN_H - 6, v);
        }
        Ui.divider(g, tx, toolbarBottom + 4, tw, v);

        int listCenterX = list.getX() + list.getWidth() / 2;
        if (visibleGroupNames.isEmpty()) {
            String msg = ModLanguage.get("gui.keybindoverview.no_results");
            int cardW = Math.min(Math.max(120, list.getWidth() - Ui.S16), 340);
            int cardH = hiddenByFilter > 0 ? 42 : 28;
            int cx = listCenterX - cardW / 2;
            int cy = list.getY() + Math.max(8, (list.getHeight() - cardH) / 2);
            Ui.innerBox(g, cx, cy, cardW, cardH, transition.visibility());
            g.drawCenteredString(this.font, clip(this.font, msg, cardW - Ui.S16),
                    listCenterX, cy + 10, Ui.TEXT_DIM);
            if (hiddenByFilter > 0) {
                String sub = ModLanguage.get("gui.keybindoverview.no_results_filtered", hiddenByFilter);
                g.drawCenteredString(this.font, clip(this.font, sub, cardW - Ui.S16),
                        listCenterX, cy + 24, Ui.TEXT_FAINT);
            }
        }
        // Hint sits cleanly in its reserved slot between toolbar divider and list top.
        if (hiddenMatched > 0) {
            g.drawCenteredString(this.font,
                    clip(this.font, ModLanguage.get("gui.keybindoverview.hidden_matched_hint", hiddenMatched),
                            Math.max(40, list.getWidth() - Ui.S8)),
                    listCenterX, baseListTop + 1, TOAST_WARN);
        } else if (hiddenUnbound > 0) {
            g.drawCenteredString(this.font,
                    clip(this.font, ModLanguage.get("gui.keybindoverview.filtered_hint", hiddenUnbound),
                            Math.max(40, list.getWidth() - Ui.S8)),
                    listCenterX, baseListTop + 1, TOAST_WARN);
        }
        renderIndexBar(g, mouseX, mouseY);
        renderFooter(g);
        renderToolbarMenus(g, mouseX, mouseY);

        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.fill(0, 0, this.width, this.height, overlay);
        }
        if (capturing == null && !transition.closing() && openToolbarMenu == null) {
            renderHoveredRowTooltip(g, mouseX, mouseY);
        }
        renderCaptureOverlay(g);
        renderMenuItemTooltip(g);
    }

    private void renderHoveredRowTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (list == null || !list.isMouseOver(mouseX, mouseY)) return;
        if (list.isScrollbarAt(mouseX, mouseY) || overIndexBar(mouseX, mouseY)) return;
        String hoveredGroupKey = null;
        for (KeybindListWidget.Row r : rowModel) {
            if (r instanceof KeybindListWidget.HeaderRow) {
                hoveredGroupKey = r.rowId().startsWith("group:") ? r.rowId().substring(6) : null;
            }
            if (r instanceof KeybindListWidget.HeaderRow hr && hr.isMouseOver(mouseX, mouseY)
                    && ("group:" + IpnAdapter.GROUP_KEY).equals(r.rowId())) {
                g.setComponentTooltipForNextFrame(this.font,
                        List.of(Component.translatable("gui.keybindoverview.ipn_customized_only")), mouseX, mouseY);
                return;
            }
            if (r instanceof KeybindListWidget.BindRow br && br.isMouseOver(mouseX, mouseY)) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(br.nameText()));
                String meta = br.modName() + " · " + br.keyText();
                if (br.conflict() == KeybindGroups.ConflictLevel.HARD) {
                    meta += " · " + ModLanguage.get("gui.keybindoverview.tooltip_conflict_hard");
                } else if (br.conflict() == KeybindGroups.ConflictLevel.POTENTIAL) {
                    meta += " · " + ModLanguage.get("gui.keybindoverview.tooltip_conflict_potential");
                } else if (br.conflict() == KeybindGroups.ConflictLevel.SOFT) {
                    meta += " · " + ModLanguage.get("gui.keybindoverview.tooltip_conflict_soft");
                }
                lines.add(Component.literal(meta).withStyle(net.minecraft.ChatFormatting.GRAY));
                if (IpnAdapter.GROUP_KEY.equals(hoveredGroupKey)) {
                    lines.add(Component.translatable("gui.keybindoverview.ipn_customized_only")
                            .withStyle(net.minecraft.ChatFormatting.GRAY));
                }
                String desc = br.description();
                if (desc != null && !desc.isBlank()) {
                    lines.add(Component.empty());
                    int wrapW = Math.min(300, Math.max(120, this.width - 40));
                    for (String para : desc.split("\n")) {
                        if (para.isBlank()) continue;
                        for (FormattedCharSequence seq : this.font.split(Component.literal(para.trim()), wrapW)) {
                            lines.add(Component.literal(CatalogGroupScreen.seqToString(seq))
                                    .withStyle(net.minecraft.ChatFormatting.GRAY));
                        }
                    }
                }
                lines.add(Component.empty());
                lines.add(ModLanguage.text(br.canRebind()
                        ? "gui.keybindoverview.tooltip_row_actions"
                        : "gui.keybindoverview.tooltip_row_actions_readonly"));
                g.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
                return;
            }
        }
    }

    private void renderTitle(GuiGraphics g) {
        float v = transition.visibility();
        String title = ModLanguage.get("gui.keybindoverview.title");
        String conf = hardConflicts > 0
                ? ModLanguage.get("gui.keybindoverview.conflict_summary", hardConflicts, hardConflictEntries)
                : "";
        int rightReserve = hintButton != null ? hintButton.getWidth() + Ui.S12 : Ui.S8;
        int availW = Math.max(80, this.width - Ui.S16 - rightReserve);
        int tw = this.font.width(title);
        int badgeW = conf.isEmpty() ? 0 : this.font.width(conf) + Ui.S8 + 2;
        if (!conf.isEmpty() && tw + Ui.S8 + badgeW > availW) {
            conf = clip(this.font, conf, Math.max(24, availW - tw - Ui.S8 - Ui.S8 - 2));
            badgeW = this.font.width(conf) + Ui.S8 + 2;
        }
        int total = tw + (badgeW > 0 ? Ui.S8 + badgeW : 0);
        int centerTarget = this.width / 2 - total / 2;
        int maxLeft = Math.max(Ui.S8, this.width - rightReserve - total);
        int x = Math.max(Ui.S8, Math.min(maxLeft, centerTarget));
        g.drawString(this.font, title, x, Ui.S8, Anim.alpha(Ui.TEXT, v), true);
        if (badgeW > 0) {
            Ui.statusBadge(g, this.font, x + tw + Ui.S8, Ui.S8 - 2, conf,
                    0x553A1418, 0xCCFF5555, Ui.HARD, v);
        }
        Ui.accentRule(g, this.width / 2, Ui.S8 + this.font.lineHeight + 3, Anim.alpha(Ui.ACCENT, v));
    }

    private void clearCachedFooterError() {
        footerErrorCode = null;
        footerErrorStartMs = 0L;
    }

    private void renderFooter(GuiGraphics g) {
        int leftX = Ui.wideX(this.width);
        int contentW = Ui.wideW(this.width);
        int maxW = Math.max(40, contentW - Ui.S8);
        int barTop = this.height - Ui.BTN_H - Ui.S8;
        int y = barTop + 5;
        Ui.divider(g, leftX, barTop - 2, contentW, transition.visibility());
        long now = Util.getMillis();
        if (toastText != null && now < toastUntil) {
            g.drawString(this.font, clip(this.font, toastText, maxW), leftX, y, toastColor, false);
            return;
        }
        boolean finding = findMode && (findKeys == null || findKeys.isEmpty());
        if (finding) {
            g.drawString(this.font, clip(this.font, ModLanguage.get("gui.keybindoverview.find_active"), maxW),
                    leftX, y, 0xFFFFFFA0, false);
            return;
        }
        String errCode = KeybindColors.lastErrorCode();
        if (errCode != null) {
            if (!errCode.equals(footerErrorCode)) { footerErrorCode = errCode; footerErrorStartMs = now; }
            g.drawString(this.font, clip(this.font,
                    ModLanguage.get("gui.keybindoverview.config_error." + footerErrorCode), maxW),
                    leftX, y, Ui.WARN, false);
            return;
        }
        if (footerErrorCode != null) clearCachedFooterError();
        int rightUsed = 0;
        if (KeybindGroups.hiddenCoexistencePairs() > 0) {
            String hid = hiddenCoexistenceLabel().getString();
            int bw = this.font.width(hid) + Ui.S8 + 2;
            Ui.statusBadge(g, this.font, leftX + contentW - bw, barTop + 2, hid,
                    0x44102836, 0x9955FFFF, 0xFF55FFFF, transition.visibility());
            rightUsed = bw + Ui.S8;
        }
        int hintMax = maxW - rightUsed;
        if (hintMax > 80) {
            String hint = ModLanguage.get("gui.keybindoverview.overview_footer_hint");
            g.drawString(this.font, clip(this.font, hint, hintMax), leftX, y, Ui.TEXT_FAINT, false);
        }
    }
    private void renderCaptureOverlay(GuiGraphics g) {
        if (capturing == null) return;
        computeOverlay();
        int cx = ovX + ovW / 2;
        long captureNow = Util.getMillis();
        float fa = Anim.easeOutCubic(Anim.progress(captureStartMs, captureNow, 140L));
        float feedback = Anim.progress(captureFeedbackUntil - 180L, captureNow, 180L);
        float shake = captureNow < captureFeedbackUntil
                ? (float) Math.sin(feedback * Math.PI * 4.0) * (1f - feedback) * 1.5f : 0f;
        float scale = 0.985f + 0.015f * fa;
        g.pose().pushMatrix();
        g.pose().translate(ovX + ovW / 2f, ovY + ovH / 2f);
        g.pose().scale(scale, scale);
        g.pose().translate(-(ovX + ovW / 2f) + shake,
                -(ovY + ovH / 2f) + (1f - fa) * 4f);

        g.fill(ovX - 1, ovY + 2, ovX + ovW + 1, ovY + ovH + 2, Anim.alpha(0x52000000, fa));
        g.fill(ovX, ovY, ovX + ovW, ovY + ovH, Anim.alpha(Ui.PANEL, fa));
        g.fill(ovX + 1, ovY + 1, ovX + ovW - 1, ovY + 2, Anim.alpha(0x20FFFFFF, fa));
        g.renderOutline(ovX, ovY, ovW, ovH,
                Anim.alpha(Ui.mix(Ui.PANEL_EDGE, captureFeedbackColor, feedback), fa));

        int y = ovY + 8;
        int lineH = this.font.lineHeight + 3;
        for (int i = 0; i < ovWrapped.size(); i++) {
            g.drawCenteredString(this.font, ovWrapped.get(i), cx, y, Anim.alpha(ovColors.get(i), fa));
            y += lineH;
        }

        if (ovTruncated) {
            g.drawString(this.font, "...", ovX + ovW - 12, ovY + 2, Anim.alpha(Ui.TEXT_FAINT, fa), false);
        }
        if (capturing.canRebind()) {
            unbindButton.render(g, lastMouseX, lastMouseY, renderDelta);
        }
        g.pose().popMatrix();
    }

    /** Draws wrapped, centred text and returns the y for the next line. */
    private int drawWrapped(GuiGraphics g, String text, int cx, int y, int maxWidth, int color, int lineH) {
        for (FormattedCharSequence line : this.font.split(Component.literal(text), Math.max(40, maxWidth))) {
            g.drawCenteredString(this.font, line, cx, y, color);
            y += lineH;
        }
        return y;
    }

    private List<String> collectConflictNames(KeybindGroups.BindEntry e, int max) {
        List<String> out = new ArrayList<>();
        if (e.unbound()) return out;
        String mySig = KeybindGroups.comboSignature(e.saveKey(), e.extraKeys());
        List<String> myKeys = e.keySet();
        String myGroupKey = null;
        for (KeybindGroups.Group g : groups) {
            if (g.entries().contains(e)) { myGroupKey = g.groupKey(); break; }
        }
        String myMod = e.functionModId() != null ? e.functionModId() : myGroupKey;
        for (KeybindGroups.Group grp : groups) {
            for (KeybindGroups.BindEntry other : grp.entries()) {
                if (other == e || other.unbound()) continue;
                boolean exact = mySig.equals(
                        KeybindGroups.comboSignature(other.saveKey(), other.extraKeys()));
                boolean shared = false;
                if (!exact) {
                    for (String k : other.keySet()) {
                        if (myKeys.contains(k)) {
                            shared = true;
                            break;
                        }
                    }
                }
                if (shared && e.modifierAware() && other.modifierAware()
                        && CoexistenceFilter.hasModifierKey(myKeys)
                        && CoexistenceFilter.hasModifierKey(other.keySet())) {
                    // Amecs differentiates complete chords only when both sides carry non-empty modifiers.
                    shared = false;
                }
                if (shared) {
                    boolean onlyModShared = true;
                    for (String k : other.keySet()) {
                        if (myKeys.contains(k) && !KeybindGroups.isModifierKey(k)) {
                            onlyModShared = false;
                            break;
                        }
                    }
                    String otherMod = other.functionModId() != null ? other.functionModId() : grp.groupKey();
                    if (!java.util.Objects.equals(myMod, otherMod)
                            && onlyModShared && (e.source() == null || e.modifierAware())
                            && (other.source() == null || other.modifierAware())) {
                        shared = false;
                    }
                }
                if (exact || shared) {
                    out.add(other.display());
                    if (out.size() >= max) return out;
                }
            }
        }
        return out;
    }

    static final Set<String> UNSUGGESTED_KEYS = Set.of(
            "key.keyboard.escape", "key.keyboard.backspace", "key.keyboard.delete",
            "key.keyboard.print.screen", "key.keyboard.scroll.lock", "key.keyboard.pause",
            "key.keyboard.caps.lock", "key.keyboard.keypad.num.lock",
            "key.keyboard.left.win", "key.keyboard.right.win", "key.keyboard.menu"
    );

    private String findOneFreeKey() {
        Set<String> used = new HashSet<>();
        for (KeybindGroups.Group grp : groups) {
            for (KeybindGroups.BindEntry e : grp.entries()) {
                if (e.unbound()) continue;
                used.add(e.saveKey());
                used.addAll(e.extraKeys());
            }
        }
        for (int ri = 1; ri < KeybindLayout.ROWS.size(); ri++) {
            for (KeybindLayout.Key k : KeybindLayout.ROWS.get(ri)) {
                if (k.isSpacer() || KeybindLayout.isModifier(k.saveKey()) || UNSUGGESTED_KEYS.contains(k.saveKey())) continue;
                if (!used.contains(k.saveKey())) return k.saveKey();
            }
        }
        for (KeybindLayout.Key k : KeybindLayout.ROWS.get(0)) {
            if (k.isSpacer() || KeybindLayout.isModifier(k.saveKey()) || UNSUGGESTED_KEYS.contains(k.saveKey())) continue;
            if (!used.contains(k.saveKey())) return k.saveKey();
        }
        return null;
    }

    private void renderIndexBar(GuiGraphics g, int mouseX, int mouseY) {
        int n = visibleGroupNames.size();
        barArrowRects.clear();
        if (n == 0) {
            barVisibleRows = 0;
            lastCurrentGroup = -1;
            hoveredBarIndex = -1;
            hoveredNameTooltipIndex = -1;
            return;
        }
        int top = list.getY();
        int bottom = list.getY() + list.getHeight();
        int arrowH = 10;
        int area = Math.max(8, bottom - top - arrowH * 2);
        // Leave comfortable vertical breathing room between adjacent mod labels.
        barRowHeight = Math.min(18, Math.max(this.font.lineHeight + 3, area / n));
        barVisibleRows = Math.max(1, area / barRowHeight);
        int maxScroll = Math.max(0, n - barVisibleRows);

        int current = currentVisibleGroup();
        // Only follow the list when the visible group actually changed, otherwise a manual
        // scroll is yanked back every frame.
        if (current != lastCurrentGroup) {
            lastCurrentGroup = current;
            barSmooth.ensureIndexVisible(Math.max(0, current), barRowHeight, barRowHeight * barVisibleRows);
        }
        barSmooth.setBounds(n * barRowHeight, barRowHeight * barVisibleRows);
        double bs = barSmooth.update(Util.getMillis());
        barScrollPos = bs;
        barY = top + arrowH;
        int barWidth = INDEX_BAR_WIDTH - 12;

        hoveredBarIndex = barIndexAt(mouseX, mouseY);
        hoveredNameTooltipIndex = (hoveredBarIndex >= 0 && hoveredBarIndex < n && this.font.width(visibleGroupNames.get(hoveredBarIndex)) > barWidth) ? hoveredBarIndex : -1;

        g.fill(barX - 4, barY - 2, barX + barWidth + 4, barY + barRowHeight * barVisibleRows + 2, 0x60141720);
        g.renderOutline(barX - 4, barY - 2, barWidth + 8, barRowHeight * barVisibleRows + 4, 0xFF2B3042);

        if (maxScroll > 0) {
            int cx = barX + barWidth / 2;
            Ui.triangle(g, cx, top + 3, false, bs > 0.5 ? Ui.TEXT : Ui.TEXT_FAINT);
            Ui.triangle(g, cx, bottom - arrowH + 4, true,
                    bs < barSmooth.maxScroll() - 0.5 ? Ui.TEXT : Ui.TEXT_FAINT);
            barArrowRects.add(new int[]{barX - 4, top, barX + barWidth + 4, top + arrowH, -1});
            barArrowRects.add(new int[]{barX - 4, bottom - arrowH, barX + barWidth + 4, bottom, 1});
        }

        long marqueeNow = Util.getMillis();
        int barStart = SmoothScroll.firstDrawnIndex(bs, barRowHeight, n);
        int barEnd = SmoothScroll.lastDrawnExclusive(bs, barRowHeight, barRowHeight * barVisibleRows, n);
        g.enableScissor(barX - 4, barY, barX + barWidth + 4, barY + barRowHeight * barVisibleRows);
        try {
        for (int idx = barStart; idx < barEnd; idx++) {
            String label = visibleGroupNames.get(idx);
            boolean active = idx == current;
            boolean hov = idx == hoveredBarIndex;
            int color = active ? Ui.ACCENT : (hov ? Ui.TEXT : Ui.TEXT_DIM);
            int rowY = SmoothScroll.rowScreenY(barY, barRowHeight, idx, bs);
            if (active) {
                g.fill(barX - 3, rowY, barX + barWidth + 3, rowY + barRowHeight, 0x2666CCFF);
                g.fill(barX - 3, rowY + 1, barX - 1, rowY + barRowHeight - 1, Ui.ACCENT);
            } else if (hov) {
                g.fill(barX - 3, rowY, barX + barWidth + 3, rowY + barRowHeight, 0x16FFFFFF);
            }
            int textY = rowY + (barRowHeight - this.font.lineHeight) / 2;
            String shown = clip(this.font, label, barWidth - 4);
            int shownW = this.font.width(shown);
            int left = barX + Math.max(0, (barWidth - shownW) / 2);
            g.drawString(this.font, shown, left, textY, color, false);
        }
        } finally { g.disableScissor(); }
        // The full-name tooltip has its own narrow center target; item clicks still use the whole row.
        int tipIdx = hoveredNameTooltipIndex >= 0 ? hoveredNameTooltipIndex : (hoveredBarIndex >= barStart && hoveredBarIndex < barEnd ? hoveredBarIndex : -1);
        if (tipIdx >= 0 && tipIdx < n) {
            String full = visibleGroupNames.get(tipIdx);
            g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(full)), mouseX, mouseY);
        }
    }

    static String clip(Font font, String s, int maxWidth) {
        if (s == null) return "";
        if (font.width(s) <= maxWidth) return s;
        String ell = "...";
        int keep = Math.max(1, maxWidth - font.width(ell));
        String cut = font.plainSubstrByWidth(s, keep);
        if (cut.endsWith("\u00A7")) cut = cut.substring(0, cut.length() - 1);
        return cut + ell;
    }


    Screen kbo$parent() { return parent; }

    private void closeToolbarMenus() {
        setToolbarButtonTooltipsSuppressed(false);
        openToolbarMenu = null;
        menuItemRects.clear();
        menuItemKeys.clear();
        menuItemActions.clear();
        menuItemTipKeys.clear();
        menuTipHover.clear();
    }

    private final List<AbstractWidget> toolbarTooltipWidgets = new ArrayList<>();
    private final Map<AbstractWidget, Tooltip> toolbarOriginalTooltips = new IdentityHashMap<>();
    private boolean toolbarTipsSuppressed = false;
    private void setToolbarButtonTooltipsSuppressed(boolean suppress) {
        if (suppress) {
            if (toolbarTipsSuppressed) return;
            if (toolbarOriginalTooltips.isEmpty()) {
                for (AbstractWidget w : toolbarTooltipWidgets) {
                    if (w != null) toolbarOriginalTooltips.put(w, ((AbstractWidgetTooltipAccessor) w).keybindOverview$getTooltipHolder().get());
                }
            }
            for (AbstractWidget w : toolbarTooltipWidgets) {
                if (w != null) w.setTooltip(null);
            }
            toolbarTipsSuppressed = true;
            return;
        }
        if (!toolbarOriginalTooltips.isEmpty()) {
            for (Map.Entry<AbstractWidget, Tooltip> entry : toolbarOriginalTooltips.entrySet()) {
                if (entry.getKey() != null) entry.getKey().setTooltip(entry.getValue());
            }
            toolbarOriginalTooltips.clear();
        }
        toolbarTipsSuppressed = false;
    }

    private void toggleToolbarMenu(String which) {
        if (which.equals(openToolbarMenu)) { closeToolbarMenus(); return; }
        closeToolbarMenus();
        MainToolbarLayout.Rect anchor;
        if ("io".equals(which)) {
            anchor = new MainToolbarLayout.Rect(ioMenuButton.getX(), ioMenuButton.getY(), ioMenuButton.getWidth(), ioMenuButton.getHeight());
            addToolbarMenuItem("gui.keybindoverview.export_snapshot", this::exportSnapshot);
            addToolbarMenuItem("gui.keybindoverview.presets_short", () -> closeTo(new ProfileScreen(this)));
            addToolbarMenuItem("gui.keybindoverview.colorblind_short", () -> {
                KeybindColors.setColorblind(!KeybindColors.isColorblind());
                rebuild(false);
            });
        } else {
            anchor = new MainToolbarLayout.Rect(groupsMenuButton.getX(), groupsMenuButton.getY(), groupsMenuButton.getWidth(), groupsMenuButton.getHeight());
            addToolbarMenuItem("gui.keybindoverview.menu_coexistence", () -> closeTo(new CoexistenceGroupWizardScreen(this, this, null, this::refreshCoexistence)));
            addToolbarMenuItem("gui.keybindoverview.menu_custom_group", () -> closeTo(CatalogGroupScreen.quickAdd(this, this, null, this::refreshCoexistence)));
        }
        int maxW = 124;
        for (String[] mk : menuItemKeys) {
            String sample = "gui.keybindoverview.colorblind_short".equals(mk[0])
                    ? Ui.toggle(KeybindColors.isColorblind()) + ModLanguage.get(mk[0])
                    : ModLanguage.get(mk[0]);
            maxW = Math.max(maxW, this.font.width(sample) + 22);
        }
        int panelRight = Math.min(width - 2, Math.max(anchor.right(), Math.max(ioMenuButton != null ? ioMenuButton.getX() + ioMenuButton.getWidth() : anchor.right(), groupsMenuButton != null ? groupsMenuButton.getX() + groupsMenuButton.getWidth() : anchor.right())));
        menuItemRects.addAll(MainToolbarLayout.popupItems(anchor, menuItemActions.size(), Ui.BTN_H, maxW, 0, width, height, panelRight));
        openToolbarMenu = which;
        setToolbarButtonTooltipsSuppressed(true);
    }
    private void addToolbarMenuItem(String labelKey, Runnable action) {
        menuItemKeys.add(new String[]{labelKey});
        menuItemActions.add(action);
        menuItemTipKeys.add(ToolbarMenuTips.tooltipKeyForLabel(labelKey));
    }

    private boolean handleToolbarMenuClick(double mx, double my, int button) {
        if (button != 0) { closeToolbarMenus(); return true; }
        if (ioMenuButton != null && mx >= ioMenuButton.getX() && mx < ioMenuButton.getX() + ioMenuButton.getWidth()
                && my >= ioMenuButton.getY() && my < ioMenuButton.getY() + ioMenuButton.getHeight()) {
            toggleToolbarMenu("io");
            return true;
        }
        if (groupsMenuButton != null && mx >= groupsMenuButton.getX() && mx < groupsMenuButton.getX() + groupsMenuButton.getWidth()
                && my >= groupsMenuButton.getY() && my < groupsMenuButton.getY() + groupsMenuButton.getHeight()) {
            toggleToolbarMenu("groups");
            return true;
        }
        for (int i = 0; i < menuItemRects.size() && i < menuItemActions.size(); i++) {
            MainToolbarLayout.Rect r = menuItemRects.get(i);
            if (mx >= r.x() && mx < r.right() && my >= r.y() && my < r.bottom()) {
                Runnable run = menuItemActions.get(i);
                closeToolbarMenus();
                run.run();
                return true;
            }
        }
        closeToolbarMenus();
        return true;
    }

    private void renderToolbarMenus(GuiGraphics g, int mouseX, int mouseY) {
        if (openToolbarMenu == null) { menuTipHover.clear(); return; }
        menuTipHover.update(true, menuItemRects, menuItemTipKeys, mouseX, mouseY);
        if (!menuItemRects.isEmpty()) {
            MainToolbarLayout.Rect first = menuItemRects.get(0);
            MainToolbarLayout.Rect last = menuItemRects.get(menuItemRects.size() - 1);
            int mx0 = first.x() - 2, my0 = first.y() - 2;
            int mx1 = first.right() + 2, my1 = last.bottom() + 2;
            g.fill(mx0 - 1, my0 + 2, mx1 + 2, my1 + 3, 0x58000000);
            g.fill(mx0, my0, mx1, my1, 0xFA161B26);
            g.renderOutline(mx0, my0, mx1 - mx0, my1 - my0, Ui.PANEL_EDGE);
            g.fill(mx0 + 1, my0 + 1, mx1 - 1, my0 + 2, 0x1AFFFFFF);
        }
        for (int i = 0; i < menuItemRects.size() && i < menuItemKeys.size(); i++) {
            MainToolbarLayout.Rect r = menuItemRects.get(i);
            boolean hov = menuTipHover.hoveredIndex() == i;
            if (hov) {
                g.fill(r.x(), r.y(), r.right(), r.bottom(), Ui.CARD_HOVER);
                g.fill(r.x(), r.y() + 2, r.x() + 2, r.bottom() - 2, Ui.ACCENT);
            }
            if (i > 0) {
                g.fill(r.x() + 6, r.y(), r.right() - 6, r.y() + 1, 0x26606A86);
            }
            String key = menuItemKeys.get(i)[0];
            String text = "gui.keybindoverview.colorblind_short".equals(key)
                    ? Ui.toggle(KeybindColors.isColorblind()) + ModLanguage.get(key)
                    : ModLanguage.get(key);
            String lbl = clip(this.font, text, r.width() - 14);
            g.drawString(this.font, lbl, r.x() + 8, r.y() + (r.height() - this.font.lineHeight) / 2,
                    hov ? 0xFFFFFFFF : Ui.TEXT, false);
        }
    }

    private void renderMenuItemTooltip(GuiGraphics g) {
        String key = menuTipHover.tooltipKey();
        int idx = menuTipHover.hoveredIndex();
        if (key == null || idx < 0 || idx >= menuItemRects.size()) return;
        MainToolbarLayout.Rect row = menuItemRects.get(idx);
        int maxTextW = Math.max(80, Math.min(280, width - 32));
        List<net.minecraft.util.FormattedCharSequence> lines =
                this.font.split(Component.literal(ModLanguage.get(key)), maxTextW);
        int textW = 0;
        for (var seq : lines) textW = Math.max(textW, this.font.width(seq));
        int tipW = Math.min(width - 8, textW + 14);
        int lineStep = this.font.lineHeight + 2;
        int tipH = Math.min(height - 8, lines.size() * lineStep + 10);
        MainToolbarLayout.Rect menuBox = menuItemRects.isEmpty() ? null : new MainToolbarLayout.Rect(
                menuItemRects.get(0).x(), menuItemRects.get(0).y(),
                menuItemRects.get(0).width(), menuItemRects.get(menuItemRects.size() - 1).bottom() - menuItemRects.get(0).y());
        MainToolbarLayout.Rect r = MainToolbarLayout.itemTooltipRect(width, height, tipW, tipH, row, menuBox);
        g.fill(r.x() + 1, r.y() + 2, r.right() + 2, r.bottom() + 2, 0x52000000);
        g.fill(r.x(), r.y(), r.right(), r.bottom(), 0xF5121620);
        g.renderOutline(r.x(), r.y(), r.width(), r.height(), Ui.PANEL_EDGE);
        int y = r.y() + 5;
        int maxLines = Math.max(1, (r.height() - 8) / lineStep);
        for (int i = 0; i < Math.min(lines.size(), maxLines); i++) {
            g.drawString(this.font, lines.get(i), r.x() + 7, y, 0xFFE8E8E8, false);
            y += lineStep;
        }
    }}

package com.keybindoverview;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.class_1074;
import net.minecraft.class_11905;
import net.minecraft.class_11908;
import net.minecraft.class_11909;
import net.minecraft.class_156;
import net.minecraft.class_2561;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_3675;
import net.minecraft.class_4185;
import net.minecraft.class_437;
import net.minecraft.class_5481;

/**
 * The list view: every keybinding grouped by owning mod, with search, filters,
 * press-to-find, rebind capture, undo, snapshot export/import and named presets.
 */
public class KeybindOverviewScreen extends class_437 {

    private static final int INDEX_BAR_WIDTH = 56;
    private static final int ITEM_HEIGHT = 18;
    private static final int TRANSITION_MS = 220;
    /** Ignores the click that opened a capture, so a double click cannot rebind. */
    private static final long CAPTURE_CLICK_GUARD_MS = 350;
    /** How long a pending key waits for a second key before it is committed alone. */
    private static final long PENDING_GRACE_MS = 700;
    /** Esc / Backspace / Delete must be pressed twice to be bound; otherwise they act. */
    private static final long SPECIAL_WINDOW_MS = 1200;
    /** A modifier must be pressed twice to be bound on its own. */
    private static final long MODIFIER_DOUBLE_MS = 1200;
    private static final int UNDO_LIMIT = 50;

    private static final int TOAST_OK = 0xFFA0E8A0;
    private static final int TOAST_WARN = 0xFFFFD97A;
    private static final int TOAST_FAIL = 0xFFFF7777;

    private final class_437 parent;
    private class_342 searchBox;
    private class_4185 findButton;
    private class_4185 hideUnboundButton;
    private class_4185 undoButton;
    private class_4185 colorblindButton;
    private KeybindListWidget list;
    private int rowWidth = 100;
    private int barX;
    private int barY;
    private int barRowHeight = 14;
    private int barScroll = 0;
    private int barVisibleRows = 0;
    private int lastCurrentGroup = -1;
    private final List<int[]> barArrowRects = new ArrayList<>();
    private int hoveredBarIndex = -1;
    private long openMs;
    private boolean entryAnimStarted = false;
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
    private int toastColor = TOAST_OK;
    private long toastUntil = 0;

    private record UndoAction(class_304 vanilla, String oldVanillaKey, Object malilib, String oldMalilibStr) {}
    private static final Deque<List<UndoAction>> UNDO_STACK = new ArrayDeque<>();
    private static List<UndoAction> openBatch = null;

    private List<KeybindGroups.Group> groups = List.of();
    private final List<Integer> headerRowByGroup = new ArrayList<>();
    private final List<String> visibleGroupNames = new ArrayList<>();
    private List<KeybindListWidget.Row> rowModel = new ArrayList<>();
    private String focusedRowId = null;
    private String flashId = null;
    private long flashUntil = 0;
    private Double scrollTarget = null;
    private int hiddenUnbound = 0;
    private int hiddenByFilter = 0;
    private List<String> internalKeyMods = List.of();
    private int hardConflicts = 0;
    private boolean rtl = false;
    private String lastRebuildKey = null;

    private int ovW;
    private int ovH;
    private int ovX;
    private int ovY;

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

    public KeybindOverviewScreen(class_437 parent) {
        this(parent, null);
    }

    public KeybindOverviewScreen(class_437 parent, String initialFindKey) {
        super(class_2561.method_43471("gui.keybindoverview.title"));
        this.parent = parent;
        this.initialFindKey = initialFindKey;
        if (initialFindKey != null && !initialFindKey.isBlank()) {
            this.findMode = true;
            this.findKeys = List.of(initialFindKey);
        }
    }

    private static boolean isRtlLanguage() {
        try {
            String lang = class_310.method_1551().method_1526().method_4669();
            if (lang == null) return false;
            return lang.startsWith("ar") || lang.startsWith("he") || lang.startsWith("fa")
                    || lang.startsWith("ur") || lang.startsWith("yi");
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    protected void method_25426() {
        groups = KeybindGroups.collect(this.field_22787);
        openMs = class_156.method_658();
        if (!entryAnimStarted) {
            // once per screen instance - a resize must not replay the row stagger
            entryAnimStarted = true;
            KeybindListWidget.startEntryAnimation();
        }
        rtl = isRtlLanguage();
        internalKeyMods = KeybindGroups.loadedInternalKeyMods(KeybindGroups.modContainersById());
        hardConflicts = countHardConflicts();

        int avail = Math.max(160, this.field_22789 - 16);
        int longestFilter = 0;
        for (String key : new String[]{"gui.keybindoverview.filter_all", "gui.keybindoverview.filter_default",
                "gui.keybindoverview.filter_modified", "gui.keybindoverview.filter_conflicts",
                "gui.keybindoverview.filter_potential"}) {
            longestFilter = Math.max(longestFilter, this.field_22793.method_1727(class_1074.method_4662(key)));
        }
        int buttonW = Math.min(Math.max(54, longestFilter + 12), Math.max(54, avail / 3));
        int searchW = Math.max(60, Math.min(280, avail - buttonW * 2 - 16));
        int groupW = searchW + buttonW * 2 + 16;
        int startX = Math.max(8, (this.field_22789 - groupW) / 2);
        searchBox = new class_342(this.field_22793, startX, 24, searchW, 18, class_2561.method_43473());
        searchBox.method_47404(class_2561.method_43471("gui.keybindoverview.search_hint"));
        searchBox.method_1880(80);
        searchBox.method_1852(initialFindKey != null ? "" : SessionState.searchQuery);
        searchBox.method_1863(s -> {
            if (initialFindKey == null || !s.isEmpty()) {
                SessionState.searchQuery = s;
            }
            SessionState.pinned.clear(); // a regroup pin only belongs to the search it was made in
            rebuild(false);
        });
        method_37063(searchBox);

        method_37063(class_4185.method_46430(filterLabel(), b -> {
            SessionState.filterMode = (SessionState.filterMode + 1) % 5;
            SessionState.pinned.clear();
            b.method_25355(filterLabel());
            rebuild(false);
        }).method_46434(startX + searchW + 8, 24, buttonW, 18).method_46431());

        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.view_keyboard"),
                b -> closeTo(new KeybindKeyboardScreen(this)))
                .method_46434(startX + searchW + buttonW + 16, 24, buttonW, 18).method_46431());

        // Row 2: labels are short on purpose - a long label was truncated at guiScale 2.
        String[] labels = {
                class_1074.method_4662("gui.keybindoverview.find_key"),
                class_1074.method_4662("gui.keybindoverview.hide_unbound"),
                class_1074.method_4662("gui.keybindoverview.undo"),
                class_1074.method_4662("gui.keybindoverview.export_short"),
                class_1074.method_4662("gui.keybindoverview.presets_short"),
                class_1074.method_4662("gui.keybindoverview.colorblind_short")
        };
        int gap = 4;
        int count = labels.length;
        int maxRow2 = Math.max(180, this.field_22789 - 16);
        int[] w = new int[count];
        int sum = gap * (count - 1);
        for (int i = 0; i < count; i++) {
            w[i] = Math.max(28, this.field_22793.method_1727(labels[i]) + 10);
            sum += w[i];
        }
        if (sum > maxRow2) {
            float scale = (float) (maxRow2 - gap * (count - 1)) / (float) (sum - gap * (count - 1));
            for (int i = 0; i < count; i++) w[i] = Math.max(24, (int) (w[i] * scale));
        }
        int x2 = startX;
        findButton = class_4185.method_46430(findLabel(), b -> {
            findMode = !findMode;
            if (!findMode) {
                findKeys = null;
                pendingFindCodes.clear();
                pendingFindAt = 0;
            }
            b.method_25355(findLabel());
            rebuild(false);
        }).method_46434(x2, 46, w[0], 16).method_46431();
        method_37063(findButton);
        x2 += w[0] + gap;
        hideUnboundButton = class_4185.method_46430(hideUnboundLabel(), b -> {
            SessionState.hideUnbound = !SessionState.hideUnbound;
            SessionState.forceShow.clear();
            SessionState.pinned.clear();
            b.method_25355(hideUnboundLabel());
            rebuild(false);
        }).method_46434(x2, 46, w[1], 16).method_46431();
        method_37063(hideUnboundButton);
        x2 += w[1] + gap;
        undoButton = class_4185.method_46430(undoLabel(), b -> performUndo())
                .method_46434(x2, 46, w[2], 16).method_46431();
        undoButton.field_22763 = !UNDO_STACK.isEmpty();
        method_37063(undoButton);
        x2 += w[2] + gap;
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.export_short"),
                b -> exportSnapshot()).method_46434(x2, 46, w[3], 16).method_46431());
        x2 += w[3] + gap;
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.presets_short"),
                b -> closeTo(new ProfileScreen(this))).method_46434(x2, 46, w[4], 16).method_46431());
        x2 += w[4] + gap;
        colorblindButton = class_4185.method_46430(colorblindLabel(), b -> {
            KeybindColors.setColorblind(!KeybindColors.isColorblind());
            b.method_25355(colorblindLabel());
            rebuild(false);
        }).method_46434(x2, 46, w[5], 16).method_46431();
        method_37063(colorblindButton);

        int listTop = 68;
        int listWidth = Math.max(120, this.field_22789 - INDEX_BAR_WIDTH);
        int listHeight = Math.max(20, this.field_22790 - listTop - 30);
        list = new KeybindListWidget(this.field_22787, listWidth, listHeight, listTop, ITEM_HEIGHT);
        list.setRtl(rtl);
        method_37063(list);
        rowWidth = list.method_25322();
        barX = rtl ? 6 : this.field_22789 - INDEX_BAR_WIDTH + 6;
        // A brand-new widget has no rows - never let the rebuild cache skip filling it.
        lastRebuildKey = null;
        rebuild(false);
    }

    @Override
    public void method_25410(int width, int height) {
        String q = searchBox != null ? searchBox.method_1882() : "";
        super.method_25410(width, height);
        searchBox.method_1852(q);
    }

    /** Plays the exit animation, then swaps - only if this screen is still the active one. */
    private void closeTo(class_437 target) {
        if (transition.closing()) return;
        transition.startClose(() -> {
            if (this.field_22787 != null && this.field_22787.field_1755 == this) {
                this.field_22787.method_1507(target);
            }
        });
    }

    @Override
    public void method_25419() {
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
            flashUntil = class_156.method_658() + 2500;
        }
        groups = KeybindGroups.collect(this.field_22787);
        hardConflicts = countHardConflicts();
        rebuild(true);
    }

    private int countHardConflicts() {
        // count colliding key signatures, not entries - one pair must not read as two
        return KeybindGroups.countHardConflictSignatures(groups);
    }

    // ------------------------------------------------------------------ toasts

    private static String tr(String key, Object... args) {
        return args.length == 0 ? class_1074.method_4662(key) : class_2561.method_43469(key, args).getString();
    }

    private void toast(String key, Object... args) {
        toastText = tr(key, args);
        toastColor = TOAST_OK;
        toastUntil = class_156.method_658() + 3500;
    }

    private void warn(String key, Object... args) {
        toastText = tr(key, args);
        toastColor = TOAST_WARN;
        toastUntil = class_156.method_658() + 4500;
    }

    private void fail(String key, Object... args) {
        toastText = tr(key, args);
        toastColor = TOAST_FAIL;
        toastUntil = class_156.method_658() + 5000;
    }

    // ------------------------------------------------------------------ model

    /** One entry that survived filtering, with how well it matched. */
    private record Cand(KeybindGroups.Group group, KeybindGroups.BindEntry entry,
                        int quality, boolean groupMatches) {}

    private void rebuild(boolean keepScroll) {
        String q = searchBox.method_1882();
        boolean queryActive = !q.trim().isEmpty();
        boolean findActive = findMode && findKeys != null && !findKeys.isEmpty();
        String rebuildKey = q + "|" + findActive + "|" + findKeys + "|" + SessionState.filterMode
                + "|" + SessionState.hideUnbound + "|" + SessionState.collapsed.size()
                + "|" + SessionState.forceShow.size() + "|" + SessionState.pinned.size()
                + "|" + groups.size() + "|" + groups.hashCode();
        if (!keepScroll && rebuildKey.equals(lastRebuildKey)) return;
        lastRebuildKey = rebuildKey;

        double oldScroll = list.method_44387();
        scrollTarget = null;
        headerRowByGroup.clear();
        visibleGroupNames.clear();
        hiddenUnbound = 0;
        hiddenByFilter = 0;

        boolean narrowing = findActive || queryActive || SessionState.filterMode != 0;

        List<Cand> cands = new ArrayList<>();
        boolean anyStrong = false;
        for (KeybindGroups.Group g : groups) {
            boolean groupMatches = !findActive && SearchUtil.matchesGroup(q, g);
            for (KeybindGroups.BindEntry e : g.entries()) {
                int quality = findActive
                        ? (matchesFind(e) ? 2 : 0)
                        : SearchUtil.entryQuality(q, e, g);
                boolean pinned = SessionState.pinned.contains(e.id());

                boolean wanted = pinned || (findActive
                        ? quality > 0
                        : (filterAccepts(e) && (groupMatches || quality > 0)));
                if (!wanted) {
                    hiddenByFilter++;
                    continue;
                }
                // "Hide unbound" must not swallow an entry the query actually asked for.
                boolean hide = SessionState.hideUnbound && e.unbound() && !findActive && !pinned
                        && !groupMatches && !(queryActive && quality > 0)
                        && !SessionState.forceShow.contains(e.id());
                if (hide) {
                    hiddenUnbound++;
                    continue;
                }
                if (quality == 2) anyStrong = true;
                cands.add(new Cand(g, e, quality, groupMatches));
            }
        }

        // Weak matches (e.g. the generic word "macro") are kept but always ranked last, so
        // nothing is silently dropped while the real matches stay on top.
        Map<KeybindGroups.Group, List<Cand>> byGroup = new java.util.LinkedHashMap<>();
        for (Cand c : cands) {
            byGroup.computeIfAbsent(c.group(), k -> new ArrayList<>()).add(c);
        }

        List<KeybindListWidget.Row> rows = new ArrayList<>();
        for (KeybindGroups.Group g : groups) {
            List<Cand> list = byGroup.get(g);
            String dn = g.displayName();
            boolean groupMatches = !findActive && SearchUtil.matchesGroup(q, g);
            if ((list == null || list.isEmpty()) && !groupMatches) continue;

            int totalBound = 0;
            for (KeybindGroups.BindEntry e : g.entries()) {
                if (!e.unbound()) totalBound++;
            }
            int totalShown = list == null ? 0 : list.size();

            // exact / prefix matches first, partial ones after
            if (list != null && queryActive && list.size() > 1) {
                String lq = q.trim().toLowerCase(Locale.ROOT);
                list.sort((a, b) -> Integer.compare(score(b, lq), score(a, lq)));
            }

            boolean isCollapsed = SessionState.collapsed.contains(g.groupKey()) && !narrowing;
            List<KeybindListWidget.Row> groupRows = new ArrayList<>();
            if (list != null && !isCollapsed) {
                for (Cand c : list) groupRows.add(makeBindRow(c.entry()));
            }
            String countText;
            if (narrowing) {
                countText = " (" + totalShown + ")";
            } else if (totalBound < g.entries().size()) {
                countText = " (" + totalBound + "/" + g.entries().size() + ")";
            } else {
                countText = " (" + g.entries().size() + ")";
            }
            addGroup(rows, dn + countText, dn, 0xFFFFFFA0, groupRows, g.groupKey(), isCollapsed);
        }

        rowModel = rows;
        this.list.setRows(rows);
        restoreFocus();
        if (keepScroll) this.list.method_44382(oldScroll);
    }

    private static int score(Cand c, String lq) {
        String d = c.entry().display().toLowerCase(Locale.ROOT);
        int s = c.quality() * 10;
        if (d.equals(lq)) s += 6;
        else if (d.startsWith(lq)) s += 4;
        else if (d.contains(lq)) s += 2;
        return s;
    }

    private void addGroup(List<KeybindListWidget.Row> rows, String headerText, String groupDisplayName,
                          int headerColor, List<KeybindListWidget.Row> groupRows,
                          String groupKey, boolean collapsedHere) {
        headerRowByGroup.add(rows.size());
        visibleGroupNames.add(groupDisplayName);
        rows.add(new KeybindListWidget.HeaderRow(headerText, headerColor, rowWidth, groupKey,
                collapsedHere, this::toggleCollapse));
        rows.addAll(groupRows);
    }

    private void toggleCollapse(String groupKey) {
        if (!SessionState.collapsed.remove(groupKey)) SessionState.collapsed.add(groupKey);
        rebuild(true);
    }

    private KeybindListWidget.BindRow makeBindRow(KeybindGroups.BindEntry e) {
        int keyColor;
        String badge = null;
        int badgeColor = 0;
        if (e.unbound()) {
            keyColor = 0xFF5A5A5A;
        } else if (e.conflict() == KeybindGroups.ConflictLevel.HARD) {
            keyColor = 0xFFFF5555;
            badge = "!";
            badgeColor = 0xFFFF5555;
        } else if (e.conflict() == KeybindGroups.ConflictLevel.POTENTIAL) {
            keyColor = 0xFFFFA94D;
            badge = "?";
            badgeColor = 0xFFFFA94D;
        } else if (e.conflict() == KeybindGroups.ConflictLevel.SOFT) {
            keyColor = 0xFFB0B0B0;
            badge = "~";
            badgeColor = 0xFFB0B0B0;
        } else if (Boolean.FALSE.equals(e.isDefault())) {
            keyColor = 0xFFFFD97A;
            badge = "*"; // not colour-only: modified entries get a marker too
            badgeColor = 0xFFFFD97A;
        } else {
            keyColor = 0xFFE0E0E0;
        }
        int nameColor = 0xFFE8E8E8;
        if (e.id().equals(flashId) && class_156.method_658() < flashUntil) {
            nameColor = 0xFFFFFF66; // freshly regrouped entry
        }
        KeybindListWidget.BindRow row = new KeybindListWidget.BindRow(
                e.display(), e.keyText(), nameColor, keyColor, rowWidth,
                e.canRebind() ? v -> startCapture(e) : v -> showReadOnlyHint(), badge, badgeColor);
        row.setRowId(e.id());
        row.setRawName(e.rawName());
        return row;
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

    private class_2561 filterLabel() {
        return switch (SessionState.filterMode) {
            case 1 -> class_2561.method_43471("gui.keybindoverview.filter_default");
            case 2 -> class_2561.method_43471("gui.keybindoverview.filter_modified");
            case 3 -> class_2561.method_43471("gui.keybindoverview.filter_conflicts");
            case 4 -> class_2561.method_43471("gui.keybindoverview.filter_potential");
            default -> class_2561.method_43471("gui.keybindoverview.filter_all");
        };
    }

    private class_2561 hideUnboundLabel() {
        return class_2561.method_43470((SessionState.hideUnbound ? "\u25CF " : "")
                + class_1074.method_4662("gui.keybindoverview.hide_unbound"));
    }

    private class_2561 undoLabel() {
        return class_2561.method_43471("gui.keybindoverview.undo");
    }

    private class_2561 colorblindLabel() {
        return class_2561.method_43470(class_1074.method_4662("gui.keybindoverview.colorblind_short")
                + (KeybindColors.isColorblind() ? " \u2713" : ""));
    }

    // ------------------------------------------------------------------ undo

    void recordUndo(KeybindGroups.BindEntry e) {
        UndoAction action;
        if (e.source() != null) {
            action = new UndoAction(e.source(), e.source().method_1428(), null, null);
        } else if (e.liveHotkey() != null) {
            action = new UndoAction(null, null, e.liveHotkey(),
                    MalilibCompat.getHotkeyStringValue(e.liveHotkey()));
        } else {
            return;
        }
        if (openBatch != null) openBatch.add(action);
        else pushUndo(List.of(action));
    }

    private static void pushUndo(List<UndoAction> batch) {
        if (batch.isEmpty()) return;
        UNDO_STACK.push(batch);
        while (UNDO_STACK.size() > UNDO_LIMIT) UNDO_STACK.removeLast();
    }

    void beginUndoBatch() {
        if (openBatch == null) openBatch = new ArrayList<>();
    }

    void endUndoBatch() {
        List<UndoAction> batch = openBatch;
        openBatch = null;
        if (batch != null) pushUndo(batch);
    }

    private void performUndo() {
        if (UNDO_STACK.isEmpty()) return;
        List<UndoAction> batch = UNDO_STACK.pop();
        boolean vanillaTouched = false;
        boolean failed = false;
        // revert in reverse so overlapping changes unwind correctly
        for (int i = batch.size() - 1; i >= 0; i--) {
            UndoAction act = batch.get(i);
            try {
                if (act.vanilla() != null) {
                    act.vanilla().method_1422(class_3675.method_15981(act.oldVanillaKey()));
                    vanillaTouched = true;
                } else if (act.malilib() != null) {
                    if (!MalilibCompat.setHotkeyStringValue(act.malilib(), act.oldMalilibStr())) failed = true;
                }
            } catch (Throwable t) {
                failed = true;
            }
        }
        if (vanillaTouched) {
            try {
                class_304.method_1426();
                this.field_22787.field_1690.method_1640();
            } catch (Throwable ignored) {
                // best effort
            }
        }
        if (undoButton != null) undoButton.field_22763 = !UNDO_STACK.isEmpty();
        refreshModel();
        if (failed) fail("gui.keybindoverview.undo_failed");
        else toast("gui.keybindoverview.undo_done", batch.size());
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

    private class_2561 findLabel() {
        return class_2561.method_43470((findMode ? "\u25CF " : "") + class_1074.method_4662("gui.keybindoverview.find_key"));
    }

    // ------------------------------------------------------------------ rebind

    private void startCapture(KeybindGroups.BindEntry e) {
        capturing = e;
        captureStartMs = class_156.method_658();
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
        if (e.source() != null && newSaveKey.equals(e.source().method_1428())) {
            cancelCapture();
            return;
        }
        if (e.liveHotkey() != null && e.extraKeys().isEmpty() && newSaveKey.equals(e.saveKey())) {
            cancelCapture();
            return;
        }
        recordUndo(e);
        boolean ok = true;
        if (e.source() != null) {
            class_304 km = e.source();
            class_3675.class_306 key = class_3675.method_15981(newSaveKey);
            km.method_1422(key.equals(class_3675.field_16237) ? km.method_1429() : key);
            class_304.method_1426();
            this.field_22787.field_1690.method_1640();
        } else if (e.liveHotkey() != null && rawCode >= 0) {
            ok = MalilibCompat.rebindLive(e.liveHotkey(), rawCode);
        }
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
                && class_3675.class_307.field_1668.method_1447(codes.get(0)).method_1441().equals(e.saveKey())) {
            return; // same single key - nothing to undo
        }
        recordUndo(e);
        int[] arr = new int[codes.size()];
        for (int i = 0; i < codes.size(); i++) arr[i] = codes.get(i);
        boolean ok = MalilibCompat.rebindLiveCombo(e.liveHotkey(), arr);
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
            rebind(e, class_3675.class_307.field_1668.method_1447(code).method_1441(), code);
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
        recordUndo(e);
        boolean ok = true;
        if (e.source() != null) {
            e.source().method_1422(e.source().method_1429());
            class_304.method_1426();
            this.field_22787.field_1690.method_1640();
        } else if (e.liveHotkey() != null) {
            ok = MalilibCompat.restoreDefaultLive(e.liveHotkey());
        }
        refreshModel();
        if (ok) toast("gui.keybindoverview.reset_done", e.display());
        else fail("gui.keybindoverview.reset_failed", e.display());
    }

    private void unbind(KeybindGroups.BindEntry e) {
        recordUndo(e);
        boolean ok = true;
        if (e.source() != null) {
            e.source().method_1422(class_3675.field_16237);
            class_304.method_1426();
            this.field_22787.field_1690.method_1640();
        } else if (e.liveHotkey() != null) {
            ok = MalilibCompat.unbindLive(e.liveHotkey());
        }
        // Keep the row on screen even while "hide unbound" is on.
        SessionState.forceShow.add(e.id());
        refreshModel();
        if (!ok) fail("gui.keybindoverview.unbind_failed", e.display());
        else toast("gui.keybindoverview.unbind_done", e.display());
    }

    private void refreshModel() {
        KeybindGroups.invalidate();
        groups = KeybindGroups.collect(this.field_22787);
        hardConflicts = countHardConflicts();
        rebuild(true);
    }

    // ------------------------------------------------------------------ snapshots / presets

    void exportSnapshot() {
        try {
            var f = KeybindSnapshots.exportSnapshot(this.field_22787, groups);
            toast("gui.keybindoverview.exported", KeybindSnapshots.displayName(f));
        } catch (Throwable t) {
            // Never surface the raw exception: it contains absolute paths.
            fail("gui.keybindoverview.export_failed", t.getClass().getSimpleName());
        }
    }

    KeybindSnapshots.ApplyResult importSnapshot() {
        var res = KeybindSnapshots.applyBest(this.field_22787, groups,
                KeybindSnapshots.importCandidates(), undoSink);
        refreshModel();
        if (!res.ok()) {
            fail("gui.keybindoverview.import_failed." + res.errorCode());
        } else if (res.applied() == 0 || res.failed() > 0) {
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
            String safe = KeybindSnapshots.saveProfile(this.field_22787, groups, name);
            toast("gui.keybindoverview.preset_saved", safe);
            return safe;
        } catch (Throwable t) {
            fail("gui.keybindoverview.preset_save_failed", t.getClass().getSimpleName());
            return null;
        }
    }

    KeybindSnapshots.ApplyResult loadProfile(String name) {
        var f = KeybindSnapshots.profileDir().resolve(name + ".json");
        var res = KeybindSnapshots.apply(this.field_22787, groups, f, undoSink);
        refreshModel();
        if (!res.ok()) {
            fail("gui.keybindoverview.import_failed." + res.errorCode());
        } else {
            toast("gui.keybindoverview.preset_loaded", name, res.applied(),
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
        double scroll = list.method_44387();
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
        list.method_44382(Math.min(target, Math.max(0, list.method_44390())));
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
        double target = index * (double) ITEM_HEIGHT;
        double scroll = list.method_44387();
        int viewH = list.method_25364();
        if (target < scroll) {
            list.method_44382(target);
        } else if (target + ITEM_HEIGHT > scroll + viewH) {
            list.method_44382(Math.min(target + ITEM_HEIGHT - viewH, list.method_44390()));
        }
    }

    private void activateFocused() {
        int i = list.focusedIndex();
        if (i < 0 || i >= rowModel.size()) return;
        rowModel.get(i).activate();
    }

    private boolean overIndexBar(double mouseX, double mouseY) {
        return mouseX >= barX - 4 && mouseX < barX + INDEX_BAR_WIDTH - 8
                && mouseY >= barY - 12 && mouseY < barY + barRowHeight * barVisibleRows + 12;
    }

    private int barIndexAt(double mouseY) {
        int i = (int) ((mouseY - barY) / barRowHeight);
        int idx = i + barScroll;
        return (i >= 0 && i < barVisibleRows && idx >= 0 && idx < visibleGroupNames.size()) ? idx : -1;
    }

    // ------------------------------------------------------------------ events

    @Override
    public boolean method_25402(class_11909 event, boolean doubled) {
        if (transition.tick()) return true;
        if (transition.closing()) return true;
        // Rows and the index bar are still moving during the entrance - ignore clicks so a
        // hit never lands on a position the player cannot see yet.
        if (Anim.enabled() && transition.visibility() < 0.999f) return true;
        double mx = event.comp_4798();
        double my = event.comp_4799();
        if (capturing != null) {
            return handleCaptureClick(event, doubled, mx, my);
        }
        if (findMode && !searchBox.method_25370()) {
            boolean overToolbar = false;
            for (var child : this.method_25396()) {
                if (child != list && child.method_25405(mx, my)) {
                    overToolbar = true;
                    if (child != findButton) {
                        exitFindMode();
                    }
                    break;
                }
            }
            if (!overToolbar && !overIndexBar(mx, my)) {
                findKeys = List.of(class_3675.class_307.field_1672.method_1447(event.method_74245()).method_1441());
                pendingFindCodes.clear();
                pendingFindAt = 0;
                rebuild(true);
                return true;
            }
        }
        if (event.method_74245() == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            // Middle click a bind row to move it to another group.
            for (KeybindListWidget.Row r : rowModel) {
                if (r instanceof KeybindListWidget.BindRow br && br.isMouseOver(mx, my)) {
                    closeTo(new GroupPickerScreen(this, br.rawName(), br.nameText(), br.rowId()));
                    return true;
                }
            }
        }
        if (event.method_74245() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int[] r : barArrowRects) {
                if (mx >= r[0] && mx <= r[2] && my >= r[1] && my <= r[3]) {
                    barScroll += r[4];
                    return true;
                }
            }
            if (overIndexBar(mx, my)) {
                int idx = barIndexAt(my);
                if (idx >= 0) {
                    jumpToVisible(idx);
                    return true;
                }
            }
        }
        return super.method_25402(event, doubled);
    }

    private boolean handleCaptureClick(class_11909 event, boolean doubled, double mx, double my) {
        int b = event.method_74245();
        if (doubled || class_156.method_658() - captureStartMs < CAPTURE_CLICK_GUARD_MS) {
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
            addHeldModifiers(event.comp_4797(), held);
            if (!held.isEmpty()) {
                pendingCodes.clear();
                pendingAt = 0;
                warn("gui.keybindoverview.combo_unsupported");
                return true;
            }
            KeybindGroups.BindEntry e = capturing;
            cancelCapture();
            rebind(e, class_3675.class_307.field_1672.method_1447(b).method_1441(), 100 + b);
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
        if (findButton != null) findButton.method_25355(findLabel());
    }

    @Override
    public boolean method_25404(class_11908 event) {
        if (transition.tick()) return true;
        if (transition.closing()) return true;
        if (Anim.enabled() && transition.visibility() < 0.999f) return true;
        int key = event.comp_4795();
        if (capturing != null) {
            return handleCaptureKey(event);
        }
        if (findMode && !searchBox.method_25370()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                exitFindMode();
                rebuild(false);
                return true;
            }
            if (key != GLFW.GLFW_KEY_TAB && key != GLFW.GLFW_KEY_UNKNOWN) {
                String saveKey = class_3675.class_307.field_1668.method_1447(key).method_1441();
                if (KeybindGroups.isModifierKey(saveKey)) {
                    addOnce(pendingFindCodes, key);
                    pendingFindAt = class_156.method_658() + PENDING_GRACE_MS;
                    return true;
                }
                List<Integer> codes = new ArrayList<>(pendingFindCodes);
                addHeldModifiers(event.comp_4797(), codes);
                addOnce(codes, key);
                commitFind(codes);
                return true;
            }
        }
        if (!searchBox.method_25370()) {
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
                moveFocus(-Math.max(1, list.method_25364() / ITEM_HEIGHT));
                return true;
            }
            if (key == GLFW.GLFW_KEY_PAGE_DOWN) {
                moveFocus(Math.max(1, list.method_25364() / ITEM_HEIGHT));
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
                int dir = (event.comp_4797() & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1;
                int n = visibleGroupNames.size();
                jumpToVisible(Math.floorMod(currentVisibleGroup() + dir, n));
                return true;
            }
        }
        return super.method_25404(event);
    }

    private void commitFind(List<Integer> codes) {
        List<String> keys = new ArrayList<>(codes.size());
        for (int code : codes) {
            String name = class_3675.class_307.field_1668.method_1447(code).method_1441();
            if (!keys.contains(name)) keys.add(name);
        }
        findKeys = keys;
        pendingFindCodes.clear();
        pendingFindAt = 0;
        rebuild(true);
    }

    private boolean handleCaptureKey(class_11908 event) {
        int key = event.comp_4795();
        if (key == GLFW.GLFW_KEY_UNKNOWN) return true;
        long now = class_156.method_658();
        String saveKey = class_3675.class_307.field_1668.method_1447(key).method_1441();
        boolean isModifier = KeybindGroups.isModifierKey(saveKey);
        boolean isSpecial = key == GLFW.GLFW_KEY_ESCAPE
                || key == GLFW.GLFW_KEY_BACKSPACE
                || key == GLFW.GLFW_KEY_DELETE;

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
        addHeldModifiers(event.comp_4797(), codes);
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
            if (!KeybindGroups.isModifierKey(class_3675.class_307.field_1668.method_1447(c).method_1441())) {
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
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            cancelCapture();
            warn("gui.keybindoverview.capture_cancelled");
        } else if (key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) {
            KeybindGroups.BindEntry e = capturing;
            cancelCapture();
            restoreDefault(e);
        }
    }

    @Override
    public boolean method_25401(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (transition.closing() || (Anim.enabled() && transition.visibility() < 0.999f)) return true;
        if (overIndexBar(mouseX, mouseY) && !visibleGroupNames.isEmpty()) {
            barScroll += scrollY > 0 ? -1 : 1;
            return true;
        }
        if (list.method_25405(mouseX, mouseY) && Anim.enabled()) {
            double cur = scrollTarget != null ? scrollTarget : list.method_44387();
            double next = Math.max(0, Math.min(list.method_44390(), cur - scrollY * 24));
            scrollTarget = next;
            return true;
        }
        scrollTarget = null;
        return super.method_25401(mouseX, mouseY, scrollX, scrollY);
    }

    private void tickSmoothScroll() {
        if (scrollTarget == null) return;
        double cur = list.method_44387();
        double diff = scrollTarget - cur;
        if (Math.abs(diff) < 0.75) {
            list.method_44382(scrollTarget);
            scrollTarget = null;
        } else {
            list.method_44382(cur + diff * 0.35);
        }
    }

    @Override
    public boolean method_25400(class_11905 event) {
        if (transition.closing() || (Anim.enabled() && transition.visibility() < 0.999f)) return true;
        if (capturing != null || (findMode && !searchBox.method_25370())) return true;
        if (!searchBox.method_25370() && !visibleGroupNames.isEmpty()) {
            String s = event.method_74226().toLowerCase(Locale.ROOT);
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
        return super.method_25400(event);
    }

    // ------------------------------------------------------------------ render

    private void computeOverlay() {
        ovW = Math.min(390, Math.max(150, this.field_22789 - 16));
        ovH = Math.min(140, Math.max(96, this.field_22790 - 8));
        ovX = (this.field_22789 - ovW) / 2;
        ovY = Math.max(2, Math.min(this.field_22790 - ovH - 2, this.field_22790 / 2 - 60));
    }

    private int[] unbindRect() {
        int cx = ovX + ovW / 2;
        int y = ovY + ovH - 22;
        return new int[]{cx - 36, y, cx + 36, y + 16};
    }

    @Override
    public void method_25394(class_332 g, int mouseX, int mouseY, float delta) {
        if (transition.tick()) return;
        long now = class_156.method_658();
        if (capturing != null && pendingAt > 0 && now >= pendingAt) {
            commitPending();
        }
        if (capturing != null && specialKey != -1 && now - specialAt >= SPECIAL_WINDOW_MS) {
            expireSpecialKey();
        }
        if (findMode && pendingFindAt > 0 && now >= pendingFindAt && !pendingFindCodes.isEmpty()) {
            commitFind(new ArrayList<>(pendingFindCodes));
        }

        super.method_25394(g, mouseX, mouseY, delta);
        tickSmoothScroll();

        String title = class_1074.method_4662("gui.keybindoverview.title")
                + (hardConflicts > 0 ? "  \u00B7  " + class_1074.method_4662("gui.keybindoverview.conflict_summary", hardConflicts) : "");
        g.method_25300(this.field_22793, clip(this.field_22793, title, this.field_22789 - 16), this.field_22789 / 2, 8,
                Anim.alpha(0xFFFFFFFF, transition.visibility()));

        int listCenterX = (this.field_22789 - INDEX_BAR_WIDTH) / 2;
        if (visibleGroupNames.isEmpty()) {
            String msg = class_1074.method_4662("gui.keybindoverview.no_results")
                    + (hiddenByFilter > 0
                    ? "  (" + class_1074.method_4662("gui.keybindoverview.no_results_filtered", hiddenByFilter) + ")"
                    : "");
            g.method_25300(this.field_22793, clip(this.field_22793, msg, this.field_22789 - 16),
                    listCenterX, list.method_46427() + Math.max(16, list.method_25364() / 2 - 4), 0xFF9A9A9A);
        }
        if (hiddenUnbound > 0) {
            g.method_25300(this.field_22793,
                    clip(this.field_22793, class_1074.method_4662("gui.keybindoverview.filtered_hint", hiddenUnbound), this.field_22789 - 16),
                    listCenterX, list.method_46427() - 2, TOAST_WARN);
        }
        renderIndexBar(g, mouseX, mouseY);
        renderFooter(g);

        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.method_25294(0, 0, this.field_22789, this.field_22790, overlay);
        }
        renderCaptureOverlay(g);
    }

    private void renderFooter(class_332 g) {
        String line;
        int color;
        if (toastText != null && class_156.method_658() < toastUntil) {
            line = toastText;
            color = toastColor;
        } else if (findMode && (findKeys == null || findKeys.isEmpty())) {
            line = class_1074.method_4662("gui.keybindoverview.find_active");
            color = 0xFFFFFFA0;
        } else {
            line = class_1074.method_4662("gui.keybindoverview.footer");
            color = 0xFF8A8A8A;
        }
        // Long messages wrap instead of being cut off.
        List<class_5481> lines = this.field_22793.method_1728(class_2561.method_43470(line), Math.max(60, this.field_22789 - 16));
        int y = this.field_22790 - 12 - (lines.size() - 1) * (this.field_22793.field_2000 + 1);
        for (class_5481 l : lines) {
            g.method_35719(this.field_22793, l, this.field_22789 / 2, y, color);
            y += this.field_22793.field_2000 + 1;
        }
        // Notices get their own line so they never replace the navigation help.
        String notice = null;
        int noticeColor = 0xFF8A8A8A;
        if (KeybindColors.lastErrorCode() != null) {
            notice = class_1074.method_4662("gui.keybindoverview.config_error." + KeybindColors.lastErrorCode())
                    + (KeybindColors.lastErrorDetail() == null ? "" : " (" + KeybindColors.lastErrorDetail() + ")");
            noticeColor = TOAST_WARN;
        } else if (!internalKeyMods.isEmpty()) {
            notice = class_1074.method_4662("gui.keybindoverview.internal_keys", String.join(", ", internalKeyMods));
        }
        if (notice != null && (toastText == null || class_156.method_658() >= toastUntil)) {
            g.method_25300(this.field_22793, clip(this.field_22793, notice, this.field_22789 - 16),
                    this.field_22789 / 2, this.field_22790 - 12 - lines.size() * (this.field_22793.field_2000 + 1) - 2, noticeColor);
        }
    }

    private void renderCaptureOverlay(class_332 g) {
        if (capturing == null) return;
        computeOverlay();
        int cx = ovX + ovW / 2;
        boolean isVanilla = capturing.source() != null;

        List<String> conflictNames = collectConflictNames(capturing, 3);
        String freeSuggestion = !conflictNames.isEmpty() ? findOneFreeKey() : null;

        float fa = Anim.enabled()
                ? Anim.easeOutCubic(Anim.progress(captureStartMs, class_156.method_658(), 140))
                : 1f;
        g.method_25294(ovX, ovY, ovX + ovW, ovY + ovH, Anim.alpha(0xE8101018, fa));
        g.method_73198(ovX, ovY, ovW, ovH, Anim.alpha(0xFF3B3F52, fa));

        int y = ovY + 8;
        int lineH = this.field_22793.field_2000 + 3;
        g.method_25300(this.field_22793,
                clip(this.field_22793, class_1074.method_4662("gui.keybindoverview.capturing_title", capturing.display()), ovW - 16),
                cx, y, Anim.alpha(0xFFFFFFA0, fa));
        y += lineH;
        g.method_25300(this.field_22793, clip(this.field_22793, capturing.keyText(), ovW - 16), cx, y,
                Anim.alpha(0xFF66CCFF, fa));
        y += lineH;

        String hintKey = isVanilla
                ? "gui.keybindoverview.capturing_hint"
                : "gui.keybindoverview.capturing_hint_kb_only";
        g.method_25300(this.field_22793, clip(this.field_22793, class_1074.method_4662(hintKey), ovW - 16), cx, y, 0xFFC8C8C8);
        y += lineH;

        if (!conflictNames.isEmpty()) {
            y = drawWrapped(g, class_1074.method_4662("gui.keybindoverview.conflict_with", String.join(", ", conflictNames)),
                    cx, y, ovW - 16, Anim.alpha(0xFFFF7777, fa), lineH);
            if (freeSuggestion != null) {
                y = drawWrapped(g, class_1074.method_4662("gui.keybindoverview.suggest_free",
                                KeybindGroups.keyDisplay(freeSuggestion)),
                        cx, y, ovW - 16, Anim.alpha(0xFFA0E8A0, fa), lineH);
            }
        } else if (isVanilla) {
            y = drawWrapped(g, class_1074.method_4662("gui.keybindoverview.combo_unsupported_short"),
                    cx, y, ovW - 16, Anim.alpha(0xFF8A8A8A, fa), lineH);
        }

        if (!pendingCodes.isEmpty()) {
            drawWrapped(g, class_1074.method_4662("gui.keybindoverview.pending_keys"),
                    cx, y, ovW - 16, Anim.alpha(0xFFFFE066, fa), lineH);
        }

        if (capturing.canRebind()) {
            int[] ub = unbindRect();
            g.method_25294(ub[0], ub[1], ub[2], ub[3], 0xFF2B2F3E);
            g.method_73198(ub[0], ub[1], ub[2] - ub[0], ub[3] - ub[1], 0xFF5A627A);
            g.method_25300(this.field_22793, class_1074.method_4662("gui.keybindoverview.unbind"),
                    (ub[0] + ub[2]) / 2, ub[1] + 4, 0xFFE8E8E8);
        }
    }

    /** Draws wrapped, centred text and returns the y for the next line. */
    private int drawWrapped(class_332 g, String text, int cx, int y, int maxWidth, int color, int lineH) {
        for (class_5481 line : this.field_22793.method_1728(class_2561.method_43470(text), Math.max(40, maxWidth))) {
            g.method_35719(this.field_22793, line, cx, y, color);
            y += lineH;
        }
        return y;
    }

    private List<String> collectConflictNames(KeybindGroups.BindEntry e, int max) {
        List<String> out = new ArrayList<>();
        if (e.unbound()) return out;
        String mySig = KeybindGroups.comboSignature(e.saveKey(), e.extraKeys());
        List<String> myKeys = e.keySet();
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

    private void renderIndexBar(class_332 g, int mouseX, int mouseY) {
        int n = visibleGroupNames.size();
        barArrowRects.clear();
        if (n == 0) {
            barVisibleRows = 0;
            lastCurrentGroup = -1;
            return;
        }
        int top = list.method_46427();
        int bottom = list.method_46427() + list.method_25364();
        int arrowH = 10;
        int area = Math.max(8, bottom - top - arrowH * 2);
        // Never smaller than the font, otherwise the initials overlap.
        barRowHeight = Math.min(18, Math.max(this.field_22793.field_2000, area / n));
        barVisibleRows = Math.max(1, area / barRowHeight);
        int maxScroll = Math.max(0, n - barVisibleRows);

        int current = currentVisibleGroup();
        // Only follow the list when the visible group actually changed, otherwise a manual
        // scroll is yanked back every frame.
        if (current != lastCurrentGroup) {
            lastCurrentGroup = current;
            if (current < barScroll) barScroll = current;
            if (current >= barScroll + barVisibleRows) barScroll = current - barVisibleRows + 1;
        }
        barScroll = Math.max(0, Math.min(maxScroll, barScroll));
        barY = top + arrowH;
        int barWidth = INDEX_BAR_WIDTH - 12;

        hoveredBarIndex = overIndexBar(mouseX, mouseY) ? barIndexAt(mouseY) : -1;

        g.method_25294(barX - 4, barY - 2, barX + barWidth + 4, barY + barRowHeight * barVisibleRows + 2, 0x40303440);

        if (maxScroll > 0) {
            int cx = barX + barWidth / 2;
            g.method_25300(this.field_22793, "\u25B2", cx, top, barScroll > 0 ? 0xFFFFFFFF : 0xFF505050);
            g.method_25300(this.field_22793, "\u25BC", cx, bottom - arrowH + 1,
                    barScroll < maxScroll ? 0xFFFFFFFF : 0xFF505050);
            barArrowRects.add(new int[]{barX - 4, top, barX + barWidth + 4, top + arrowH, -1});
            barArrowRects.add(new int[]{barX - 4, bottom - arrowH, barX + barWidth + 4, bottom, 1});
        }

        String[] labels = indexLabels();
        for (int i = 0; i < barVisibleRows; i++) {
            int idx = i + barScroll;
            if (idx >= n) break;
            String label = labels[idx];
            int color = idx == current ? 0xFFFFFF00 : (idx == hoveredBarIndex ? 0xFFFFFFFF : 0xFFA0A0A0);
            g.method_25300(this.field_22793, label, barX + barWidth / 2,
                    barY + i * barRowHeight + (barRowHeight - this.field_22793.field_2000) / 2, color);
        }

        // hovering shows the full group name, so an abbreviation never has to be guessed
        if (hoveredBarIndex >= 0 && hoveredBarIndex < n) {
            String full = visibleGroupNames.get(hoveredBarIndex);
            int tw = this.field_22793.method_1727(full);
            int tx = rtl ? barX + barWidth + 8 : barX - tw - 10;
            // never off screen, whatever the group name length
            tx = Math.max(4, Math.min(this.field_22789 - tw - 4, tx));
            int ty = Math.max(4, Math.min(this.field_22790 - 14, barY + (hoveredBarIndex - barScroll) * barRowHeight));
            g.method_25294(tx - 3, ty - 3, tx + tw + 3, ty + this.field_22793.field_2000 + 2, 0xF0101018);
            g.method_73198(tx - 3, ty - 3, tw + 6, this.field_22793.field_2000 + 5, 0xFF3B3F52);
            g.method_51433(this.field_22793, full, tx, ty, 0xFFE8E8E8, true);
        }
    }

    /**
     * Short labels for the index bar. They widen until they are unique; if four characters
     * still collide (Minecraft / MiniHUD, two Xaero groups ...) an ordinal is appended.
     */
    private String[] indexLabels() {
        int n = visibleGroupNames.size();
        String[] out = new String[n];
        for (int i = 0; i < n; i++) out[i] = abbrev(visibleGroupNames.get(i), 1);
        for (int width = 2; width <= 4; width++) {
            Map<String, Integer> counts = new HashMap<>();
            for (String s : out) counts.merge(s, 1, Integer::sum);
            boolean dup = false;
            for (String s : out) {
                if (counts.get(s) > 1) {
                    dup = true;
                    break;
                }
            }
            if (!dup) return out;
            for (int i = 0; i < n; i++) out[i] = abbrev(visibleGroupNames.get(i), width);
        }
        Map<String, Integer> counts = new HashMap<>();
        for (String s : out) counts.merge(s, 1, Integer::sum);
        Map<String, Integer> running = new HashMap<>();
        for (int i = 0; i < n; i++) {
            String base = out[i];
            if (counts.get(base) > 1) {
                int k = running.merge(base, 1, Integer::sum);
                out[i] = base + k;
            }
        }
        // finally make sure every label actually fits the bar
        int maxPx = INDEX_BAR_WIDTH - 14;
        for (int i = 0; i < n; i++) {
            String l = out[i];
            while (l.length() > 1 && this.field_22793.method_1727(l) > maxPx) {
                l = l.substring(0, l.length() - 1);
            }
            out[i] = l;
        }
        return out;
    }

    private static String abbrev(String name, int width) {
        if (name == null || name.isBlank()) return "?";
        return name.substring(0, Math.min(width, name.length())).toUpperCase(Locale.ROOT);
    }

    static String clip(class_327 font, String s, int maxWidth) {
        if (font.method_1727(s) <= maxWidth) return s;
        String ell = "...";
        int keep = Math.max(1, maxWidth - font.method_1727(ell));
        return font.method_27523(s, keep) + ell;
    }
}

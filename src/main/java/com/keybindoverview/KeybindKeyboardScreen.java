package com.keybindoverview;

import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keyboard-layout view of every bound key. Physical keys light up in their owning mod's
 * color (20-color palette, cycling); conflicts pulse red; combo filters (modifier buttons
 * + misc-combo toggle) light only the keys participating in matching combos; the legend
 * below lets you hover-solo a mod and click to edit its color.
 */
public class KeybindKeyboardScreen extends Screen {

    private int toolbarHeight = 74;
    /** Radial stagger: keys further from the centre start later, so the board blooms outward. */
    private static final long KEY_STAGGER_MS = KeyboardLayoutMath.entranceTime(180);
    private static final long KEY_ANIM_MS = KeyboardLayoutMath.entranceTime(220);
    private static final long KEY_ANIM_TOTAL_MS = KEY_STAGGER_MS + KEY_ANIM_MS
            + KeyboardLayoutMath.entranceTime(40);
    private static final long MOUSE_DELAY_MS = 160;
    private static final long LEGEND_DELAY_MS = 200;

    private final Screen parent;

    private String activeModifier = null;
    private boolean miscComboOnly = false;
    private int hoveredLegendGroup = -1;
    private final Set<Integer> activeLegendGroups = new HashSet<>();
    private final SmoothScroll legendSmooth = new SmoothScroll();
private double renderedLegendScroll;
private int legendViewTop, legendViewBottom, legendViewH, legendViewStep;
    private int legendRows = 1;
    private boolean legendScrollable = false;
    private boolean freeKeysPaused = false;
    private int hiddenByLayout = 0;
    /** {x0, y0, x1, y1, action} - action 0 = legend up, 1 = legend down, 2 = colour-blind toggle. */
    private final List<int[]> uiRects = new ArrayList<>();

    private Button miscButton;
    private Button freeKeysButton;
    private Button layoutButton;
    private final List<Button> modifierButtons = new ArrayList<>();
    private final List<int[]> legendRects = new ArrayList<>();
    private record KeyRect(int x0, int y0, int x1, int y1, String saveKey) {}
    private final List<KeyRect> keyRects = new ArrayList<>();
    private long openMs;
    /** Set in added() so the entrance plays on every open, but not again on a resize. */
    private boolean freshOpen = true;
    private final Anim.Transition transition = new Anim.Transition(180, 100);
    private float legendAlpha = 1f;
    private float mouseAlpha = 1f;
    private final Anim.Channel colorblindHover = new Anim.Channel(0f);

    /** Persistent per-key motion: rebuilt light/filter data never resets visual continuity. */
    private static final class KeyMotion {
        final Anim.Channel hover = new Anim.Channel(0f);
        final Anim.Channel press = new Anim.Channel(0f);
        final Anim.Channel focus = new Anim.Channel(0f);
        final Anim.Channel active = new Anim.Channel(0f);
        final Anim.Channel conflict = new Anim.Channel(0f);
        final IndexMarquee.Clock marquee = new IndexMarquee.Clock();
    }

    private final Map<String, KeyMotion> motions = new HashMap<>();
    private String pressedKey;
    private long pressedUntilMs;
    private String searchCacheLang;

    private KeyMotion motionFor(String id) {
        KeyMotion motion = motions.get(id);
        if (motion == null) {
            motion = new KeyMotion();
            motions.put(id, motion);
        }
        return motion;
    }

    // ---- keyboard navigation ----
    /** Key the keyboard cursor sits on; null when the board has not been entered yet. */
    private String focusSaveKey = null;
    private boolean focusSeen = false;
    /** Legend solo driven by the keyboard ([ and ]) rather than by the mouse. */
    private boolean soloSticky = false;
    private int soloIndex = -1;

    // model
    private List<KeybindGroups.Group> groups = List.of();
    private final Map<String, Integer> groupColor = new HashMap<>();
    private final Map<String, Integer> groupIndex = new HashMap<>();
    private final Map<String, List<Light>> lightsByKey = new HashMap<>();
    private final List<Combo> combos = new ArrayList<>();

    private record Light(int color, int groupIdx, boolean conflict, String display, String keyText,
                         KeybindGroups.BindEntry entry) {}

    private record Combo(int groupIdx, int color, List<String> keys, boolean conflict,
                         String display, String keyText, KeybindGroups.BindEntry entry) {}

    // transient render state
    private String tooltip = null;
    private int lastLegendY = 0;
    private int lastLegendHeight = 46;

    public KeybindKeyboardScreen(Screen parent) {
        super(ModLanguage.text("gui.keybindoverview.title"));
        this.parent = Ui.collapseParent(parent, getClass());
    }

    @Override
    protected void init() {
        pressedKey = null;
        pressedUntilMs = 0L;
        buildModel();
        String searchLang = this.minecraft != null ? this.minecraft.getLanguageManager().getSelected() : "";
        if (!searchLang.equals(searchCacheLang)) { searchCacheLang = searchLang; SearchUtil.invalidateCaches(); }

        int contentW = KeyboardLayoutMath.contentWidth(this.width);
        int contentX = (this.width - contentW) / 2;
        List<Component> labels = List.of(ModLanguage.text("gui.keybindoverview.view_list"),
                ModLanguage.text("gui.keybindoverview.find_key"), miscLabel(), freeKeysLabel(), layoutLabel());
        ButtonFlow.Result top = ButtonFlow.flow(labels.stream().map(c -> Ui.measuredWidth(font, c)).toList(),
                contentX, 26, contentW, Ui.S4, Ui.BTN_H);
        addRenderableWidget(Ui.button(font, labels.get(0), "gui.keybindoverview.tooltip.view_list",
                top.rects().get(0).x(), top.rects().get(0).y(), top.rects().get(0).width(), Ui.BTN_H, b -> closeTo(parent)));
        addRenderableWidget(Ui.button(font, labels.get(1), "gui.keybindoverview.tooltip.find_key",
                top.rects().get(1).x(), top.rects().get(1).y(), top.rects().get(1).width(), Ui.BTN_H, b -> {
            if (parent instanceof KeybindOverviewScreen overview) overview.enableFindKeyMode();
            closeTo(parent);
        }));
        miscButton = Ui.button(font, miscLabel(), "gui.keybindoverview.tooltip.misc_combo",
                top.rects().get(2).x(), top.rects().get(2).y(), top.rects().get(2).width(), Ui.BTN_H, b -> {
            miscComboOnly = !miscComboOnly;
            if (miscComboOnly) activeModifier = null;
            refreshToggleLabels();
        });
        addRenderableWidget(miscButton);
        freeKeysButton = Ui.button(font, freeKeysLabel(), "gui.keybindoverview.tooltip.free_keys",
                top.rects().get(3).x(), top.rects().get(3).y(), top.rects().get(3).width(), Ui.BTN_H, b -> {
            SessionState.freeKeysOnly = !SessionState.freeKeysOnly;
            b.setMessage(freeKeysLabel());
        });
        addRenderableWidget(freeKeysButton);
        layoutButton = Ui.button(font, layoutLabel(), "gui.keybindoverview.tooltip.keyboard_layout",
                top.rects().get(4).x(), top.rects().get(4).y(), top.rects().get(4).width(), Ui.BTN_H, b -> {
            KeybindLayout.LayoutMode[] modes = KeybindLayout.LayoutMode.values();
            SessionState.layoutMode = modes[(SessionState.layoutMode.ordinal() + 1) % modes.length];
            b.setMessage(layoutLabel());
        });
        addRenderableWidget(layoutButton);

        List<Component> modLabels = KeybindLayout.MODIFIER_KEYS.stream().map(this::modLabel).toList();
        ButtonFlow.Result modifiers = ButtonFlow.flow(modLabels.stream()
                .map(c -> Math.max(44, Ui.measuredWidth(font, c))).toList(),
                contentX, top.bottom() + Ui.S4, contentW, Ui.S4, Ui.BTN_H);
        modifierButtons.clear();
        for (int i = 0; i < KeybindLayout.MODIFIER_KEYS.size(); i++) {
            String modKey = KeybindLayout.MODIFIER_KEYS.get(i);
            ButtonFlow.Rect rect = modifiers.rects().get(i);
            Button button = Ui.button(font, modLabels.get(i), "gui.keybindoverview.tooltip.modifier",
                    rect.x(), rect.y(), rect.width(), rect.height(), btn -> {
                activeModifier = activeModifier != null && activeModifier.equals(modKey) ? null : modKey;
                if (activeModifier != null) miscComboOnly = false;
                refreshToggleLabels();
            });
            modifierButtons.add(button);
            addRenderableWidget(button);
        }
        toolbarHeight = modifiers.bottom() + Ui.S8;
        if (freshOpen) {
            freshOpen = false;
            openMs = Util.getMillis();
        }
    }

    @Override
    public void added() {
        super.added();
        freshOpen = true;
    }

    /** (Re)collects groups and rebuilds the colour/light model - also used after a palette change. */
    private void buildModel() {
        groups = KeybindGroups.collect(this.minecraft);
        KeybindColors.assignGroupColors(groups.stream().map(KeybindGroups.Group::groupKey).toList());

        groupColor.clear();
        groupIndex.clear();
        lightsByKey.clear();
        combos.clear();

        for (int gi = 0; gi < groups.size(); gi++) {
            KeybindGroups.Group g = groups.get(gi);
            int color = KeybindColors.colorFor(g.groupKey(), gi);
            groupColor.put(g.groupKey(), color);
            groupIndex.put(g.groupKey(), gi);
            for (KeybindGroups.BindEntry e : g.entries()) {
                if (e.unbound()) continue;
                List<String> keys = new ArrayList<>();
                keys.add(e.saveKey());
                keys.addAll(e.extraKeys());
                Light light = new Light(color, gi, e.hasConflict(), e.display(), e.keyText(), e);
                for (String key : keys) {
                    if (key != null) lightsByKey.computeIfAbsent(key, k -> new ArrayList<>()).add(light);
                }
                if (!e.extraKeys().isEmpty()) {
                    combos.add(new Combo(gi, color, List.copyOf(keys), e.hasConflict(), e.display(), e.keyText(), e));
                }
            }
        }
        SessionState.retainKeyboardGroupLocks(new HashSet<>(groupIndex.keySet()));
        SessionState.mouseButtons.noteBindings(lightsByKey.keySet());
    }

    private Component miscLabel() {
        return Component.literal(Ui.toggle(miscComboOnly) + ModLanguage.get("gui.keybindoverview.misc_combo"));
    }

    private Component freeKeysLabel() {
        return Component.literal(Ui.toggle(SessionState.freeKeysOnly) + ModLanguage.get("gui.keybindoverview.free_keys"));
    }

    private Component layoutLabel() {
        return Component.literal(switch (SessionState.layoutMode) {
            case TKL -> "TKL";
            case SIXTY -> "60%";
            default -> "104";
        });
    }

    private Component modLabel(String saveKey) {
        boolean active = activeModifier != null && activeModifier.equals(saveKey);
        return Component.literal(Ui.toggle(active) + KeybindLayout.modifierLabel(saveKey));
    }

    private void refreshToggleLabels() {
        int i = 0;
        for (Button b : modifierButtons) {
            b.setMessage(modLabel(KeybindLayout.MODIFIER_KEYS.get(i++)));
        }
        if (miscButton != null) miscButton.setMessage(miscLabel());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        // Exactly one background pass per frame (SmoothGUI/Blur safe), panel behind the widgets.
        super.renderBackground(g, mouseX, mouseY, delta);
        int x = Math.max(0, (this.width - KeyboardLayoutMath.contentWidth(this.width)) / 2 - Ui.S8);
        int w = Math.min(this.width - x, KeyboardLayoutMath.contentWidth(this.width) + 2 * Ui.S8);
        Ui.panel(g, x, Ui.S4, w, this.height - 2 * Ui.S4, transition.visibility());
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

    // ------------------------------------------------------------------ filters

    private Set<String> activeComboKeys() {
        if (activeModifier == null && !miscComboOnly) return null;
        Set<String> lit = new HashSet<>();
        for (Combo c : combos) {
            boolean match = activeModifier != null
                    ? c.keys().contains(activeModifier)
                    : c.keys().size() >= 2 && c.keys().stream().noneMatch(KeybindLayout::isModifier);
            if (match) lit.addAll(c.keys());
        }
        return lit;
    }

    // ------------------------------------------------------------------ keyboard navigation

    private record NavKey(String saveKey, double centerUnits) {}

    /** Navigable keys of the active layout, row by row (spacers removed). */
    private List<List<NavKey>> navRows() {
        List<List<NavKey>> out = new ArrayList<>();
        for (List<KeybindLayout.Key> row : KeybindLayout.rowsFor(SessionState.layoutMode)) {
            List<NavKey> nav = new ArrayList<>();
            double ux = 0;
            for (KeybindLayout.Key k : row) {
                double w = k.widthUnits();
                if (!k.isSpacer()) nav.add(new NavKey(k.saveKey(), ux + w / 2));
                ux += w;
            }
            if (!nav.isEmpty()) out.add(nav);
        }
        return out;
    }

    /** Moves the cursor by geometry, so staggered rows land on the key actually below. */
    private void moveFocus(int dx, int dy) {
        List<List<NavKey>> rows = navRows();
        if (rows.isEmpty()) return;
        int r = -1;
        int c = -1;
        if (focusSaveKey != null) {
            for (int i = 0; i < rows.size() && r < 0; i++) {
                for (int j = 0; j < rows.get(i).size(); j++) {
                    if (rows.get(i).get(j).saveKey().equals(focusSaveKey)) {
                        r = i;
                        c = j;
                        break;
                    }
                }
            }
        }
        if (r < 0) {
            r = rows.size() / 2;
            c = rows.get(r).size() / 2;
            focusSaveKey = rows.get(r).get(c).saveKey();
            return;
        }
        if (dx != 0) {
            int nc = Math.max(0, Math.min(rows.get(r).size() - 1, c + dx));
            focusSaveKey = rows.get(r).get(nc).saveKey();
            return;
        }
        int nr = Math.max(0, Math.min(rows.size() - 1, r + dy));
        if (nr == r) return;
        double center = rows.get(r).get(c).centerUnits();
        List<NavKey> target = rows.get(nr);
        int best = 0;
        double bestDist = Double.MAX_VALUE;
        for (int j = 0; j < target.size(); j++) {
            double d = Math.abs(target.get(j).centerUnits() - center);
            if (d < bestDist) {
                bestDist = d;
                best = j;
            }
        }
        focusSaveKey = target.get(best).saveKey();
    }

    private void soloStep(int dir) {
        if (groups.isEmpty()) return;
        if (!soloSticky) {
            soloSticky = true;
            soloIndex = dir > 0 ? 0 : groups.size() - 1;
        } else {
            soloIndex += dir;
            if (soloIndex < 0 || soloIndex >= groups.size()) {
                // stepping past either end switches solo back off
                soloSticky = false;
                soloIndex = -1;
            }
        }
    }

    private void openPickerForSolo() {
        if (!soloSticky || soloIndex < 0 || soloIndex >= groups.size()) return;
        KeybindGroups.Group g = groups.get(soloIndex);
        closeTo(new ColorPickerScreen(this, g.groupKey(), g.displayName()));
    }

    private void activateKey(String saveKey) {
        if (saveKey != null && lightsByKey.containsKey(saveKey)) {
            closeTo(new KeybindOverviewScreen(this, saveKey));
        }
    }

    // ------------------------------------------------------------------ events

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        SessionState.mouseButtons.noteButton(event.button());
        if (transition.tick()) return true;
        if (transition.closing()) return true;
        if (!transition.inputReady()) return true;
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            for (int[] r : legendRects) {
                if (event.y() >= legendViewTop && event.y() < legendViewBottom && event.x() >= r[0] && event.x() <= r[2] && event.y() >= r[1] && event.y() <= r[3]) {
                    if (r[4] < 0 || r[4] >= groups.size()) continue;
                    SessionState.toggleKeyboardGroupLock(groups.get(r[4]).groupKey());
                    return true;
                }
            }
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int[] r : uiRects) {
                if (event.x() >= r[0] && event.x() <= r[2] && event.y() >= r[1] && event.y() <= r[3]) {
                    if (r[4] == 0) {
                        legendSmooth.scrollByPixels(-legendViewStep * SmoothScroll.DEFAULT_STEP_LINES);
                    } else if (r[4] == 1) {
                        legendSmooth.scrollByPixels(legendViewStep * SmoothScroll.DEFAULT_STEP_LINES);
                    } else {
                        KeybindColors.setColorblind(!KeybindColors.isColorblind());
                        buildModel();
                    }
                    return true;
                }
            }
            for (int[] r : legendRects) {
                if (event.y() >= legendViewTop && event.y() < legendViewBottom && event.x() >= r[0] && event.x() <= r[2] && event.y() >= r[1] && event.y() <= r[3]) {
                    if (r[4] < 0 || r[4] >= groups.size()) continue;
                    KeybindGroups.Group g = groups.get(r[4]);
                    closeTo(new ColorPickerScreen(this, g.groupKey(), g.displayName()));
                    return true;
                }
            }
            List<int[]> boxes = new ArrayList<>();
            for (KeyRect kr : keyRects) boxes.add(new int[]{kr.x0(), kr.y0(), kr.x1(), kr.y1()});
            int hit = KeyboardLayoutMath.hitBoxIndex(boxes, event.x(), event.y());
            if (hit >= 0) {
                KeyRect kr = keyRects.get(hit);
                pressedKey = kr.saveKey();
                pressedUntilMs = net.minecraft.util.Util.getMillis() + 200L;
                if (lightsByKey.containsKey(kr.saveKey())) {
                    closeTo(new KeybindOverviewScreen(this, kr.saveKey()));
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            pressedKey = null;
            pressedUntilMs = 0L;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (transition.tick() || !transition.inputReady()) return true;
        if (legendScrollable && mouseY >= lastLegendY && mouseY <= lastLegendY + lastLegendHeight) {
            legendSmooth.setBounds(legendRows * legendViewStep, legendViewH);
            legendSmooth.onWheel(scrollY, legendViewStep * SmoothScroll.DEFAULT_STEP_LINES);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (transition.tick()) return true;
        if (transition.closing()) return true;
        int key = event.key();
        if (key != GLFW.GLFW_KEY_UNKNOWN) {
            // Physical feedback also covers arrows, search typing and modifier exploration.
            // Keyboard events have no matching release dependency: a short timed release is
            // reliable even when activation immediately swaps the screen.
            pressedKey = InputConstants.Type.KEYSYM.getOrCreate(key).getName();
            pressedUntilMs = Util.getMillis() + 120L;
        }
        switch (key) {
                case GLFW.GLFW_KEY_LEFT -> moveFocus(-1, 0);
                case GLFW.GLFW_KEY_RIGHT -> moveFocus(1, 0);
                case GLFW.GLFW_KEY_UP -> moveFocus(0, -1);
                case GLFW.GLFW_KEY_DOWN -> moveFocus(0, 1);
                case GLFW.GLFW_KEY_LEFT_BRACKET -> soloStep(-1);
                case GLFW.GLFW_KEY_RIGHT_BRACKET -> soloStep(1);
                case GLFW.GLFW_KEY_C -> openPickerForSolo();
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                    // only when no toolbar widget owns the focus, otherwise Enter must press it
                    if (getFocused() == null && focusSaveKey != null) {
                        activateKey(focusSaveKey);
                    } else {
                        return super.keyPressed(event);
                    }
                }
                default -> {
                    // Tab is deliberately left to the framework so the toolbar stays reachable
                    return super.keyPressed(event);
                }
        }
        return true;
    }

    // ------------------------------------------------------------------ render

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        // Do not return early when the switch fires: renderBackground() already drew the panel
        // this frame, so bailing out would leave a blank panel for one frame.
        transition.tick();
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(this.font, this.title, this.width / 2, Ui.S8,
                Anim.alpha(Ui.TEXT, transition.visibility()));
        Ui.accentRule(g, this.width / 2, Ui.S8 + this.font.lineHeight + 2,
                Anim.alpha(Ui.ACCENT, transition.visibility()));
        if (focusSaveKey != null || soloSticky) {
            String hint = ModLanguage.get("gui.keybindoverview.kb_nav_hint");
            int titleW = this.font.width(this.title);
            int room = this.width / 2 - titleW / 2 - Ui.S16 - Ui.S8;
            if (room > 40) {
                g.drawString(this.font, clip(this.font, hint, room),
                        this.width - Ui.S8 - Math.min(room, this.font.width(hint)), Ui.S8,
                        Anim.alpha(Ui.TEXT_DIM, transition.visibility()), false);
            }
        }

        tooltip = null;
        legendRects.clear();
        keyRects.clear();
        uiRects.clear();
        hoveredLegendGroup = -1;
        freeKeysPaused = false;

        long now = Util.getMillis();
        // Latching prevents the three/five-button diagram from changing on every frame.
        legendAlpha = Anim.enabled()
                ? Anim.easeOutCubic(Anim.progress(openMs + Anim.dur(LEGEND_DELAY_MS), now, Anim.dur(220)))
                : 1f;
        float mouseT = Anim.enabled()
                ? Anim.easeOutCubic(Anim.progress(openMs + Anim.dur(MOUSE_DELAY_MS), now, Anim.dur(260)))
                : 1f;
        mouseAlpha = mouseT;
        int mouseOffset = (int) ((1f - mouseT) * 28f);

        int contentW = KeyboardLayoutMath.contentWidth(this.width);
        int contentX = (this.width - KeyboardLayoutMath.contentWidth(this.width)) / 2;

        List<List<KeybindLayout.Key>> activeRows = KeybindLayout.rowsFor(SessionState.layoutMode);
        hiddenByLayout = countHiddenByLayout(activeRows);
        Set<String> litKeys = activeComboKeys();
        boolean willPauseFreeKeys = SessionState.freeKeysOnly
                && (soloSticky || !SessionState.keyboardGroupLocks().isEmpty() || litKeys != null);
        int noticeCount = (hiddenByLayout > 0 ? 1 : 0) + (willPauseFreeKeys ? 1 : 0);
        int noticeGap = noticeCount > 0 ? noticeCount * 11 + 8 : 0;
        double maxUnits = maxUnits(activeRows);
        boolean sideButtons = SessionState.mouseButtons.hasSideButtons();
        // Size the keyboard first with only the minimum legend reserve plus any active notice slot.
        int availH = Math.max(60, this.height - toolbarHeight - 46 - 12 - noticeGap);
        int u = KeyboardLayoutMath.keyUnit(contentW, availH, maxUnits, activeRows.size(), sideButtons);
        int rowH = u;
        int kbY = toolbarHeight + 4;
        int keyboardBottom = kbY + rowH * activeRows.size();
        int legendY = keyboardBottom + 12 + noticeGap;
        int legendH = computeLegendHeight(Math.max(30, this.height - legendY));
        lastLegendY = legendY;
        lastLegendHeight = legendH;
        int mouseAreaW = KeyboardLayoutMath.mouseAreaWidth(sideButtons);
        int x0 = contentX + (int) ((contentW - mouseAreaW - maxUnits * u) / 2);
        // Hover is fresh before drawing the keys; locked/hovered legend groups affect highlights.
        renderLegend(g, mouseX, mouseY, legendY, legendH);
        updateActiveLegendGroups();
        focusSeen = false;
        renderKeyboard(g, mouseX, mouseY, x0, u, rowH, kbY, activeRows, litKeys);
        if (focusSaveKey != null && !focusSeen) focusSaveKey = null; // layout changed under us
        renderMouse(g, mouseX, mouseY,
                KeyboardLayoutMath.mouseX(contentX, contentW) + mouseOffset,
                kbY, rowH, activeRows.size(), litKeys);
        // Notices sit cleanly in their reserved slot between keyboardBottom and legendY.
        int noticeY = keyboardBottom + 5;
        if (hiddenByLayout > 0) {
            g.drawCenteredString(this.font,
                    KeybindOverviewScreen.clip(this.font,
                            ModLanguage.get("gui.keybindoverview.layout_hidden", hiddenByLayout), this.width - 16),
                    this.width / 2, noticeY, 0xFFFFD97A);
            noticeY += 11;
        }
        if (freeKeysPaused) {
            g.drawCenteredString(this.font,
                    KeybindOverviewScreen.clip(this.font,
                            ModLanguage.get("gui.keybindoverview.free_keys_paused"), this.width - 16),
                    this.width / 2, noticeY, 0xFFFFD97A);
        }

        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.fill(0, 0, this.width, this.height, overlay);
        }

        if (tooltip != null) {
            int maxTooltipW = Math.min(340, Math.max(120, this.width - 20));
            List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
            int w = 0;
            for (String raw : tooltip.split("\n")) {
                if (raw.isEmpty()) {
                    lines.add(net.minecraft.util.FormattedCharSequence.EMPTY);
                    continue;
                }
                for (var part : this.font.split(Component.literal(raw), maxTooltipW)) {
                    lines.add(part);
                    w = Math.max(w, this.font.width(part));
                }
            }
            int lineH = this.font.lineHeight + 2;
            int h = lines.size() * lineH;
            int tx = Math.max(6, Math.min(mouseX + 8, this.width - w - 8));
            int ty = Math.max(6, Math.min(mouseY + 12, this.height - h - 8));
            g.fill(tx - 4, ty - 4, tx + w + 4, ty + h + 3, 0xF4101018);
            g.renderOutline(tx - 4, ty - 4, w + 8, h + 7, 0xFF3B3F52);
            for (int i = 0; i < lines.size(); i++) {
                g.drawString(this.font, lines.get(i), tx, ty + i * lineH, 0xFFE8E8E8, true);
            }
        }
    }

    private double maxUnits(List<List<KeybindLayout.Key>> rows) {
        double maxUnits = 0;
        for (List<KeybindLayout.Key> row : rows) {
            double t = 0;
            for (KeybindLayout.Key k : row) t += k.widthUnits();
            maxUnits = Math.max(maxUnits, t);
        }
        return maxUnits;
    }

    private void renderKeyboard(GuiGraphics g, int mouseX, int mouseY,
                                int x0, int u, int rowH, int kbY,
                                List<List<KeybindLayout.Key>> rows, Set<String> litKeys) {
        boolean comboFilter = litKeys != null;
        boolean solo = !activeLegendGroups.isEmpty();
        boolean freeOnly = SessionState.freeKeysOnly && !solo && !comboFilter;
        // Never silently drop the free-key overlay: keep showing it (dimmed) and say so.
        boolean freeSuppressed = SessionState.freeKeysOnly && !freeOnly;
        if (freeSuppressed) freeKeysPaused = true;
        long now = Util.getMillis();
        int pulseAlpha = 150;
        boolean animating= now - openMs < KEY_ANIM_TOTAL_MS;

        double units = maxUnits(rows);
        float cx = x0 + (float) (units * u) / 2f;
        float cy = kbY + (float) (rows.size() * rowH) / 2f;
        float maxDist = Math.max(1f, (float) Math.hypot(units * u / 2f, rows.size() * rowH / 2f));
        if (!freeOnly) {
            double spanW = Math.max(1.0, units * u);
            for (int ri = 0; ri < rows.size(); ri++) {
                double ux = 0;
                for (KeybindLayout.Key k : rows.get(ri)) {
                    KeyboardLayoutMath.Rect hr = KeyboardLayoutMath.keyRect(x0, kbY, u, rowH, ri, ux, k);
                    ux += k.widthUnits();
                    if (k.isSpacer()) continue;
                    List<Light> hls = lightsByKey.get(k.saveKey());
                    boolean hlit = hls != null && !hls.isEmpty() && (!comboFilter || litKeys.contains(k.saveKey()));
                    if (!hlit || (solo && !anyGroupMatch(hls, activeLegendGroups)) || !anyConflict(hls)) continue;
                    float hp = ConflictPulseMath.intensity(now, (hr.x0() + (hr.x1() - hr.x0()) * 0.5 - x0) / spanW);
                    if (hp <= 0.001f) continue;
                    for (int d = 4; d >= 1; d--) {
                        double fall = Math.pow(1.0 - (d - 0.5) / 4.5, 2.0);
                        g.fill(hr.x0() - d, hr.y0() - d, hr.x1() + d, hr.y1() + d,
                                Anim.alpha(0xFFC84B3C, hp * (float) fall * 0.14f));
                    }
                }
            }
        }
        for (int ri = 0; ri < rows.size(); ri++) {
            int y = kbY + ri * rowH;
            double ux = 0;
            for (KeybindLayout.Key k : rows.get(ri)) {
                KeyboardLayoutMath.Rect rect = KeyboardLayoutMath.keyRect(
                        x0, kbY, u, rowH, ri, ux, k);
                int px = rect.x0();
                int kw = rect.x1() - rect.x0();
                int kh = rect.y1() - rect.y0();
                ux += k.widthUnits();
                if (k.isSpacer()) continue;
                keyRects.add(new KeyRect(rect.x0(), rect.y0(), rect.x1(), rect.y1(), k.saveKey()));

                List<Light> ls = lightsByKey.get(k.saveKey());
                boolean hasLights = ls != null && !ls.isEmpty();
                boolean lit = hasLights && (!comboFilter || litKeys.contains(k.saveKey()));
                boolean isSystemKey = KeybindLayout.isModifier(k.saveKey())
                        || KeybindOverviewScreen.UNSUGGESTED_KEYS.contains(k.saveKey());

                int base = 0xFF23252F;
                int labelColor = Ui.TEXT_DIM;
                int outline = 0;
                int colorBar = 0;
                boolean conflicting = false;
                boolean overflowPattern = false;
                boolean highlight = false;

                if (freeOnly) {
                    if (!hasLights && !isSystemKey) {
                        base = 0xFF2B8A3E;
                        outline = 0xFF51CF66;
                        labelColor = 0xFFFFFFFF;
                    } else if (!hasLights) {
                        base = 0xFF263830;
                        labelColor = 0xFF8AA896;
                    } else {
                        base = 0xFF1A1C24;
                        labelColor = 0xFF505463;
                    }
                } else if (freeSuppressed && !hasLights && !isSystemKey) {
                    base = 0xFF1E2A22;
                    outline = 0xFF2F6B41;
                    labelColor = 0xFF8AA896;
                } else if (lit) {
                    Light light = pickDisplayLight(ls, solo);
                    boolean soloMatch = !solo || anyGroupMatch(ls, activeLegendGroups);
                    highlight = soloMatch;
                    int color = light.color() & 0x00FFFFFF;
                    if (highlight) {
                        base = Ui.muted(color, 0.45f, 0.78f);
                        colorBar = 0xFF000000 | color;
                        labelColor = Ui.TEXT;
                    } else {
                        base = Ui.PANEL_INNER;
                        labelColor = Ui.TEXT_FAINT;
                    }
                    overflowPattern = highlight && light.groupIdx() >= 0 && light.groupIdx() < groups.size()
                            && KeybindColors.isOverflow(groups.get(light.groupIdx()).groupKey());
                    conflicting = highlight && anyConflict(ls);
                }

                boolean hovered = mouseX >= px && mouseX < px + kw && mouseY >= y && mouseY < y + kh;
                boolean isFocus = k.saveKey() != null && k.saveKey().equals(focusSaveKey);
                if (isFocus) focusSeen = true;
                boolean isPressed = k.saveKey().equals(pressedKey) && now < pressedUntilMs;
                KeyMotion motion = motionFor(k.saveKey());
                float hover = motion.hover.update(hovered ? 1f : 0f, now, 22f);
                float press = motion.press.update(isPressed ? 1f : 0f, now, 38f);
                float focus = motion.focus.update(isFocus ? 1f : 0f, now, 20f);
                float active = motion.active.update(base != 0xFF23252F ? 1f : 0f, now, 14f);
                float conflict = motion.conflict.update(conflicting ? 1f : 0f, now, 16f);

                // Entrance and interaction share one transform. Hover lifts subtly; press
                // compresses towards the centre without changing the stable input rectangle.
                float kt = 1f;
                if (animating) {
                    float dist = (float) Math.hypot((px + kw / 2f) - cx, (y + kh / 2f) - cy);
                    long delay = (long) (dist / maxDist * KEY_STAGGER_MS);
                    kt = Anim.progress(openMs + delay, now, KEY_ANIM_MS);
                }
                float a = Anim.easeOutCubic(kt);
                float scale = Anim.safeScale(a * (1f + hover * 0.018f - press * 0.045f));
                float lift = press * 1.4f - hover;
                if (scale < 0.9999f || scale > 1.0001f || Math.abs(lift) > 0.01f) {
                    g.pose().pushMatrix();
                    g.pose().translate(px + kw / 2f, y + kh / 2f + lift);
                    g.pose().scale(scale, scale);
                    g.pose().translate(-(px + kw / 2f), -(y + kh / 2f));
                }

                int body = Ui.mix(0xFF23252F, base, active);
                body = Ui.mix(body, 0xFF515563, hover * 0.28f);
                body = Ui.mix(body, 0xFF111218, press * 0.30f);
                int shadowY = y + 2 - Math.round(press * 1.5f);
                g.fill(px, shadowY, px + kw, shadowY + kh, Anim.alpha(0xFF12131A, a));
                g.fill(px, y, px + kw, y + kh, Anim.alpha(body, a));
                if (colorBar != 0 && active > 0.001f) {
                    int barW = Math.max(1, Math.round((kw - 2) * active));
                    g.fill(px + 1, y + 1, px + 1 + barW, y + 3, Anim.alpha(colorBar, a));
                }
                if (overflowPattern) {
                    int stripe = Anim.alpha(0x55000000, a * active);
                    for (int yy = y + 2; yy < y + kh - 1; yy += 3) {
                        g.fill(px + 1, yy, px + kw - 1, yy + 1, stripe);
                    }
                }
                g.fill(px, y, px + kw, y + 1,
                        Anim.alpha(Ui.mix(0x26FFFFFF, 0x50FFFFFF, hover), a));
                if (outline != 0) {
                    g.renderOutline(px, y, kw, kh, Anim.alpha(outline, a * active));
                }
                if (conflict > 0.001f) {
                    int conflictColor = Anim.alpha((pulseAlpha << 24) | 0xFF5555, a * conflict);
                    g.renderOutline(px, y, kw, kh, conflictColor);
                    if (kw > 4 && kh > 4) {
                        g.renderOutline(px + 1, y + 1, kw - 2, kh - 2, conflictColor);
                    }
                }
                double normX = (px + kw * 0.5 - x0) / Math.max(1.0, units * u);
                float wave = conflict > 0.001f ? ConflictPulseMath.intensity(now, normX) * conflict : 0f;
                if (wave > 0.001f && kw >= 8 && kh >= 8) {
                    int topTint = ((int) (wave * 0.08f * 255f) << 24) | 0x9E3B32;
                    int botTint = ((int) (wave * 0.03f * 255f) << 24) | 0x9E3B32;
                    g.fillGradient(px + 1, y + 1, px + kw - 1, y + kh - 1, topTint, botTint);
                    float sp = ConflictPulseMath.sheenProgress(now, normX);
                    float sa = ConflictPulseMath.sheenAlpha(now, normX) * conflict * a;
                    if (sp >= 0f && sa > 0.004f) {
                        float centerX = px + (float) (ConflictPulseMath.bandCenterFraction(sp) * kw);
                        int ss = Math.max(1, Math.round(kw / 22f));
                        int[] offsets = {-3 * ss, -ss, ss, 3 * ss};
                        float[] weights = {0.32f, 0.78f, 1.0f, 0.42f};
                        g.enableScissor(px + 1, y + 1, kw - 2, kh - 2);
                        try {
                            for (int s = 0; s < offsets.length; s++) {
                                int col = ((int) (sa * weights[s] * 0.34f * 255f) << 24) | 0xFFD9A6;
                                for (int yy = 0; yy < kh; yy++) {
                                    int sx = Math.round(centerX + offsets[s] - (yy - kh * 0.5f) * 0.7f);
                                    g.fill(sx, y + yy, sx + 1, y + yy + 1, col);
                                }
                            }
                        } finally {
                            g.disableScissor();
                        }
                    }
                    int rim = Ui.mix(0xFFB84A3E, 0xFFFFB56E, wave);
                    g.renderOutline(px, y, kw, kh, Anim.alpha(rim, wave * 0.75f));
                    g.renderOutline(px + 1, y + 1, kw - 2, kh - 2, Anim.alpha(0xFFFFD7A3, wave * 0.48f));
                }                if (hover > 0.001f) {
                    g.renderOutline(px - 1, y - 1, kw + 2, kh + 2,
                            Anim.alpha(Ui.TEXT, a * hover * 0.72f));
                }
                if (focus > 0.001f) {
                    g.renderOutline(px - 2, y - 2, kw + 4, kh + 4, Anim.alpha(Ui.ACCENT, a * focus));
                    g.renderOutline(px - 1, y - 1, kw + 2, kh + 2, Anim.alpha(Ui.ACCENT, a * focus));
                }
                if (conflict > 0.01f && kw >= 8 && kh >= 8) {
                    // Redundant glyph: conflict never depends on colour perception alone.
                    g.drawString(this.font, "!", px + 1, y, Anim.alpha(Ui.TEXT, a * conflict), false);
                }

                String label = k.label();
                int lw = this.font.width(label);
                int labelTarget = Ui.mix(labelColor, Ui.TEXT, hover * 0.16f);
                int lc = Anim.alpha(Ui.mix(Ui.TEXT_DIM, labelTarget, active), a);
                if (lw + 2 <= kw) {
                    g.drawString(this.font, label, px + (kw - lw) / 2,
                            y + (kh - this.font.lineHeight) / 2, lc, false);
                } else if (lw > 0 && kw >= 8) {
                    float textScale = Math.max(0.5f, (kw - 2f) / lw);
                    g.pose().pushMatrix();
                    g.pose().translate(px + kw / 2f, y + kh / 2f);
                    g.pose().scale(textScale, textScale);
                    g.drawString(this.font, label, -lw / 2, -this.font.lineHeight / 2, lc, false);
                    g.pose().popMatrix();
                }

                if (scale < 0.9999f || scale > 1.0001f || Math.abs(lift) > 0.01f) {
                    g.pose().popMatrix();
                }
                if (hovered || isFocus) tooltip = formatKeyTooltip(k.saveKey(), ls);
            }
        }
    }

    private static boolean anyConflict(List<Light> lights) {
        for (Light light : lights) if (light.conflict()) return true;
        return false;
    }

    private static boolean anyGroupMatch(List<Light> lights, Set<Integer> activeGroups) {
        if (activeGroups.isEmpty()) return true;
        for (Light light : lights) if (activeGroups.contains(light.groupIdx())) return true;
        return false;
    }

    /** Bindings whose keys are not part of the currently selected physical layout. */
    private int countHiddenByLayout(List<List<KeybindLayout.Key>> rows) {
        Set<String> shown = new HashSet<>();
        for (List<KeybindLayout.Key> row : rows) {
            for (KeybindLayout.Key k : row) {
                if (!k.isSpacer()) shown.add(k.saveKey());
            }
        }
        // Only mouse parts actually drawn in the current three/five-button diagram count as visible.
        for (KeybindLayout.MousePart part
                : KeybindLayout.mouseParts(SessionState.mouseButtons.hasSideButtons())) {
            shown.add(part.saveKey());
        }
        int hidden = 0;
        for (KeybindGroups.Group g : groups) {
            for (KeybindGroups.BindEntry e : g.entries()) {
                if (e.unbound()) continue;
                boolean anyVisible = false;
                for (String key : e.keySet()) {
                    if (shown.contains(key)) {
                        anyVisible = true;
                        break;
                    }
                }
                if (!anyVisible) hidden++;
            }
        }
        return hidden;
    }

    private Light pickDisplayLight(List<Light> ls, boolean solo) {
        if (solo) for (Light light : ls) {
            if (activeLegendGroups.contains(light.groupIdx())) return light;
        }
        return ls.get(0);
    }

    /** Mouse drawn to the right of the keyboard; style follows reliable runtime signals. */
    private void renderMouse(GuiGraphics g, int mouseX, int mouseY,
                             int mx, int kbY, int rowH, int rowCount, Set<String> litKeys) {
        boolean fiveButton = SessionState.mouseButtons.hasSideButtons();
        if (fiveButton && KeyboardLayoutMath.sideButtonX(mx) < 4) return;
        int mw = KeyboardLayoutMath.MOUSE_BODY_W;
        int mh = KeyboardLayoutMath.MOUSE_BODY_H;
        int my = kbY + Math.max(0, (rowH * rowCount - mh) / 2);
        List<KeybindLayout.MousePart> parts = KeybindLayout.mouseParts(fiveButton);
        KeybindLayout.MousePart hoveredPart = KeybindLayout.mousePartAt(
                parts, mx, my, mw, mh, mouseX, mouseY);

        if (fiveButton) renderIntegratedShell(g, mx, my, mw, mh);
        else {
            g.fill(mx + 1, my + 3, mx + mw + 1, my + mh + 3, Anim.alpha(0xFF12131A, mouseAlpha));
            g.fill(mx, my, mx + mw, my + mh, Anim.alpha(0xFF1A1C24, mouseAlpha));
            g.renderOutline(mx, my, mw, mh, Anim.alpha(0xFF3B3F52, mouseAlpha));
        }

        boolean solo = !activeLegendGroups.isEmpty();
        boolean showFree = SessionState.freeKeysOnly && !solo && litKeys == null;
        boolean freePaused = SessionState.freeKeysOnly && !showFree;
        if (freePaused) freeKeysPaused = true;
        long now = Util.getMillis();
        int pulseAlpha = 150 + Math.round(105f * Anim.pulse(now, 1400L));

        for (KeybindLayout.MousePart p : parts) {
            int[] bounds = KeybindLayout.mousePartBounds(p, mx, my, mw, mh);
            int px = bounds[0];
            int py = bounds[1];
            int pw = bounds[2] - bounds[0];
            int ph = bounds[3] - bounds[1];
            List<Light> ls = lightsByKey.get(p.saveKey());
            boolean hasLights = ls != null && !ls.isEmpty();
            keyRects.add(new KeyRect(px, py, px + pw, py + ph, p.saveKey()));
            boolean lit = hasLights && (litKeys == null || litKeys.contains(p.saveKey()));
            boolean soloMatch = !solo || (hasLights && anyGroupMatch(ls, activeLegendGroups));
            boolean highlight = soloMatch;
            boolean hovered = hoveredPart == p;
            KeyMotion motion = motionFor(p.saveKey());
            float hover = motion.hover.update(hovered ? 1f : 0f, now, 22f);
            float active = motion.active.update(hasLights || showFree || (freePaused && !hasLights) ? 1f : 0f,
                    now, 14f);
            boolean conflicting = lit && highlight && anyConflict(ls);
            float conflict = motion.conflict.update(conflicting ? 1f : 0f, now, 16f);

            int body = 0xFF262933;
            int edge = 0xFF3B3F52;
            boolean overflow = false;
            if (showFree) {
                body = hasLights ? 0xFF1A1C24 : 0xFF2B8A3E;
                edge = hasLights ? 0xFF2B2F3B : 0xFF51CF66;
            } else if (freePaused && !hasLights) {
                body = 0xFF1E2A22;
                edge = 0xFF2F6B41;
            } else if (lit) {
                Light light = pickDisplayLight(ls, solo);
                int color = light.color() & 0x00FFFFFF;
                body = highlight ? 0xFF000000 | color : Ui.mix(0xFF262933, 0xFF000000 | color, 0.18f);
                overflow = highlight && light.groupIdx() >= 0 && light.groupIdx() < groups.size()
                        && KeybindColors.isOverflow(groups.get(light.groupIdx()).groupKey());
            }
            int displayBody = Ui.mix(0xFF262933, body, active);
            displayBody = Ui.mix(displayBody, 0xFF515563, hover * 0.24f);
            int displayEdge = Ui.mix(edge, Ui.TEXT, hover * 0.65f);
            int aBody = Anim.alpha(displayBody, mouseAlpha);
            int aEdge = Anim.alpha(displayEdge, mouseAlpha);
            if (fiveButton) drawIntegratedPart(g, p, px, py, pw, ph, aBody, aEdge);
            else {
                g.fill(px, py, px + pw, py + ph, aBody);
                g.renderOutline(px, py, pw, ph, aEdge);
            }
            if (overflow) {
                int stripe = Anim.alpha(0x55000000, mouseAlpha * active);
                for (int yy = py + 2; yy < py + ph - 1; yy += 3) {
                    g.fill(px + 1, yy, px + pw - 1, yy + 1, stripe);
                }
            }
            if (conflict > 0.001f) {
                g.renderOutline(px, py, pw, ph,
                        Anim.alpha((pulseAlpha << 24) | 0xFF5555, mouseAlpha * conflict));
                if (pw >= 8 && ph >= 8) {
                    g.drawString(this.font, "!", px + 1, py,
                            Anim.alpha(Ui.TEXT, mouseAlpha * conflict), false);
                }
            }
            if (!p.label().isEmpty()) {
                int lw = this.font.width(p.label());
                KeybindLayout.SideLabelBox box = KeybindLayout.sideLabelBox(
                        p.saveKey(), mx, my, mw, mh, Math.max(8, lw));
                if (lw * box.textScale() <= box.w()) {
                    int lc = Anim.alpha(Ui.TEXT, mouseAlpha);
                    g.pose().pushMatrix();
                    g.pose().translate(box.centerX(), box.centerY());
                    g.pose().scale(box.textScale(), box.textScale());
                    g.drawString(this.font, p.label(), -lw / 2, -this.font.lineHeight / 2, lc, false);
                    g.pose().popMatrix();
                }
            }

            if (hovered) {
                String sideLabel = mouseSideLabel(p.saveKey());
                String keyLabel = sideLabel != null ? sideLabel : KeybindGroups.keyDisplay(p.saveKey());
                tooltip = KeyTooltip.forKey(keyLabel, hasLights ? formatTooltip(ls) : "",
                        ModLanguage.get("gui.keybindoverview.tooltip_key_unbound"),
                        ModLanguage.get("gui.keybindoverview.tooltip_key_click"));
            }
        }
    }

    private String mouseSideLabel(String saveKey) {
        String translationKey = KeybindLayout.mouseSideLabelKey(saveKey);
        if (translationKey == null) return null;
        String number = "key.mouse.4".equals(saveKey) ? "M4" : "M5";
        return ModLanguage.get(translationKey) + " (" + number + ")";
    }

    /** Programmatic long-body/top-view silhouette with a fused left thumb rest. */
    private void renderIntegratedShell(GuiGraphics g, int mx, int my, int mw, int mh) {
        int shadow = Anim.alpha(0xFF101117, mouseAlpha);
        int shell = Anim.alpha(0xFF20232C, mouseAlpha);
        int edge = Anim.alpha(0xFF505564, mouseAlpha);
        for (int yy = 0; yy < mh; yy += 2) {
            double t = (yy + 1.0) / mh;
            int inset = (int) Math.round((1.0 - Math.sin(Math.PI * t)) * mw * 0.12);
            int y1 = Math.min(mh, yy + 2);
            g.fill(mx + inset + 2, my + yy + 3, mx + mw - inset + 2, my + y1 + 3, shadow);
            g.fill(mx + inset, my + yy, mx + mw - inset, my + y1, shell);
            g.fill(mx + inset, my + yy, mx + inset + 1, my + y1, edge);
            g.fill(mx + mw - inset - 1, my + yy, mx + mw - inset, my + y1, edge);
        }
        // Thumb rest is part of the silhouette, underneath the two independent standard side keys.
        g.fill(mx - 9, my + mh * 43 / 100 + 2, mx + 5, my + mh * 90 / 100 + 3, shadow);
        g.fill(mx - 11, my + mh * 42 / 100, mx + 4, my + mh * 88 / 100, shell);
        g.fill(mx - 11, my + mh * 42 / 100, mx - 10, my + mh * 88 / 100, edge);
        g.fill(mx + 1, my + 4, mx + mw / 2 - 1, my + mh * 44 / 100,
                Anim.alpha(0x18FFFFFF, mouseAlpha));
        g.fill(mx + mw / 2, my + 7, mx + mw / 2 + 1, my + mh * 46 / 100,
                Anim.alpha(0xFF11131A, mouseAlpha));
    }

    private void drawIntegratedPart(GuiGraphics g, KeybindLayout.MousePart p,
                                    int px, int py, int pw, int ph, int body, int edge) {
        boolean main = "key.mouse.left".equals(p.saveKey()) || "key.mouse.right".equals(p.saveKey());
        boolean wheel = "key.mouse.middle".equals(p.saveKey());
        if (main) {
            g.fill(px + 2, py, px + pw - 1, py + 2, edge);
            g.fill(px + 1, py + 2, px + pw, py + ph, body);
            g.renderOutline(px + 1, py + 2, Math.max(1, pw - 1), Math.max(1, ph - 2), edge);
            g.fill(px + 3, py + 3, px + pw - 2, py + 4, Anim.alpha(0x24FFFFFF, mouseAlpha));
        } else if (wheel) {
            g.fill(px + 1, py, px + pw - 1, py + ph, body);
            g.fill(px, py + 2, px + pw, py + ph - 2, body);
            g.renderOutline(px, py + 1, pw, Math.max(1, ph - 2), edge);
            for (int yy = py + 3; yy < py + ph - 2; yy += 3) {
                g.fill(px + 2, yy, px + pw - 2, yy + 1, Anim.alpha(0xFF11131A, mouseAlpha));
            }
        } else {
            g.fill(px + 1, py + 1, px + pw + 1, py + ph + 1,
                    Anim.alpha(0xFF111218, mouseAlpha));
            g.fill(px, py, px + pw, py + ph, body);
            g.renderOutline(px, py, pw, ph, edge);
            g.fill(px + 1, py + 1, px + pw - 1, py + 2, Anim.alpha(0x20FFFFFF, mouseAlpha));
        }
    }

    private String formatKeyTooltip(String saveKey, List<Light> lights) {
        String details = lights == null || lights.isEmpty() ? "" : formatTooltip(lights);
        return KeyTooltip.forKey(KeybindGroups.keyDisplay(saveKey), details,
                ModLanguage.get("gui.keybindoverview.tooltip_key_unbound"),
                ModLanguage.get("gui.keybindoverview.tooltip_key_click"));
    }

    private String formatTooltip(List<Light> ls) {
        List<KeyboardConflictSupport.Item> items = new ArrayList<>();
        for (Light l : ls) {
            String modName = l.groupIdx() >= 0 && l.groupIdx() < groups.size()
                    ? groups.get(l.groupIdx()).displayName() : "?";
            items.add(new KeyboardConflictSupport.Item(modName, l.display(), l.keyText(),
                    KeyboardConflictSupport.toLevel(l.entry().conflict())));
        }
        return KeyboardConflictSupport.buildBody(items, new KeyboardConflictSupport.Labels(
                ModLanguage.get("gui.keybindoverview.tooltip_conflict_hard"),
                ModLanguage.get("gui.keybindoverview.tooltip_conflict_potential"),
                ModLanguage.get("gui.keybindoverview.tooltip_conflict_soft"),
                ModLanguage.get("gui.keybindoverview.tooltip_coexist_ok"),
                ModLanguage.get("gui.keybindoverview.tooltip_more")), 16);
    }
    private static String clip(net.minecraft.client.gui.Font font, String s, int maxWidth) {
        return KeybindOverviewScreen.clip(font, s, maxWidth);
    }

    private String legendLabel(KeybindGroups.Group grp) {
        long bound = grp.entries().stream().filter(e -> !e.unbound()).count();
        int total = grp.entries().size();
        return bound < total
                ? grp.displayName() + " (" + bound + "/" + total + ")"
                : grp.displayName() + " (" + total + ")";
    }

    private void updateActiveLegendGroups() {
        activeLegendGroups.clear();
        if (hoveredLegendGroup >= 0) {
            activeLegendGroups.add(hoveredLegendGroup);
        } else if (soloSticky && soloIndex >= 0 && soloIndex < groups.size()) {
            activeLegendGroups.add(soloIndex);
        } else {
            for (int i = 0; i < groups.size(); i++) {
                if (SessionState.isKeyboardGroupLocked(groups.get(i).groupKey())) activeLegendGroups.add(i);
            }
        }
    }

    private int legendRowStep() {
        return legendRows >= 3 ? 12 : 14;
    }

    private int computeLegendHeight(int availableHeight) {
        int left = (this.width - KeyboardLayoutMath.contentWidth(this.width)) / 2 + Ui.S12;
        int right = (this.width - KeyboardLayoutMath.contentWidth(this.width)) / 2 + KeyboardLayoutMath.contentWidth(this.width) - Ui.S8;
        int rows = 1;
        int x = left;
        int maxTextW = Math.max(1, right - left - 28);
        for (KeybindGroups.Group grp : groups) {
            int totalW = 14 + Math.min(this.font.width(legendLabel(grp)), maxTextW) + 14;
            if (x + totalW > right && x > left) {
                x = left;
                rows++;
            }
            x += totalW;
        }
        legendRows = rows;
        int rowStep = legendRowStep();
        int wanted = 18 + rows * rowStep;
        int height = KeyboardLayoutMath.legendHeight(rows, availableHeight);
        legendScrollable = wanted > height;
        if (!legendScrollable) legendSmooth.setImmediate(0);
        return height;
    }

    private void renderLegend(GuiGraphics g, int mouseX, int mouseY, int legendY, int legendH) {
        legendRects.clear();
        int rowStep = legendRowStep();
        int top = legendY + 14;
        int visibleRows = Math.max(1, (legendH - 18) / rowStep);
        legendViewTop = top;
        legendViewH = visibleRows * rowStep;
        legendViewBottom = top + legendViewH;
        legendViewStep = rowStep;
        legendSmooth.setBounds(legendRows * rowStep, legendViewH);
        double ls = legendSmooth.update(Util.getMillis());
        renderedLegendScroll = ls;
        int firstRow = SmoothScroll.firstDrawnIndex(ls, rowStep, legendRows);
        int lastRow = SmoothScroll.lastDrawnExclusive(ls, rowStep, legendViewH, legendRows);

        int left = (this.width - KeyboardLayoutMath.contentWidth(this.width)) / 2 + Ui.S12;
        int right = (this.width - KeyboardLayoutMath.contentWidth(this.width)) / 2 + KeyboardLayoutMath.contentWidth(this.width) - Ui.S8;
        String cb = ModLanguage.get("gui.keybindoverview.colorblind") + ": "
                + ModLanguage.get(KeybindColors.isColorblind()
                ? "gui.keybindoverview.on" : "gui.keybindoverview.off");
        int cbW = this.font.width(cb);
        int cbX = right - cbW;
        int hintRoom = Math.max(0, cbX - left - (legendScrollable ? 34 : 8));
        g.drawString(this.font, clip(this.font, ModLanguage.get("gui.keybindoverview.legend_hint"), hintRoom),
                left, top - 12, Anim.alpha(Ui.TEXT_DIM, legendAlpha), false);
        boolean cbHover = mouseX >= cbX - 2 && mouseX <= cbX + cbW && mouseY >= top - 13 && mouseY < top - 1;
        float cbh = colorblindHover.update(cbHover ? 1f : 0f, Util.getMillis(), 22f);
        g.drawString(this.font, cb, cbX, top - 12,
                Anim.alpha(Ui.mix(Ui.TEXT_DIM, Ui.TEXT, cbh), legendAlpha), false);

        if (legendScrollable) {
            // Placed left of the colour-blind toggle so the two hit areas cannot overlap.
            int ax = cbX - 26;
            Ui.triangle(g, ax + 4, top - 9, false, renderedLegendScroll > 0.5 ? Ui.TEXT : Ui.TEXT_FAINT);
            Ui.triangle(g, ax + 16, top - 9, true, renderedLegendScroll < legendSmooth.maxScroll() - 0.5 ? Ui.TEXT : Ui.TEXT_FAINT);
            uiRects.add(new int[]{ax - 2, top - 13, ax + 10, top - 1, 0});
            uiRects.add(new int[]{ax + 10, top - 13, ax + 22, top - 1, 1});
        }
        // registered last so the arrows above keep priority
        uiRects.add(new int[]{cbX - 2, top - 13, cbX + cbW, top - 1, 2});
        for (int[] rect : uiRects) {
            if (mouseX >= rect[0] && mouseX <= rect[2] && mouseY >= rect[1] && mouseY <= rect[3]) {
                String key = rect[4] == 2 ? "colorblind" : rect[4] == 0 ? "scroll_up" : "scroll_down";
                Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip." + key, mouseX, mouseY);
            }
        }

        int x = left;
        int row = 0;
        int maxTextW = Math.max(1, right - left - 28);
        g.enableScissor(left - 4, legendViewTop, right + 2, legendViewBottom);
        try {
        for (int gi = 0; gi < groups.size(); gi++) {
            KeybindGroups.Group grp = groups.get(gi);
            int color = groupColor.getOrDefault(grp.groupKey(), 0xFF888888);
            String text = legendLabel(grp);
            int textW = Math.min(this.font.width(text), maxTextW);
            int totalW = 14 + textW + 14;
            if (x + totalW > right && x > left) {
                x = left;
                row++;
            }
            if (row < firstRow) {
                x += totalW;
                continue;
            }
            if (row >= lastRow) break;
            int y = SmoothScroll.rowScreenY(top, rowStep, row, ls);
            boolean hovered = mouseY >= legendViewTop && mouseY < legendViewBottom && mouseX >= x && mouseX <= x + totalW && mouseY >= y && mouseY < y + 11;
            boolean kbSelected = soloSticky && gi == soloIndex;
            boolean locked = SessionState.isKeyboardGroupLocked(grp.groupKey());
            if (hovered) {
                hoveredLegendGroup = gi;
                Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.legend_entry", mouseX, mouseY);
            }
            long now = Util.getMillis();
            KeyMotion motion = motionFor("legend:" + grp.groupKey());
            float hover = motion.hover.update(hovered ? 1f : 0f, now, 22f);
            float selected = motion.active.update(kbSelected || locked ? 1f : 0f, now, 16f);
            float emphasis = Math.max(hover, selected);
            if (emphasis > 0.001f) {
                g.fill(x - 2, y - 1, x + totalW, y + 11,
                        Anim.alpha(locked ? 0x3866CCFF : 0x30FFFFFF, legendAlpha * emphasis));
            }
            if (locked) {
                g.renderOutline(x - 2, y - 1, totalW + 2, 12, Anim.alpha(Ui.ACCENT, legendAlpha));
                g.drawString(this.font, "✓", x + totalW - 12, y,
                        Anim.alpha(Ui.OK, legendAlpha), true);
            }
            g.fill(x, y + 1, x + 8, y + 9, Anim.alpha(0xFF000000 | color, legendAlpha));
            if (KeybindColors.isOverflow(grp.groupKey())) {
                int stripe = Anim.alpha(0x66000000, legendAlpha);
                for (int yy = y + 2; yy < y + 8; yy += 2) {
                    g.fill(x + 1, yy, x + 7, yy + 1, stripe);
                }
            }
            g.renderOutline(x, y + 1, 8, 8, Anim.alpha(0xFF101014, legendAlpha));
            IndexMarquee.draw(g, this.font, text, x + 12, y, textW,
                    Anim.alpha(Ui.mix(Ui.TEXT_DIM, Ui.TEXT, emphasis), legendAlpha), true,
                    now, hovered, motion.marquee);
            legendRects.add(new int[]{x - 2, y - 1, x + totalW, y + 11, gi});
            x += totalW;
        }
        } finally { g.disableScissor(); }
    }


    Screen kbo$parent() { return parent; }
}

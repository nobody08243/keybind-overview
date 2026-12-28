package com.keybindoverview;

import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.Platform;
import org.lwjgl.system.windows.User32;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Keyboard-layout view of every bound key. Physical keys light up in their owning mod's
 * color (20-color palette, cycling); conflicts pulse red; combo filters (modifier buttons
 * + misc-combo toggle) light only the keys participating in matching combos; the legend
 * below lets you hover-solo a mod and click to edit its color.
 */
public class KeybindKeyboardScreen extends Screen {

    private static final int TOOLBAR_H = 74;
    private static final int LEGEND_RESERVED = 46;
    /** Radial stagger: keys further from the centre start later, so the board blooms outward. */
    private static final long KEY_STAGGER_MS = 180;
    private static final long KEY_ANIM_MS = 220;
    private static final long KEY_ANIM_TOTAL_MS = KEY_STAGGER_MS + KEY_ANIM_MS + 40;
    private static final long MOUSE_DELAY_MS = 160;
    private static final long LEGEND_DELAY_MS = 200;

    private final Screen parent;

    private String activeModifier = null;
    private boolean miscComboOnly = false;
    private int hoveredLegendGroup = -1;
    private int legendScroll = 0;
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
    private EditBox searchBox;
    private String searchQ = "";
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
    }

    private final Map<String, KeyMotion> motions = new HashMap<>();
    private String pressedKey;
    private long pressedUntilMs;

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

    private static Integer mouseButtonCount = null;

    /**
     * Real button count of the player's mouse via Win32 SM_CMOUSEBUTTONS (LWJGL User32
     * binding) - 2/3 for plain mice, 5+ for side-button mice. DPI adjust buttons are
     * handled inside mouse firmware and invisible to the OS, so they are a config toggle
     * instead. Non-Windows falls back to 3.
     */
    private static int mouseButtons() {
        if (mouseButtonCount == null) {
            try {
                // Non-Windows defaults to 5 so side buttons (mouse4/mouse5) remain visible on Linux/macOS
                int n = Platform.get() == Platform.WINDOWS
                        ? User32.GetSystemMetrics(83 /* SM_CMOUSEBUTTONS */) : 5;
                mouseButtonCount = n <= 0 ? 5 : Math.min(n, 8);
            } catch (Throwable t) {
                mouseButtonCount = 5;
            }
        }
        return mouseButtonCount;
    }

    public KeybindKeyboardScreen(Screen parent) {
        super(Component.translatable("gui.keybindoverview.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        buildModel();
        SearchUtil.invalidateCaches(); // resource packs may have changed since last time

        int row1Gap = Ui.S4;
        int contentW = Ui.wideW(this.width);
        int contentX = Ui.wideX(this.width);
        int maxR1 = contentW;
        int[] r1Base = {76, 98, 66, 80, 52};
        int r1Sum = 0;
        for (int w : r1Base) r1Sum += w;
        r1Sum += row1Gap * (r1Base.length - 1);
        float r1Scale = r1Sum > maxR1
                ? (float) (maxR1 - row1Gap * (r1Base.length - 1)) / (r1Sum - row1Gap * (r1Base.length - 1))
                : 1f;
        int bw0 = Math.max(32, (int) (r1Base[0] * r1Scale));
        int bw1 = Math.max(32, (int) (r1Base[1] * r1Scale));
        int bw2 = Math.max(30, (int) (r1Base[2] * r1Scale));
        int bw3 = Math.max(32, (int) (r1Base[3] * r1Scale));
        int bw4 = Math.max(28, (int) (r1Base[4] * r1Scale));
        int x = contentX;
        addRenderableWidget(Button.builder(Component.translatable("gui.keybindoverview.view_list"),
                b -> closeTo(parent)).bounds(x, 26, bw0, Ui.BTN_H).build());
        x += bw0 + row1Gap;
        Button misc = Button.builder(miscLabel(), b -> {
            miscComboOnly = !miscComboOnly;
            if (miscComboOnly) activeModifier = null;
            refreshToggleLabels();
        }).bounds(x, 26, bw1, 18).build();
        miscButton = misc;
        addRenderableWidget(misc);
        x += bw1 + row1Gap;
        Button dpi = Button.builder(dpiLabel(), b -> {
            KeybindColors.setDpiButton(!KeybindColors.isDpiButton());
            b.setMessage(dpiLabel());
        }).bounds(x, 26, bw2, 18).build();
        addRenderableWidget(dpi);
        x += bw2 + row1Gap;
        freeKeysButton = Button.builder(freeKeysLabel(), b -> {
            SessionState.freeKeysOnly = !SessionState.freeKeysOnly;
            b.setMessage(freeKeysLabel());
        }).bounds(x, 26, bw3, 18).build();
        addRenderableWidget(freeKeysButton);
        x += bw3 + row1Gap;
        layoutButton = Button.builder(layoutLabel(), b -> {
            KeybindLayout.LayoutMode[] modes = KeybindLayout.LayoutMode.values();
            SessionState.layoutMode = modes[(SessionState.layoutMode.ordinal() + 1) % modes.length];
            b.setMessage(layoutLabel());
        }).bounds(x, 26, bw4, 18).build();
        addRenderableWidget(layoutButton);

        int mx = contentX;
        int my = 50;
        int availR2 = contentW;
        int modCount = KeybindLayout.MODIFIER_KEYS.size();
        int modGap = 3;
        int minSearchW = Math.min(72, Math.max(44, availR2 / 3));
        int maxModTotal = availR2 - minSearchW - 6;
        int modW = Math.min(50, Math.max(22, (maxModTotal - modGap * (modCount - 1)) / modCount));
        modifierButtons.clear();
        for (String modKey : KeybindLayout.MODIFIER_KEYS) {
            Button b = Button.builder(modLabel(modKey), btn -> {
                activeModifier = activeModifier != null && activeModifier.equals(modKey) ? null : modKey;
                if (activeModifier != null) miscComboOnly = false;
                refreshToggleLabels();
            }).bounds(mx, my, modW, 16).build();
            modifierButtons.add(b);
            addRenderableWidget(b);
            mx += modW + modGap;
        }
        int searchX = mx + Ui.S4;
        int searchW = Math.max(40, contentX + contentW - searchX);
        searchBox = new EditBox(this.font, searchX, my, searchW, Ui.BTN_H, Component.empty());
        searchBox.setHint(Component.translatable("gui.keybindoverview.search_hint"));
        searchBox.setMaxLength(60);
        searchQ = SessionState.searchQuery.trim().toLowerCase(Locale.ROOT);
        searchBox.setValue(SessionState.searchQuery);
        searchBox.setResponder(s -> {
            SessionState.searchQuery = s;
            searchQ = s.trim().toLowerCase(Locale.ROOT);
        });
        addRenderableWidget(searchBox);
        if (freshOpen) {
            // added() ran just before init(), so this is a real open and not a resize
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
    }

    private Component miscLabel() {
        return Component.literal(Ui.toggle(miscComboOnly) + I18n.get("gui.keybindoverview.misc_combo"));
    }

    private Component dpiLabel() {
        return Component.literal(Ui.toggle(KeybindColors.isDpiButton()) + I18n.get("gui.keybindoverview.dpi_key"));
    }

    private Component freeKeysLabel() {
        return Component.literal(Ui.toggle(SessionState.freeKeysOnly) + I18n.get("gui.keybindoverview.free_keys"));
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
        int x = Math.max(0, Ui.wideX(this.width) - Ui.S8);
        int w = Math.min(this.width - x, Ui.wideW(this.width) + 2 * Ui.S8);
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
        if (transition.tick()) return true;
        if (transition.closing()) return true;
        if (!transition.inputReady()) return true;
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int[] r : uiRects) {
                if (event.x() >= r[0] && event.x() <= r[2] && event.y() >= r[1] && event.y() <= r[3]) {
                    if (r[4] == 0) {
                        legendScroll--;
                    } else if (r[4] == 1) {
                        legendScroll++;
                    } else {
                        KeybindColors.setColorblind(!KeybindColors.isColorblind());
                        buildModel();
                    }
                    return true;
                }
            }
            for (int[] r : legendRects) {
                if (event.x() >= r[0] && event.x() <= r[2] && event.y() >= r[1] && event.y() <= r[3]) {
                    KeybindGroups.Group g = groups.get(r[4]);
                    closeTo(new ColorPickerScreen(this, g.groupKey(), g.displayName()));
                    return true;
                }
            }
            for (KeyRect kr : keyRects) {
                if (event.x() >= kr.x0() && event.x() < kr.x1()
                        && event.y() >= kr.y0() && event.y() < kr.y1()) {
                    // Hold the cap down until release. If the click opens another screen, the
                    // short exit transition still displays the press instead of snapping away.
                    pressedKey = kr.saveKey();
                    pressedUntilMs = Long.MAX_VALUE;
                    if (lightsByKey.containsKey(kr.saveKey())) {
                        closeTo(new KeybindOverviewScreen(this, kr.saveKey()));
                        return true;
                    }
                }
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
        if (legendScrollable && mouseY > this.height - computeLegendHeight()) {
            legendScroll += scrollY > 0 ? -1 : 1;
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
        if (!searchBox.isFocused()) {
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
        return super.keyPressed(event);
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
        if (focusSaveKey != null || soloSticky) {
            String hint = I18n.get("gui.keybindoverview.kb_nav_hint");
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
        legendAlpha = Anim.enabled()
                ? Anim.easeOutCubic(Anim.progress(openMs + Anim.dur(LEGEND_DELAY_MS), now, Anim.dur(220)))
                : 1f;
        float mouseT = Anim.enabled()
                ? Anim.easeOutCubic(Anim.progress(openMs + Anim.dur(MOUSE_DELAY_MS), now, Anim.dur(260)))
                : 1f;
        mouseAlpha = mouseT;
        int mouseOffset = (int) ((1f - mouseT) * 28f);

        int contentW = Ui.wideW(this.width);
        int contentX = Ui.wideX(this.width);

        int legendH = computeLegendHeight();
        // Render legend first so hoveredLegendGroup is fresh for the keyboard & mouse below
        renderLegend(g, mouseX, mouseY, legendH);
        // Mouse hover wins; otherwise the keyboard solo ([ / ]) drives it.
        if (hoveredLegendGroup == -1 && soloSticky && soloIndex >= 0 && soloIndex < groups.size()) {
            hoveredLegendGroup = soloIndex;
        }

        List<List<KeybindLayout.Key>> activeRows = KeybindLayout.rowsFor(SessionState.layoutMode);
        hiddenByLayout = countHiddenByLayout(activeRows);
        Set<String> litKeys = activeComboKeys();
        double maxUnits = maxUnits(activeRows);
        int mouseAreaW = 76; // 52px mouse body + 16px side-button protrusion + 8px gap
        int availH = Math.max(60, this.height - TOOLBAR_H - legendH - 12);
        int u = (int) Math.max(8, Math.min(40, Math.min((double) (contentW - 24 - mouseAreaW) / maxUnits,
                (double) availH / activeRows.size())));
        int rowH = u;
        int kbY = TOOLBAR_H + Math.max(0, (availH - rowH * activeRows.size()) / 2) - 4;
        int x0 = contentX + (int) ((contentW - mouseAreaW - maxUnits * u) / 2);
        focusSeen = false;
        renderKeyboard(g, mouseX, mouseY, x0, u, rowH, kbY, activeRows, litKeys);
        if (focusSaveKey != null && !focusSeen) focusSaveKey = null; // layout changed under us
        renderMouse(g, mouseX, mouseY, x0 + (int) (maxUnits * u) + 22 + mouseOffset,
                kbY, rowH, activeRows.size(), litKeys);
        int noticeY = this.height - legendH - 12;
        if (hiddenByLayout > 0) {
            g.drawCenteredString(this.font,
                    KeybindOverviewScreen.clip(this.font,
                            I18n.get("gui.keybindoverview.layout_hidden", hiddenByLayout), this.width - 16),
                    this.width / 2, noticeY, 0xFFFFD97A);
            noticeY -= 11;
        }
        if (freeKeysPaused) {
            g.drawCenteredString(this.font,
                    KeybindOverviewScreen.clip(this.font,
                            I18n.get("gui.keybindoverview.free_keys_paused"), this.width - 16),
                    this.width / 2, noticeY, 0xFFFFD97A);
        }

        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.fill(0, 0, this.width, this.height, overlay);
        }

        if (tooltip != null) {
            List<String> lines = List.of(tooltip.split("\n"));
            int lineH = 11;
            int w = 0;
            for (String s : lines) w = Math.max(w, this.font.width(s));
            int h = lines.size() * lineH;
            int tx = Math.min(mouseX + 8, this.width - w - 10);
            int ty = Math.min(mouseY + 12, this.height - h - 8);
            g.fill(tx - 3, ty - 3, tx + w + 3, ty + h + 3, 0xF0101018);
            g.renderOutline(tx - 3, ty - 3, w + 6, h + 6, 0xFF3B3F52);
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
        boolean qActive = !searchQ.isEmpty();
        boolean solo = hoveredLegendGroup != -1;
        boolean freeOnly = SessionState.freeKeysOnly && !qActive && !solo && !comboFilter;
        // Never silently drop the free-key overlay: keep showing it (dimmed) and say so.
        boolean freeSuppressed = SessionState.freeKeysOnly && !freeOnly;
        if (freeSuppressed) freeKeysPaused = true;
        long now = Util.getMillis();
        int pulseAlpha = 150 + Math.round(105f * Anim.pulse(now, 1400L));
        boolean animating = now - openMs < KEY_ANIM_TOTAL_MS;

        double units = maxUnits(rows);
        float cx = x0 + (float) (units * u) / 2f;
        float cy = kbY + (float) (rows.size() * rowH) / 2f;
        float maxDist = Math.max(1f, (float) Math.hypot(units * u / 2f, rows.size() * rowH / 2f));

        for (int ri = 0; ri < rows.size(); ri++) {
            int y = kbY + ri * rowH;
            double ux = 0;
            for (KeybindLayout.Key k : rows.get(ri)) {
                int px = (int) (x0 + ux * u);
                int kw = Math.max(4, (int) (k.widthUnits() * u) - 2);
                int kh = Math.max(4, (int) (k.heightUnits() * rowH) - 2);
                ux += k.widthUnits();
                if (k.isSpacer()) continue;
                keyRects.add(new KeyRect(px, y, px + kw, y + kh, k.saveKey()));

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
                    Light light = pickDisplayLight(k.saveKey(), ls, solo, qActive);
                    boolean soloMatch = !solo || anyGroupMatch(ls, hoveredLegendGroup);
                    boolean queryMatch = !qActive || lightsMatchQ(k.saveKey(), ls, searchQ);
                    highlight = soloMatch && queryMatch;
                    int color = light.color() & 0x00FFFFFF;
                    if (highlight) {
                        base = Ui.muted(color, 0.45f, 0.78f);
                        colorBar = 0xFF000000 | color;
                        labelColor = Ui.TEXT;
                    } else {
                        base = Ui.PANEL_INNER;
                        labelColor = Ui.TEXT_FAINT;
                    }
                    overflowPattern = highlight && light.groupIdx() < groups.size()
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
                if (hover > 0.001f) {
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
                if (hasLights && (hovered || isFocus)) tooltip = formatTooltip(ls);
            }
        }
    }

    private static boolean anyConflict(List<Light> lights) {
        for (Light light : lights) if (light.conflict()) return true;
        return false;
    }

    private boolean anyGroupMatch(List<Light> lights, int wanted) {
        for (Light light : lights) if (light.groupIdx() == wanted) return true;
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
        // Mouse buttons live in the mouse drawing, not in the keyboard rows.
        for (int b = 0; b <= 8; b++) shown.add("key.mouse." + (b == 0 ? "left" : b == 1 ? "right" : b == 2 ? "middle" : b));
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

    private Light pickDisplayLight(String saveKey, List<Light> ls, boolean solo, boolean qActive) {
        if (solo) {
            for (Light l : ls) {
                if (l.groupIdx() == hoveredLegendGroup) return l;
            }
        }
        if (qActive) {
            if (!SearchUtil.matchesAny(searchQ, List.of(SearchUtil.Hay.key(saveKey)))) {
                for (Light l : ls) {
                    if (lightMatchesQ(l, searchQ)) return l;
                }
            }
        }
        return ls.get(0);
    }

    private boolean lightMatchesQ(Light l, String q) {
        KeybindGroups.Group g = l.groupIdx() < groups.size() ? groups.get(l.groupIdx()) : null;
        return SearchUtil.matchesEntry(q, l.entry(), g);
    }

    private boolean lightsMatchQ(String saveKey, List<Light> ls, String q) {
        if (SearchUtil.matchesAny(q, List.of(SearchUtil.Hay.key(saveKey)))) return true;
        for (Light l : ls) {
            if (lightMatchesQ(l, q)) return true;
        }
        return false;
    }

    /** Mouse drawn to the right of the keyboard; style follows the detected hardware. */
    private void renderMouse(GuiGraphics g, int mouseX, int mouseY,
                             int mx, int kbY, int rowH, int rowCount, Set<String> litKeys) {
        if (mx + 52 > this.width - 4) return;
        int mw = 52;
        int mh = 80;
        int my = kbY + Math.max(0, (rowH * rowCount - mh) / 2);
        List<KeybindLayout.MousePart> parts =
                KeybindLayout.mouseParts(mouseButtons(), KeybindColors.isDpiButton());

        g.fill(mx + 1, my + 3, mx + mw + 1, my + mh + 3, Anim.alpha(0xFF12131A, mouseAlpha));
        g.fill(mx, my, mx + mw, my + mh, Anim.alpha(0xFF1A1C24, mouseAlpha));
        g.renderOutline(mx, my, mw, mh, Anim.alpha(0xFF3B3F52, mouseAlpha));

        boolean solo = hoveredLegendGroup != -1;
        boolean qActive = !searchQ.isEmpty();
        boolean showFree = SessionState.freeKeysOnly && !qActive && !solo && litKeys == null;
        boolean freePaused = SessionState.freeKeysOnly && !showFree;
        if (freePaused) freeKeysPaused = true;
        long now = Util.getMillis();
        int pulseAlpha = 150 + Math.round(105f * Anim.pulse(now, 1400L));

        for (KeybindLayout.MousePart p : parts) {
            int px = (int) (mx + p.fx0() * mw);
            int py = (int) (my + p.fy0() * mh);
            int pw = Math.max(3, (int) ((p.fx1() - p.fx0()) * mw));
            int ph = Math.max(3, (int) ((p.fy1() - p.fy0()) * mh));
            boolean isDpi = p.saveKey() == null;
            List<Light> ls = isDpi ? null : lightsByKey.get(p.saveKey());
            boolean hasLights = ls != null && !ls.isEmpty();
            boolean lit = hasLights && (litKeys == null || litKeys.contains(p.saveKey()));
            boolean soloMatch = !solo || (hasLights && anyGroupMatch(ls, hoveredLegendGroup));
            boolean queryMatch = !qActive || (hasLights && lightsMatchQ(p.saveKey(), ls, searchQ));
            boolean highlight = soloMatch && queryMatch;
            boolean hovered = mouseX >= px && mouseX < px + pw && mouseY >= py && mouseY < py + ph;
            String id = isDpi ? "mouse:dpi" : p.saveKey();
            KeyMotion motion = motionFor(id);
            float hover = motion.hover.update(hovered ? 1f : 0f, now, 22f);
            float active = motion.active.update(isDpi ? 0f : (hasLights || showFree || (freePaused && !hasLights) ? 1f : 0f), now, 14f);
            boolean conflicting = !isDpi && lit && highlight && anyConflict(ls);
            float conflict = motion.conflict.update(conflicting ? 1f : 0f, now, 16f);

            int body = 0xFF262933;
            int edge = 0xFF3B3F52;
            boolean overflow = false;
            if (isDpi) {
                body = 0xFF262933;
                edge = 0xFF4A4F63;
            } else if (showFree) {
                body = hasLights ? 0xFF1A1C24 : 0xFF2B8A3E;
                edge = hasLights ? 0xFF2B2F3B : 0xFF51CF66;
            } else if (freePaused && !hasLights) {
                body = 0xFF1E2A22;
                edge = 0xFF2F6B41;
            } else if (lit) {
                Light light = pickDisplayLight(p.saveKey(), ls, solo, qActive);
                int color = light.color() & 0x00FFFFFF;
                body = highlight ? 0xFF000000 | color : Ui.mix(0xFF262933, 0xFF000000 | color, 0.18f);
                overflow = highlight && light.groupIdx() < groups.size()
                        && KeybindColors.isOverflow(groups.get(light.groupIdx()).groupKey());
            }
            int displayBody = Ui.mix(0xFF262933, body, active);
            displayBody = Ui.mix(displayBody, 0xFF515563, hover * 0.24f);
            int displayEdge = Ui.mix(edge, Ui.TEXT, hover * 0.65f);
            g.fill(px, py, px + pw, py + ph, Anim.alpha(displayBody, mouseAlpha));
            if (overflow) {
                int stripe = Anim.alpha(0x55000000, mouseAlpha * active);
                for (int yy = py + 2; yy < py + ph - 1; yy += 3) {
                    g.fill(px + 1, yy, px + pw - 1, yy + 1, stripe);
                }
            }
            g.renderOutline(px, py, pw, ph, Anim.alpha(displayEdge, mouseAlpha));
            if (conflict > 0.001f) {
                g.renderOutline(px, py, pw, ph,
                        Anim.alpha((pulseAlpha << 24) | 0xFF5555, mouseAlpha * conflict));
                if (pw >= 8 && ph >= 8) {
                    g.drawString(this.font, "!", px + 1, py,
                            Anim.alpha(Ui.TEXT, mouseAlpha * conflict), false);
                }
            }
            if (isDpi) {
                g.drawCenteredString(this.font, "DPI", px + pw / 2,
                        py + (ph - this.font.lineHeight) / 2 + 1,
                        Anim.alpha(Ui.TEXT_DIM, mouseAlpha));
            }

            if (hovered) {
                if (isDpi) tooltip = I18n.get("gui.keybindoverview.dpi_key");
                else if (hasLights) tooltip = formatTooltip(ls);
                else tooltip = I18n.get("gui.keybindoverview.unbound");
            }
        }

        // Extra chips below the mouse body for bound mouse6..mouse8 on any platform.
        int chipY = my + mh + 4;
        for (int btn = 5; btn <= 7; btn++) {
            String key = "key.mouse." + (btn + 1);
            List<Light> ls = lightsByKey.get(key);
            boolean idle = ls == null || ls.isEmpty();
            if (idle) ls = List.of();
            boolean lit = !idle && (litKeys == null || litKeys.contains(key));
            boolean soloMatch = !solo || anyGroupMatch(ls, hoveredLegendGroup);
            boolean queryMatch = !qActive || (!idle && lightsMatchQ(key, ls, searchQ));
            boolean highlight = lit && soloMatch && queryMatch;
            int ch = 12;
            boolean hovered = mouseX >= mx - 1 && mouseX < mx + mw + 1
                    && mouseY >= chipY - 1 && mouseY < chipY + ch + 1;
            KeyMotion motion = motionFor(key);
            float hover = motion.hover.update(hovered ? 1f : 0f, now, 22f);
            float active = motion.active.update(highlight ? 1f : 0f, now, 14f);
            int color = idle ? 0xFF262933 : (pickDisplayLight(key, ls, solo, qActive).color() & 0x00FFFFFF);
            int body = Ui.mix(0xFF262933, 0xFF000000 | color, active);
            body = Ui.mix(body, 0xFF515563, hover * 0.24f);
            g.fill(mx, chipY, mx + mw, chipY + ch, Anim.alpha(body, mouseAlpha));
            if (highlight && !idle) {
                Light chipLight = pickDisplayLight(key, ls, solo, qActive);
                if (chipLight.groupIdx() < groups.size()
                        && KeybindColors.isOverflow(groups.get(chipLight.groupIdx()).groupKey())) {
                    int stripe = Anim.alpha(0x55000000, mouseAlpha * active);
                    for (int yy = chipY + 2; yy < chipY + ch - 1; yy += 3) {
                        g.fill(mx + 1, yy, mx + mw - 1, yy + 1, stripe);
                    }
                }
            }
            g.renderOutline(mx, chipY, mw, ch,
                    Anim.alpha(Ui.mix(0xFF3B3F52, Ui.TEXT, hover * 0.75f), mouseAlpha));
            g.drawCenteredString(this.font, "M" + (btn + 1), mx + mw / 2, chipY + 2,
                    Anim.alpha(Ui.mix(idle ? Ui.TEXT_FAINT : Ui.TEXT_DIM, 0xFF101014, active), mouseAlpha));
            if (hovered && !idle) tooltip = formatTooltip(ls);
            chipY += ch + 2;
        }
    }

    private String formatTooltip(List<Light> ls) {
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(ls.size(), 8);
        for (int i = 0; i < limit; i++) {
            Light l = ls.get(i);
            String modName = l.groupIdx() < groups.size()
                    ? groups.get(l.groupIdx()).displayName() : "?";
            if (i > 0) sb.append('\n');
            // Not colour-only: conflicting rows are marked in text too.
            sb.append(l.conflict() ? "! " : "  ");
            sb.append('[').append(modName).append("] ").append(l.display()).append(" : ").append(l.keyText());
        }
        if (ls.size() > limit) {
            sb.append("\n+").append(ls.size() - limit).append(" ")
                    .append(I18n.get("gui.keybindoverview.tooltip_more"));
        }
        return sb.toString();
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

    private int legendRowStep() {
        return legendRows >= 3 ? 12 : 14;
    }

    private int computeLegendHeight() {
        int left = Ui.wideX(this.width) + Ui.S12;
        int right = Ui.wideX(this.width) + Ui.wideW(this.width) - Ui.S8;
        int rows = 1;
        int x = left;
        for (KeybindGroups.Group grp : groups) {
            int totalW = 14 + this.font.width(legendLabel(grp)) + 14;
            if (x + totalW > right && x > left) {
                x = left;
                rows++;
            }
            x += totalW;
        }
        legendRows = rows;
        int rowStep = legendRowStep();
        int wanted = 18 + rows * rowStep;
        int maxH = Math.max(LEGEND_RESERVED, this.height / 2);
        legendScrollable = wanted > maxH;
        if (!legendScrollable) legendScroll = 0;
        return Math.max(LEGEND_RESERVED, Math.min(maxH, wanted));
    }

    private void renderLegend(GuiGraphics g, int mouseX, int mouseY, int legendH) {
        legendRects.clear();
        int rowStep = legendRowStep();
        int top = this.height - legendH + 14;
        int visibleRows = Math.max(1, (legendH - 18) / rowStep);
        int maxScroll = Math.max(0, legendRows - visibleRows);
        legendScroll = Math.max(0, Math.min(maxScroll, legendScroll));

        int left = Ui.wideX(this.width) + Ui.S12;
        int right = Ui.wideX(this.width) + Ui.wideW(this.width) - Ui.S8;
        g.drawString(this.font, I18n.get("gui.keybindoverview.legend_hint"), left, top - 12,
                Anim.alpha(Ui.TEXT_DIM, legendAlpha), false);

        String cb = I18n.get("gui.keybindoverview.colorblind") + ": "
                + I18n.get(KeybindColors.isColorblind()
                ? "gui.keybindoverview.on" : "gui.keybindoverview.off");
        int cbW = this.font.width(cb);
        int cbX = right - cbW;
        boolean cbHover = mouseX >= cbX - 2 && mouseX <= cbX + cbW && mouseY >= top - 13 && mouseY < top - 1;
        float cbh = colorblindHover.update(cbHover ? 1f : 0f, Util.getMillis(), 22f);
        g.drawString(this.font, cb, cbX, top - 12,
                Anim.alpha(Ui.mix(Ui.TEXT_DIM, Ui.TEXT, cbh), legendAlpha), false);

        if (legendScrollable) {
            // Placed left of the colour-blind toggle so the two hit areas cannot overlap.
            int ax = cbX - 26;
            Ui.triangle(g, ax + 4, top - 9, false, legendScroll > 0 ? Ui.TEXT : Ui.TEXT_FAINT);
            Ui.triangle(g, ax + 16, top - 9, true, legendScroll < maxScroll ? Ui.TEXT : Ui.TEXT_FAINT);
            uiRects.add(new int[]{ax - 2, top - 13, ax + 10, top - 1, 0});
            uiRects.add(new int[]{ax + 10, top - 13, ax + 22, top - 1, 1});
        }
        // registered last so the arrows above keep priority
        uiRects.add(new int[]{cbX - 2, top - 13, cbX + cbW, top - 1, 2});

        int x = left;
        int row = 0;
        for (int gi = 0; gi < groups.size(); gi++) {
            KeybindGroups.Group grp = groups.get(gi);
            int color = groupColor.getOrDefault(grp.groupKey(), 0xFF888888);
            String text = legendLabel(grp);
            int textW = this.font.width(text);
            int totalW = 14 + textW + 14;
            if (x + totalW > right && x > left) {
                x = left;
                row++;
            }
            if (row < legendScroll) {
                x += totalW;
                continue;
            }
            if (row >= legendScroll + visibleRows) break;
            // y is derived from the row index: accumulating it made the bottom rows
            // unreachable once the legend was scrolled.
            int y = top + (row - legendScroll) * rowStep;
            boolean hovered = mouseX >= x && mouseX <= x + totalW && mouseY >= y && mouseY < y + 11;
            boolean kbSelected = soloSticky && gi == soloIndex;
            if (hovered) hoveredLegendGroup = gi;
            long now = Util.getMillis();
            KeyMotion motion = motionFor("legend:" + grp.groupKey());
            float hover = motion.hover.update(hovered ? 1f : 0f, now, 22f);
            float selected = motion.active.update(kbSelected ? 1f : 0f, now, 16f);
            float emphasis = Math.max(hover, selected);
            if (emphasis > 0.001f) {
                g.fill(x - 2, y - 1, x + totalW, y + 11,
                        Anim.alpha(0x30FFFFFF, legendAlpha * emphasis));
            }
            g.fill(x, y + 1, x + 8, y + 9, Anim.alpha(0xFF000000 | color, legendAlpha));
            if (KeybindColors.isOverflow(grp.groupKey())) {
                int stripe = Anim.alpha(0x66000000, legendAlpha);
                for (int yy = y + 2; yy < y + 8; yy += 2) {
                    g.fill(x + 1, yy, x + 7, yy + 1, stripe);
                }
            }
            g.renderOutline(x, y + 1, 8, 8, Anim.alpha(0xFF101014, legendAlpha));
            g.drawString(this.font, text, x + 12, y,
                    Anim.alpha(Ui.mix(Ui.TEXT_DIM, Ui.TEXT, emphasis), legendAlpha), true);
            legendRects.add(new int[]{x - 2, y - 1, x + totalW, y + 11, gi});
            x += totalW;
        }
    }
}

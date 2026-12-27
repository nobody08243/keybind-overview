package com.keybindoverview;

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
import net.minecraft.class_1074;
import net.minecraft.class_11908;
import net.minecraft.class_11909;
import net.minecraft.class_156;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_4185;
import net.minecraft.class_437;

/**
 * Keyboard-layout view of every bound key. Physical keys light up in their owning mod's
 * color (20-color palette, cycling); conflicts pulse red; combo filters (modifier buttons
 * + misc-combo toggle) light only the keys participating in matching combos; the legend
 * below lets you hover-solo a mod and click to edit its color.
 */
public class KeybindKeyboardScreen extends class_437 {

    private static final int TOOLBAR_H = 74;
    private static final int LEGEND_RESERVED = 46;
    /** Radial stagger: keys further from the centre start later, so the board blooms outward. */
    private static final long KEY_STAGGER_MS = 340;
    private static final long KEY_ANIM_MS = 380;
    private static final long KEY_ANIM_TOTAL_MS = KEY_STAGGER_MS + KEY_ANIM_MS + 40;
    private static final long MOUSE_DELAY_MS = 300;
    private static final long LEGEND_DELAY_MS = 460;

    private final class_437 parent;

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

    private class_4185 miscButton;
    private class_4185 freeKeysButton;
    private class_4185 layoutButton;
    private final List<class_4185> modifierButtons = new ArrayList<>();
    private final List<int[]> legendRects = new ArrayList<>();
    private record KeyRect(int x0, int y0, int x1, int y1, String saveKey) {}
    private final List<KeyRect> keyRects = new ArrayList<>();
    private class_342 searchBox;
    private String searchQ = "";
    private long openMs;
    private boolean openTimeSet = false;
    private boolean lowFpsSkip = false;
    private static boolean boardAnimPlayed = false;
    private final Anim.Transition transition = new Anim.Transition(180, 100);
    private float legendAlpha = 1f;
    private float mouseAlpha = 1f;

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

    public KeybindKeyboardScreen(class_437 parent) {
        super(class_2561.method_43471("gui.keybindoverview.title"));
        this.parent = parent;
    }

    @Override
    protected void method_25426() {
        buildModel();

        int row1Gap = 4;
        int maxR1 = Math.max(180, this.field_22789 - 16);
        int[] r1Base = {76, 98, 66, 80, 52, 62};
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
        int bw5 = Math.max(28, (int) (r1Base[5] * r1Scale));
        int x = 8;
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.view_list"),
                b -> closeTo(parent)).method_46434(x, 26, bw0, 18).method_46431());
        x += bw0 + row1Gap;
        class_4185 misc = class_4185.method_46430(miscLabel(), b -> {
            miscComboOnly = !miscComboOnly;
            if (miscComboOnly) activeModifier = null;
            refreshToggleLabels();
        }).method_46434(x, 26, bw1, 18).method_46431();
        miscButton = misc;
        method_37063(misc);
        x += bw1 + row1Gap;
        class_4185 dpi = class_4185.method_46430(dpiLabel(), b -> {
            KeybindColors.setDpiButton(!KeybindColors.isDpiButton());
            b.method_25355(dpiLabel());
        }).method_46434(x, 26, bw2, 18).method_46431();
        method_37063(dpi);
        x += bw2 + row1Gap;
        freeKeysButton = class_4185.method_46430(freeKeysLabel(), b -> {
            SessionState.freeKeysOnly = !SessionState.freeKeysOnly;
            b.method_25355(freeKeysLabel());
        }).method_46434(x, 26, bw3, 18).method_46431();
        method_37063(freeKeysButton);
        x += bw3 + row1Gap;
        layoutButton = class_4185.method_46430(layoutLabel(), b -> {
            KeybindLayout.LayoutMode[] modes = KeybindLayout.LayoutMode.values();
            SessionState.layoutMode = modes[(SessionState.layoutMode.ordinal() + 1) % modes.length];
            b.method_25355(layoutLabel());
        }).method_46434(x, 26, bw4, 18).method_46431();
        method_37063(layoutButton);
        x += bw4 + row1Gap;
        method_37063(class_4185.method_46430(animLabel(), b -> {
            KeybindColors.setAnimMode((KeybindColors.animMode() + 1) % 3);
            b.method_25355(animLabel());
        }).method_46434(x, 26, bw5, 18).method_46431());

        int mx = 8;
        int my = 50;
        int availR2 = Math.max(160, this.field_22789 - 16);
        int modCount = KeybindLayout.MODIFIER_KEYS.size();
        int modGap = 3;
        int minSearchW = Math.min(72, Math.max(44, availR2 / 3));
        int maxModTotal = availR2 - minSearchW - 6;
        int modW = Math.min(50, Math.max(22, (maxModTotal - modGap * (modCount - 1)) / modCount));
        modifierButtons.clear();
        for (String modKey : KeybindLayout.MODIFIER_KEYS) {
            class_4185 b = class_4185.method_46430(modLabel(modKey), btn -> {
                activeModifier = activeModifier != null && activeModifier.equals(modKey) ? null : modKey;
                if (activeModifier != null) miscComboOnly = false;
                refreshToggleLabels();
            }).method_46434(mx, my, modW, 16).method_46431();
            modifierButtons.add(b);
            method_37063(b);
            mx += modW + modGap;
        }
        int searchX = mx + 3;
        int searchW = Math.max(40, this.field_22789 - searchX - 8);
        searchBox = new class_342(this.field_22793, searchX, my, searchW, 16, class_2561.method_43473());
        searchBox.method_47404(class_2561.method_43471("gui.keybindoverview.search_hint"));
        searchBox.method_1880(60);
        searchQ = SessionState.searchQuery.trim().toLowerCase(Locale.ROOT);
        searchBox.method_1852(SessionState.searchQuery);
        searchBox.method_1863(s -> {
            SessionState.searchQuery = s;
            searchQ = s.trim().toLowerCase(Locale.ROOT);
        });
        method_37063(searchBox);
        if (!openTimeSet) {
            openTimeSet = true;
            // Only the first visit animates; coming back (or resizing) must not replay it.
            openMs = boardAnimPlayed ? class_156.method_658() - 100_000L : class_156.method_658();
            boardAnimPlayed = true;
        }
    }

    /** (Re)collects groups and rebuilds the colour/light model - also used after a palette change. */
    private void buildModel() {
        groups = KeybindGroups.collect(this.field_22787);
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

    private class_2561 animLabel() {
        String key = switch (KeybindColors.animMode()) {
            case 0 -> "gui.keybindoverview.anim_off";
            case 1 -> "gui.keybindoverview.anim_fast";
            default -> "gui.keybindoverview.anim_normal";
        };
        return class_2561.method_43470(class_1074.method_4662("gui.keybindoverview.anim") + ": " + class_1074.method_4662(key));
    }

    private class_2561 miscLabel() {
        return class_2561.method_43470((miscComboOnly ? "\u25CF " : "") + class_1074.method_4662("gui.keybindoverview.misc_combo"));
    }

    private class_2561 dpiLabel() {
        return class_2561.method_43470((KeybindColors.isDpiButton() ? "\u25CF " : "") + class_1074.method_4662("gui.keybindoverview.dpi_key"));
    }

    private class_2561 freeKeysLabel() {
        return class_2561.method_43470((SessionState.freeKeysOnly ? "\u25CF " : "") + class_1074.method_4662("gui.keybindoverview.free_keys"));
    }

    private class_2561 layoutLabel() {
        return class_2561.method_43470(switch (SessionState.layoutMode) {
            case TKL -> "TKL";
            case SIXTY -> "60%";
            default -> "104";
        });
    }

    private class_2561 modLabel(String saveKey) {
        boolean active = activeModifier != null && activeModifier.equals(saveKey);
        return class_2561.method_43470((active ? "\u25CF " : "") + KeybindLayout.modifierLabel(saveKey));
    }

    private void refreshToggleLabels() {
        int i = 0;
        for (class_4185 b : modifierButtons) {
            b.method_25355(modLabel(KeybindLayout.MODIFIER_KEYS.get(i++)));
        }
        if (miscButton != null) miscButton.method_25355(miscLabel());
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

    // ------------------------------------------------------------------ events

    @Override
    public boolean method_25402(class_11909 event, boolean doubled) {
        if (transition.tick()) return true;
        if (transition.closing()) return true;
        if (Anim.enabled() && transition.visibility() < 0.999f) return true;
        if (event.method_74245() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int[] r : uiRects) {
                if (event.comp_4798() >= r[0] && event.comp_4798() <= r[2] && event.comp_4799() >= r[1] && event.comp_4799() <= r[3]) {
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
                if (event.comp_4798() >= r[0] && event.comp_4798() <= r[2] && event.comp_4799() >= r[1] && event.comp_4799() <= r[3]) {
                    KeybindGroups.Group g = groups.get(r[4]);
                    closeTo(new ColorPickerScreen(this, g.groupKey(), g.displayName()));
                    return true;
                }
            }
            for (KeyRect kr : keyRects) {
                if (event.comp_4798() >= kr.x0() && event.comp_4798() < kr.x1()
                        && event.comp_4799() >= kr.y0() && event.comp_4799() < kr.y1()) {
                    if (lightsByKey.containsKey(kr.saveKey())) {
                        closeTo(new KeybindOverviewScreen(this, kr.saveKey()));
                        return true;
                    }
                }
            }
        }
        return super.method_25402(event, doubled);
    }

    @Override
    public boolean method_25401(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (transition.closing() || (Anim.enabled() && transition.visibility() < 0.999f)) return true;
        if (legendScrollable && mouseY > this.field_22790 - computeLegendHeight()) {
            legendScroll += scrollY > 0 ? -1 : 1;
            return true;
        }
        return super.method_25401(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean method_25404(class_11908 event) {
        if (transition.tick()) return true;
        if (transition.closing()) return true;
        if (Anim.enabled() && transition.visibility() < 0.999f) return true;
        if (event.comp_4795() == GLFW.GLFW_KEY_TAB) {
            return true; // no tab behaviour here; swallow so it doesn't ding
        }
        return super.method_25404(event);
    }

    // ------------------------------------------------------------------ render

    @Override
    public void method_25394(class_332 g, int mouseX, int mouseY, float delta) {
        // NOTE: never call renderBackground() manually - Screen.render() already blurs once
        // per frame (double blur crashes with SmoothGUI installed).
        if (transition.tick()) return;
        if (!lowFpsSkip && Anim.lowFrameRate()) {
            // A slow frame would leave the board blank for seconds - jump to the end state.
            lowFpsSkip = true;
            openMs = class_156.method_658() - 100_000L;
        }

        super.method_25394(g, mouseX, mouseY, delta);
        g.method_27534(this.field_22793, this.field_22785, this.field_22789 / 2, 8,
                Anim.alpha(0xFFFFFFFF, transition.visibility()));

        tooltip = null;
        legendRects.clear();
        keyRects.clear();
        uiRects.clear();
        hoveredLegendGroup = -1;
        freeKeysPaused = false;

        long now = class_156.method_658();
        legendAlpha = Anim.enabled()
                ? Anim.easeOutCubic(Anim.progress(openMs + Anim.dur(LEGEND_DELAY_MS), now, Anim.dur(320)))
                : 1f;
        float mouseT = Anim.enabled()
                ? Anim.easeOutCubic(Anim.progress(openMs + Anim.dur(MOUSE_DELAY_MS), now, Anim.dur(420)))
                : 1f;
        mouseAlpha = mouseT;
        int mouseOffset = (int) ((1f - mouseT) * 28f);

        int legendH = computeLegendHeight();
        // Render legend first so hoveredLegendGroup is fresh for the keyboard & mouse below
        renderLegend(g, mouseX, mouseY, legendH);

        List<List<KeybindLayout.Key>> activeRows = KeybindLayout.rowsFor(SessionState.layoutMode);
        hiddenByLayout = countHiddenByLayout(activeRows);
        Set<String> litKeys = activeComboKeys();
        double maxUnits = maxUnits(activeRows);
        int mouseAreaW = 76; // 52px mouse body + 16px side-button protrusion + 8px gap
        int availH = Math.max(60, this.field_22790 - TOOLBAR_H - legendH - 12);
        int u = (int) Math.max(8, Math.min(40, Math.min((double) (this.field_22789 - 24 - mouseAreaW) / maxUnits,
                (double) availH / activeRows.size())));
        int rowH = u;
        int kbY = TOOLBAR_H + Math.max(0, (availH - rowH * activeRows.size()) / 2) - 4;
        int x0 = (int) ((this.field_22789 - mouseAreaW - maxUnits * u) / 2);
        renderKeyboard(g, mouseX, mouseY, x0, u, rowH, kbY, activeRows, litKeys);
        renderMouse(g, mouseX, mouseY, x0 + (int) (maxUnits * u) + 22 + mouseOffset,
                kbY, rowH, activeRows.size(), litKeys);
        int noticeY = this.field_22790 - legendH - 12;
        if (hiddenByLayout > 0) {
            g.method_25300(this.field_22793,
                    KeybindOverviewScreen.clip(this.field_22793,
                            class_1074.method_4662("gui.keybindoverview.layout_hidden", hiddenByLayout), this.field_22789 - 16),
                    this.field_22789 / 2, noticeY, 0xFFFFD97A);
            noticeY -= 11;
        }
        if (freeKeysPaused) {
            g.method_25300(this.field_22793,
                    KeybindOverviewScreen.clip(this.field_22793,
                            class_1074.method_4662("gui.keybindoverview.free_keys_paused"), this.field_22789 - 16),
                    this.field_22789 / 2, noticeY, 0xFFFFD97A);
        }

        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.method_25294(0, 0, this.field_22789, this.field_22790, overlay);
        }

        if (tooltip != null) {
            List<String> lines = List.of(tooltip.split("\n"));
            int lineH = 11;
            int w = 0;
            for (String s : lines) w = Math.max(w, this.field_22793.method_1727(s));
            int h = lines.size() * lineH;
            int tx = Math.min(mouseX + 8, this.field_22789 - w - 10);
            int ty = Math.min(mouseY + 12, this.field_22790 - h - 8);
            g.method_25294(tx - 3, ty - 3, tx + w + 3, ty + h + 3, 0xF0101018);
            g.method_73198(tx - 3, ty - 3, w + 6, h + 6, 0xFF3B3F52);
            for (int i = 0; i < lines.size(); i++) {
                g.method_51433(this.field_22793, lines.get(i), tx, ty + i * lineH, 0xFFE8E8E8, true);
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

    private void renderKeyboard(class_332 g, int mouseX, int mouseY,
                                int x0, int u, int rowH, int kbY,
                                List<List<KeybindLayout.Key>> rows, Set<String> litKeys) {
        boolean comboFilter = litKeys != null;
        boolean qActive = !searchQ.isEmpty();
        boolean solo = hoveredLegendGroup != -1;
        boolean freeOnly = SessionState.freeKeysOnly && !qActive && !solo && !comboFilter;
        // Never silently drop the free-key overlay: keep showing it (dimmed) and say so.
        boolean freeSuppressed = SessionState.freeKeysOnly && !freeOnly;
        if (freeSuppressed) freeKeysPaused = true;
        long now = class_156.method_658();
        int pulseAlpha = KeybindColors.pulseEnabled()
                ? 150 + (int) ((Math.sin(now / 170.0) * 0.5 + 0.5) * 105)
                : 255;
        boolean animating = Anim.enabled() && now - openMs < Anim.dur(KEY_ANIM_TOTAL_MS);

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
                int labelColor = 0xFF9A9A9A;
                int outline = 0;
                int innerOutline = 0;
                boolean conflictGlyph = false;
                boolean overflowPattern = false;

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
                    boolean soloMatch = !solo || ls.stream().anyMatch(l -> l.groupIdx() == hoveredLegendGroup);
                    boolean queryMatch = !qActive || lightsMatchQ(k.saveKey(), ls, searchQ);
                    boolean highlight = soloMatch && queryMatch;
                    int color = light.color() & 0x00FFFFFF;
                    int alpha = highlight ? 0xFF : 0x26;
                    base = (alpha << 24) | color;
                    labelColor = highlight ? 0xFF101014 : 0xFF9A9A9A;
                    overflowPattern = highlight && light.groupIdx() < groups.size()
                            && KeybindColors.isOverflow(groups.get(light.groupIdx()).groupKey());
                    if (ls.stream().anyMatch(Light::conflict) && highlight) {
                        outline = (pulseAlpha << 24) | 0xFF5555;
                        innerOutline = outline;
                        conflictGlyph = true;
                    }
                }

                // ---- entrance: keys bloom outward from the board centre ----
                float kt = 1f;
                if (animating) {
                    float dist = (float) Math.hypot((px + kw / 2f) - cx, (y + kh / 2f) - cy);
                    long delay = (long) (dist / maxDist * Anim.dur(KEY_STAGGER_MS));
                    kt = Anim.progress(openMs + delay, now, Anim.dur(KEY_ANIM_MS));
                }
                float a = Anim.easeOutCubic(kt);
                boolean scaled = kt < 1f;
                if (scaled) {
                    // no overshoot: the whole board simply blooms in
                    float sc = Anim.safeScale(Anim.easeOutCubic(kt));
                    g.method_51448().pushMatrix();
                    g.method_51448().translate(px + kw / 2f, y + kh / 2f);
                    g.method_51448().scale(sc, sc);
                    g.method_51448().translate(-(px + kw / 2f), -(y + kh / 2f));
                }

                // keycap: drop shadow, body, top highlight
                g.method_25294(px, y + 2, px + kw, y + kh + 2, Anim.alpha(0xFF12131A, a));
                g.method_25294(px, y, px + kw, y + kh, Anim.alpha(base, a));
                if (overflowPattern) {
                    int stripe = Anim.alpha(0x55000000, a);
                    for (int yy = y + 2; yy < y + kh - 1; yy += 3) {
                        g.method_25294(px + 1, yy, px + kw - 1, yy + 1, stripe);
                    }
                }
                g.method_25294(px, y, px + kw, y + 1, Anim.alpha(0x26FFFFFF, a));
                if (outline != 0) {
                    g.method_73198(px, y, kw, kh, Anim.alpha(outline, a));
                }
                if (innerOutline != 0 && kw > 4 && kh > 4) {
                    g.method_73198(px + 1, y + 1, kw - 2, kh - 2, Anim.alpha(innerOutline, a));
                }
                boolean hovered = mouseX >= px && mouseX < px + kw && mouseY >= y && mouseY < y + kh;
                if (hovered) {
                    g.method_73198(px - 1, y - 1, kw + 2, kh + 2, Anim.alpha(0xFFFFFFFF, a * 0.75f));
                }
                if (conflictGlyph && kw >= 8 && kh >= 8) {
                    // Not colour-only: a glyph marks conflicting keys for colour-blind users.
                    g.method_51433(this.field_22793, "!", px + 1, y, Anim.alpha(0xFFFFFFFF, a), false);
                }

                String label = k.label();
                int lw = this.field_22793.method_1727(label);
                int lc = Anim.alpha(labelColor, a);
                if (lw + 2 <= kw) {
                    g.method_51433(this.field_22793, label, px + (kw - lw) / 2, y + (kh - this.field_22793.field_2000) / 2, lc, false);
                } else if (lw > 0 && kw >= 8) {
                    float scale = Math.max(0.5f, (kw - 2f) / lw);
                    g.method_51448().pushMatrix();
                    g.method_51448().translate(px + kw / 2f, y + kh / 2f);
                    g.method_51448().scale(scale, scale);
                    g.method_51433(this.field_22793, label, -lw / 2, -this.field_22793.field_2000 / 2, lc, false);
                    g.method_51448().popMatrix();
                }

                if (scaled) {
                    g.method_51448().popMatrix();
                }

                if (hasLights && hovered) {
                    tooltip = formatTooltip(ls);
                }
            }
        }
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
    private void renderMouse(class_332 g, int mouseX, int mouseY,
                             int mx, int kbY, int rowH, int rowCount, Set<String> litKeys) {
        if (mx + 52 > this.field_22789 - 4) return;
        int mw = 52;
        int mh = 80;
        int my = kbY + Math.max(0, (rowH * rowCount - mh) / 2);
        List<KeybindLayout.MousePart> parts =
                KeybindLayout.mouseParts(mouseButtons(), KeybindColors.isDpiButton());

        g.method_25294(mx + 1, my + 3, mx + mw + 1, my + mh + 3, Anim.alpha(0xFF12131A, mouseAlpha));
        g.method_25294(mx, my, mx + mw, my + mh, Anim.alpha(0xFF1A1C24, mouseAlpha));
        g.method_73198(mx, my, mw, mh, Anim.alpha(0xFF3B3F52, mouseAlpha));

        boolean solo = hoveredLegendGroup != -1;
        boolean qActive = !searchQ.isEmpty();
        boolean showFree = SessionState.freeKeysOnly && !qActive && !solo && litKeys == null;
        boolean freePaused = SessionState.freeKeysOnly && !showFree;
        if (freePaused) freeKeysPaused = true;
        long t = class_156.method_658();
        int pulseAlpha = KeybindColors.pulseEnabled()
                ? 150 + (int) ((Math.sin(t / 170.0) * 0.5 + 0.5) * 105)
                : 255;

        for (KeybindLayout.MousePart p : parts) {
            int px = (int) (mx + p.fx0() * mw);
            int py = (int) (my + p.fy0() * mh);
            int pw = Math.max(3, (int) ((p.fx1() - p.fx0()) * mw));
            int ph = Math.max(3, (int) ((p.fy1() - p.fy0()) * mh));
            boolean isDpi = p.saveKey() == null;
            List<Light> ls = isDpi ? null : lightsByKey.get(p.saveKey());
            boolean hasLights = ls != null && !ls.isEmpty();
            boolean lit = hasLights && (litKeys == null || litKeys.contains(p.saveKey()));
            boolean soloMatch = !solo || (hasLights && ls.stream().anyMatch(l -> l.groupIdx() == hoveredLegendGroup));
            boolean queryMatch = !qActive || (hasLights && lightsMatchQ(p.saveKey(), ls, searchQ));
            boolean highlight = soloMatch && queryMatch;

            if (isDpi) {
                g.method_25294(px, py, px + pw, py + ph, Anim.alpha(0xFF262933, mouseAlpha));
                g.method_73198(px, py, pw, ph, 0xFF4A4F63);
                g.method_25300(this.field_22793, "DPI", px + pw / 2,
                        py + (ph - this.field_22793.field_2000) / 2 + 1, 0xFF9A9A9A);
            } else if (showFree) {
                if (!hasLights) {
                    g.method_25294(px, py, px + pw, py + ph, Anim.alpha(0xFF2B8A3E, mouseAlpha));
                    g.method_73198(px, py, pw, ph, 0xFF51CF66);
                } else {
                    g.method_25294(px, py, px + pw, py + ph, Anim.alpha(0xFF1A1C24, mouseAlpha));
                    g.method_73198(px, py, pw, ph, 0xFF2B2F3B);
                }
            } else if (freePaused && !hasLights && !isDpi) {
                g.method_25294(px, py, px + pw, py + ph, Anim.alpha(0xFF1E2A22, mouseAlpha));
                g.method_73198(px, py, pw, ph, 0xFF2F6B41);
            } else if (lit) {
                Light light = pickDisplayLight(p.saveKey(), ls, solo, qActive);
                int color = light.color() & 0x00FFFFFF;
                int alpha = highlight ? 0xFF : 0x26;
                g.method_25294(px, py, px + pw, py + ph, Anim.alpha((alpha << 24) | color, mouseAlpha));
                if (ls.stream().anyMatch(Light::conflict) && highlight) {
                    int border = (pulseAlpha << 24) | 0xFF5555;
                    g.method_73198(px, py, pw, ph, border);
                    if (pw >= 8 && ph >= 8) {
                        g.method_51433(this.field_22793, "!", px + 1, py, 0xFFFFFFFF, false);
                    }
                }
            } else {
                g.method_25294(px, py, px + pw, py + ph, Anim.alpha(0xFF262933, mouseAlpha));
                g.method_73198(px, py, pw, ph, 0xFF3B3F52);
            }

            if (mouseX >= px && mouseX < px + pw && mouseY >= py && mouseY < py + ph) {
                if (isDpi) {
                    tooltip = class_1074.method_4662("gui.keybindoverview.dpi_key");
                } else if (ls != null && !ls.isEmpty()) {
                    tooltip = formatTooltip(ls);
                } else {
                    tooltip = class_1074.method_4662("gui.keybindoverview.unbound");
                }
            }
        }

        // Extra chips below the mouse body for bound mouse6..mouse8 on any platform
        int chipY = my + mh + 4;
        for (int btn = 5; btn <= 7; btn++) {
            String key = "key.mouse." + (btn + 1);
            List<Light> ls = lightsByKey.get(key);
            boolean idle = ls == null || ls.isEmpty();
            if (idle) ls = List.of();
            boolean lit = !idle && (litKeys == null || litKeys.contains(key));
            boolean soloMatch = !solo || ls.stream().anyMatch(l -> l.groupIdx() == hoveredLegendGroup);
            boolean queryMatch = !qActive || (!idle && lightsMatchQ(key, ls, searchQ));
            boolean highlight = lit && soloMatch && queryMatch;
            int ch = 12;
            boolean hovered = mouseX >= mx - 1 && mouseX < mx + mw + 1 && mouseY >= chipY - 1 && mouseY < chipY + ch + 1;
            int color = idle ? 0xFF262933 : (pickDisplayLight(key, ls, solo, qActive).color() & 0x00FFFFFF);
            g.method_25294(mx, chipY, mx + mw, chipY + ch, Anim.alpha(highlight ? (0xFF000000 | color) : 0xFF262933, mouseAlpha));
            g.method_73198(mx, chipY, mw, ch, hovered ? 0xFFFFFFFF : 0xFF3B3F52);
            g.method_25300(this.field_22793, "M" + (btn + 1), mx + mw / 2, chipY + 2,
                    highlight ? 0xFF101014 : (idle ? 0xFF6A6A6A : 0xFF9A9A9A));
            if (hovered && !idle) {
                tooltip = formatTooltip(ls);
            }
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
                    .append(class_1074.method_4662("gui.keybindoverview.tooltip_more"));
        }
        return sb.toString();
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
        int rows = 1;
        int x = 12;
        for (KeybindGroups.Group grp : groups) {
            int totalW = 14 + this.field_22793.method_1727(legendLabel(grp)) + 14;
            if (x + totalW > this.field_22789 - 8 && x > 12) {
                x = 12;
                rows++;
            }
            x += totalW;
        }
        legendRows = rows;
        int rowStep = legendRowStep();
        int wanted = 18 + rows * rowStep;
        int maxH = Math.max(LEGEND_RESERVED, this.field_22790 / 2);
        legendScrollable = wanted > maxH;
        if (!legendScrollable) legendScroll = 0;
        return Math.max(LEGEND_RESERVED, Math.min(maxH, wanted));
    }

    private void renderLegend(class_332 g, int mouseX, int mouseY, int legendH) {
        legendRects.clear();
        int rowStep = legendRowStep();
        int top = this.field_22790 - legendH + 14;
        int visibleRows = Math.max(1, (legendH - 18) / rowStep);
        int maxScroll = Math.max(0, legendRows - visibleRows);
        legendScroll = Math.max(0, Math.min(maxScroll, legendScroll));

        g.method_51433(this.field_22793, class_1074.method_4662("gui.keybindoverview.legend_hint"), 12, top - 12,
                Anim.alpha(0xFF8A8A8A, legendAlpha), false);

        String cb = class_1074.method_4662("gui.keybindoverview.colorblind") + ": "
                + class_1074.method_4662(KeybindColors.isColorblind()
                ? "gui.keybindoverview.on" : "gui.keybindoverview.off");
        int cbW = this.field_22793.method_1727(cb);
        int cbX = this.field_22789 - 8 - cbW;
        boolean cbHover = mouseX >= cbX - 2 && mouseX <= cbX + cbW && mouseY >= top - 13 && mouseY < top - 1;
        g.method_51433(this.field_22793, cb, cbX, top - 12, cbHover ? 0xFFFFFFFF : 0xFFA0A0A0, false);

        if (legendScrollable) {
            // Placed left of the colour-blind toggle so the two hit areas cannot overlap.
            int ax = cbX - 26;
            g.method_51433(this.field_22793, "\u25B2", ax, top - 12,
                    legendScroll > 0 ? 0xFFFFFFFF : 0xFF505050, false);
            g.method_51433(this.field_22793, "\u25BC", ax + 12, top - 12,
                    legendScroll < maxScroll ? 0xFFFFFFFF : 0xFF505050, false);
            uiRects.add(new int[]{ax - 2, top - 13, ax + 10, top - 1, 0});
            uiRects.add(new int[]{ax + 10, top - 13, ax + 22, top - 1, 1});
        }
        // registered last so the arrows above keep priority
        uiRects.add(new int[]{cbX - 2, top - 13, cbX + cbW, top - 1, 2});

        int x = 12;
        int row = 0;
        for (int gi = 0; gi < groups.size(); gi++) {
            KeybindGroups.Group grp = groups.get(gi);
            int color = groupColor.getOrDefault(grp.groupKey(), 0xFF888888);
            String text = legendLabel(grp);
            int textW = this.field_22793.method_1727(text);
            int totalW = 14 + textW + 14;
            if (x + totalW > this.field_22789 - 8 && x > 12) {
                x = 12;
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
            if (hovered) {
                hoveredLegendGroup = gi;
                g.method_25294(x - 2, y - 1, x + totalW, y + 11, 0x30FFFFFF);
            }
            g.method_25294(x, y + 1, x + 8, y + 9, Anim.alpha(0xFF000000 | color, legendAlpha));
            if (KeybindColors.isOverflow(grp.groupKey())) {
                int stripe = Anim.alpha(0x66000000, legendAlpha);
                for (int yy = y + 2; yy < y + 8; yy += 2) {
                    g.method_25294(x + 1, yy, x + 7, yy + 1, stripe);
                }
            }
            g.method_73198(x, y + 1, 8, 8, Anim.alpha(0xFF101014, legendAlpha));
            g.method_51433(this.field_22793, text, x + 12, y,
                    Anim.alpha(hovered ? 0xFFFFFFFF : 0xFFC0C0C0, legendAlpha), true);
            legendRects.add(new int[]{x - 2, y - 1, x + totalW, y + 11, gi});
            x += totalW;
        }
    }
}

package com.keybindoverview;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/**
 * Shared visual language for every screen in this mod.
 *
 * <p>Everything here is plain {@link GuiGraphics} drawing - no shaders, no
 * {@code RenderSystem} state, no scissor - so GUI/optimisation mods (Sodium, Iris,
 * ImmediatelyFast, SmoothGUI, Blur, Zoomify) cannot be broken by it.
 */
public final class Ui {

    private Ui() {}

    // ---- spacing ladder: only these four gaps are used anywhere ----
    public static final int S4 = 4;
    public static final int S8 = 8;
    public static final int S12 = 12;
    public static final int S16 = 16;

    public static final int BTN_H = 18;
    public static final int ROW_H = 18;

    // ---- content widths: one wide column for the two main views, one narrow for dialogs ----
    public static final int WIDE = 760;
    public static final int NARROW = 320;
    public static final int DIALOG = 360;

    // ---- colour tokens (converged: no four yellows, no three cyans) ----
    public static final int PANEL = 0xEE11141C;
    public static final int PANEL_EDGE = 0xFF3E455C;
    public static final int PANEL_INNER = 0xFF191D28;
    public static final int CARD = 0xFF1D222E;
    public static final int CARD_HOVER = 0xFF282E3E;
    public static final int DIVIDER = 0x44606A86;
    public static final int CHIP = 0xFF232734;
    public static final int CHIP_EDGE = 0xFF424960;
    public static final int ACCENT = 0xFF66CCFF;
    public static final int TEXT = 0xFFEAECEF;
    public static final int TEXT_DIM = 0xFF9299A8;
    public static final int TEXT_FAINT = 0xFF697080;
    public static final int OK = 0xFFA0E8A0;
    public static final int WARN = 0xFFFFD97A;
    public static final int FAIL = 0xFFFF7777;
    public static final int HARD = 0xFFFF5555;
    public static final int POTENTIAL = 0xFFFFA94D;
    public static final int SOFT = 0xFFB0B0B0;
    public static final int MODIFIED = 0xFFFFD97A;

    public static int wideW(int screenW) {
        return Math.max(160, Math.min(WIDE, screenW - 2 * S8));
    }

    public static int wideX(int screenW) {
        return (screenW - wideW(screenW)) / 2;
    }

    public static int narrowW(int screenW) {
        return Math.max(110, Math.min(NARROW, screenW - 2 * S12));
    }

    public static int narrowX(int screenW) {
        return (screenW - narrowW(screenW)) / 2;
    }

    public static int dialogW(int screenW) {
        return Math.max(120, Math.min(DIALOG, screenW - 2 * S12));
    }

    public static int dialogX(int screenW) {
        return (screenW - dialogW(screenW)) / 2;
    }

    /** The only button factory: every clickable vanilla button receives a real hover explanation. */
    public static Button button(Font font, Component label, String tooltipKey,
                                int x, int y, int width, int height, Button.OnPress action) {
        Button button = Button.builder(label, action).bounds(x, y, width, height).build();
        button.setTooltip(Tooltip.create(ModLanguage.text(tooltipKey)));
        return button;
    }

    public static Button measuredButton(Font font, String labelKey, String tooltipKey,
                                        ButtonFlow.Rect rect, Button.OnPress action) {
        return button(font, ModLanguage.text(labelKey), tooltipKey,
                rect.x(), rect.y(), rect.width(), rect.height(), action);
    }

    /** Function names never carry modified/conflict/search state colors. */
    public static int functionNameColor() { return TEXT; }

    public static int measuredWidth(Font font, Component label) {
        return Math.max(52, font.width(label) + S12);
    }

    public static void tooltip(AbstractWidget widget, String key) {
        widget.setTooltip(Tooltip.create(ModLanguage.text(key)));
    }

    /** Clips a native button label to stay comfortably inside its bounds (full text remains in tooltip). */
    public static Component fittedLabel(Font font, Component label, int btnWidth) {
        if (label == null) return Component.empty();
        String raw = label.getString();
        int maxText = Math.max(12, btnWidth - S8 - 2);
        if (font.width(raw) <= maxText) return label;
        return Component.literal(KeybindOverviewScreen.clip(font, raw, maxText)).setStyle(label.getStyle());
    }

    /** Shared sleek vertical scrollbar for scrollable panes and lists. */
    public static void scrollbar(GuiGraphics g, int x, int top, int bottom, double scrollPos,
                                 double maxScroll, int contentHeight, int viewportHeight,
                                 boolean active, float visibility) {
        int trackH = bottom - top;
        if (trackH <= 2 || maxScroll <= 0.001 || viewportHeight <= 0) return;
        int thumbH = Math.max(12, Math.min(trackH,
                (int) Math.round(trackH * (double) viewportHeight / Math.max(viewportHeight, contentHeight))));
        double ratio = Math.max(0.0, Math.min(1.0, scrollPos / maxScroll));
        int thumbY = top + (int) Math.round((trackH - thumbH) * ratio);
        g.fill(x, top, x + 3, bottom, Anim.alpha(0x360C0E14, visibility));
        g.fill(x, thumbY, x + 3, Math.min(bottom, thumbY + thumbH),
                Anim.alpha(active ? ACCENT : 0xFF5D6886, visibility));
    }

    /** Hover help for custom-rendered controls whose hit rectangle is shared with drawing. */
    public static void hoverTooltip(GuiGraphics g, Font font, String key, int mouseX, int mouseY, Object... args) {
        g.setComponentTooltipForNextFrame(font, java.util.List.of(ModLanguage.text(key, args)), mouseX, mouseY);
    }

    /** Panel body plus a one pixel edge. */
    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        panel(g, x, y, w, h, 1f);
    }

    /** Subtle shared panel entrance: a short rise and 1.5% settle, with no layout changes. */
    public static void panel(GuiGraphics g, int x, int y, int w, int h, float visibility) {
        float v = Anim.clamp01(visibility);
        if (v <= 0f) return;
        float eased = Anim.easeOutCubic(v);
        float scale = Anim.safeScale(0.985f + 0.015f * eased);
        float rise = (1f - eased) * 4f;
        g.pose().pushMatrix();
        g.pose().translate(x + w / 2f, y + h / 2f + rise);
        g.pose().scale(scale, scale);
        g.pose().translate(-(x + w / 2f), -(y + h / 2f));
        g.fill(x - 1, y + 2, x + w + 1, y + h + 2, Anim.alpha(0x48000000, v));
        g.fill(x, y, x + w, y + h, Anim.alpha(PANEL, v));
        g.renderOutline(x, y, w, h, Anim.alpha(PANEL_EDGE, v));
        g.fill(x + 1, y + 1, x + w - 1, y + 2, Anim.alpha(0x16FFFFFF, v));
        g.pose().popMatrix();
    }

    /** Subtle horizontal hairline divider between toolbar and content areas. */
    public static void divider(GuiGraphics g, int x, int y, int width, float visibility) {
        if (width <= 0) return;
        g.fill(x, y, x + width, y + 1, Anim.alpha(DIVIDER, visibility));
    }

    /** Subtle vertical hairline divider separating button clusters on a single toolbar row. */
    public static void vDivider(GuiGraphics g, int x, int y, int height, float visibility) {
        if (height <= 0) return;
        g.fill(x, y, x + 1, y + height, Anim.alpha(DIVIDER, visibility));
    }

    /** Calm recessed band backing a toolbar row group so buttons feel anchored and organized. */
    public static void toolbarBand(GuiGraphics g, int x, int y, int w, int h, float visibility) {
        if (w <= 0 || h <= 0) return;
        g.fill(x, y, x + w, y + h, Anim.alpha(0x5A161A26, visibility));
        g.renderOutline(x, y, w, h, Anim.alpha(0xFF282E40, visibility));
    }

    /** Subtle status badge pill (used for conflict counts and section indicators). */
    public static int statusBadge(GuiGraphics g, Font font, int x, int y, String text,
                                  int bgColor, int edgeColor, int textColor, float visibility) {
        int h = font.lineHeight + 4;
        int w = font.width(text) + S8 + 2;
        g.fill(x, y, x + w, y + h, Anim.alpha(bgColor, visibility));
        g.renderOutline(x, y, w, h, Anim.alpha(edgeColor, visibility));
        g.drawString(font, text, x + S4 + 1, y + 2, Anim.alpha(textColor, visibility), false);
        return w;
    }

    /** Framed inner surface used for split-pane lists and cards. */
    public static void innerBox(GuiGraphics g, int x, int y, int w, int h, float visibility) {
        if (w <= 0 || h <= 0) return;
        g.fill(x, y, x + w, y + h, Anim.alpha(0xB8141720, visibility));
        g.renderOutline(x, y, w, h, Anim.alpha(0xFF2E3345, visibility));
    }

    /** Subtle 7x9 indicator showing a binding has a source-mod comment/description. */
    public static void commentBadge(GuiGraphics g, Font font, int x, int y, int h, int color) {
        int bw = 8;
        int bh = Math.min(h - 4, 9);
        int by = y + (h - bh) / 2;
        g.fill(x, by, x + bw, by + bh, Anim.alpha(0xFF232836, 1f));
        g.renderOutline(x, by, bw, bh, Anim.alpha(0xFF3B4358, 1f));
        g.fill(x + 3, by + 2, x + 5, by + 3, color);
        g.fill(x + 3, by + 4, x + 5, by + bh - 2, color);
    }

    /** Short accent rule under a title. */
    public static void accentRule(GuiGraphics g, int cx, int y, int color) {
        g.fill(cx - 12, y, cx + 12, y + 1, color);
    }

    /** Self-drawn 5x3 triangle; font glyph widths for the arrow characters vary by language. */
    public static void triangle(GuiGraphics g, int cx, int cy, boolean down, int color) {
        for (int i = 0; i < 3; i++) {
            int half = down ? 2 - i : i;
            g.fill(cx - half, cy + i, cx + half + 1, cy + i + 1, color);
        }
    }

    /** Self-drawn +/- glyph for collapsible group headers. */
    public static void plusMinus(GuiGraphics g, int x, int y, boolean plus, int color) {
        g.fill(x, y + 2, x + 5, y + 3, color);
        if (plus) g.fill(x + 2, y, x + 3, y + 5, color);
    }

    /** Small colour square used in front of a group name. */
    public static void swatch(GuiGraphics g, int x, int y, int size, int color) {
        g.fill(x, y, x + size, y + size, 0xFF000000 | (color & 0x00FFFFFF));
        g.renderOutline(x, y, size, size, 0xFF101014);
    }

    /**
     * Keycap chip. Returns the width used so callers can lay out the rest of the row.
     *
     * @param edgeColor outline colour - this is where a conflict is expressed, the body stays calm
     */
    public static int keycap(GuiGraphics g, Font font, int x, int y, int h, String text,
                             int edgeColor, int textColor) {
        return keycap(g, font, x, y, h, text, edgeColor, textColor, 0f, 0f);
    }

    /** Keycap with restrained hover/press feedback. The returned layout width never changes. */
    public static int keycap(GuiGraphics g, Font font, int x, int y, int h, String text,
                             int edgeColor, int textColor, float hover, float press) {
        int w = font.width(text) + S8;
        hover = Anim.clamp01(hover);
        press = Anim.clamp01(press);
        boolean moving = hover > 0.001f || press > 0.001f;
        if (moving) {
            g.pose().pushMatrix();
            g.pose().translate(x + w / 2f, y + h / 2f - hover + press);
            g.pose().scale(Anim.safeScale(1f + 0.015f * hover - 0.035f * press),
                    Anim.safeScale(1f + 0.01f * hover - 0.04f * press));
            g.pose().translate(-(x + w / 2f), -(y + h / 2f));
        }
        int body = mix(CHIP, 0xFF414653, hover * 0.55f);
        body = mix(body, 0xFF161820, press * 0.35f);
        int edge = mix(edgeColor, ACCENT, hover * 0.35f);
        g.fill(x, y, x + w, y + h, body);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, Anim.alpha(0x26FFFFFF, 0.7f + 0.3f * hover));
        g.renderOutline(x, y, w, h, edge);
        g.drawString(font, text, x + S4, y + (h - font.lineHeight) / 2, textColor, false);
        if (moving) g.pose().popMatrix();
        return w;
    }

    /** Dotted leader that guides the eye from a binding name to its key chip. */
    public static void leader(GuiGraphics g, int x0, int x1, int y, int color) {
        for (int x = x0; x < x1; x += 3) {
            g.fill(x, y, x + 1, y + 1, color);
        }
    }

    /** Reserved-width toggle marker, so a button label does not shift when it is switched on. */
    public static String toggle(boolean on) {
        return on ? "\u25CF " : "\u25CB ";
    }

    /** Per-channel blend of two ARGB colours, including alpha. */
    public static int mix(int a, int b, float t) {
        t = Anim.clamp01(t);
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int al = Math.round(aa + (ba - aa) * t);
        int r = Math.round(ar + (br - ar) * t);
        int gg = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return (al << 24) | (r << 16) | (gg << 8) | bl;
    }

    /** Pulls a colour towards its own grey and darkens it - used for keycap bodies. */
    public static int muted(int argb, float amount, float darken) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int grey = Math.round(r * 0.3f + g * 0.59f + b * 0.11f);
        int mr = Math.round(r + (grey - r) * amount);
        int mg = Math.round(g + (grey - g) * amount);
        int mb = Math.round(b + (grey - b) * amount);
        mr = Math.round(mr * darken);
        mg = Math.round(mg * darken);
        mb = Math.round(mb * darken);
        return 0xFF000000 | (mr << 16) | (mg << 8) | mb;
    }

    /** Rounded-looking pill behind a status message, with a coloured dot. */
    public static void pill(GuiGraphics g, Font font, int cx, int y, String text, int dotColor) {
        pill(g, font, cx, y, text, dotColor, 1f);
    }

    /** A pill with a restrained entrance/exit fade and four-pixel settling movement. */
    public static void pill(GuiGraphics g, Font font, int cx, int y, String text, int dotColor,
                            float visibility) {
        visibility = Anim.clamp01(visibility);
        if (visibility <= 0f) return;
        int tw = font.width(text);
        int w = tw + S16 + S8;
        int h = font.lineHeight + S4;
        int x = cx - w / 2;
        int drawY = y + Math.round((1f - Anim.easeOutCubic(visibility)) * 4f);
        g.fill(x, drawY, x + w, drawY + h, Anim.alpha(0xF0161822, visibility));
        g.renderOutline(x, drawY, w, h, Anim.alpha(PANEL_EDGE, visibility));
        g.fill(x + S4, drawY + h / 2 - 1, x + S4 + 3, drawY + h / 2 + 2,
                Anim.alpha(dotColor, visibility));
        g.drawString(font, text, x + S4 + 3 + S4, drawY + (h - font.lineHeight) / 2,
                Anim.alpha(TEXT, visibility), false);
    }


    /** Reads the parent link of our screens without reflection so parent chains can be collapsed. */
    public static net.minecraft.client.gui.screens.Screen parentScreenOf(net.minecraft.client.gui.screens.Screen s) {
        if (s instanceof KeybindOverviewScreen k) return k.kbo$parent();
        if (s instanceof KeybindKeyboardScreen k) return k.kbo$parent();
        if (s instanceof CoexistenceScreen k) return k.kbo$parent();
        if (s instanceof CatalogScreen k) return k.kbo$parent();
        if (s instanceof GroupPickerScreen k) return k.kbo$parent();
        if (s instanceof ProfileScreen k) return k.kbo$parent();
        if (s instanceof ConfirmScreen k) return k.kbo$parent();
        if (s instanceof ColorPickerScreen k) return k.kbo$parent();
        if (s instanceof CatalogGroupScreen k) return k.kbo$parent();
        if (s instanceof CatalogFunctionPickerScreen k) return k.kbo$parent();
        if (s instanceof CatalogEditScreen k) return k.kbo$parent();
        return null;
    }

    /** If a same-type screen instance exists up the parent chain, collapse to its parent to break loops. */
    @SuppressWarnings("unchecked")
    public static <T extends net.minecraft.client.gui.screens.Screen> T collapseParent(T original, Class<?> selfType) {
        if (original == null || selfType == null) return original;
        net.minecraft.client.gui.screens.Screen cur = original;
        for (int depth = 0; cur != null && depth < 8; depth++) {
            if (cur != original && selfType.isInstance(cur)) {
                net.minecraft.client.gui.screens.Screen gp = parentScreenOf(cur);
                if (gp != null && gp != cur) return (T) gp;
            }
            cur = parentScreenOf(cur);
        }
        return original;
    }

    /** Pure layout for a status pill: outer bounds clamped to maxW and x >= 0. */
    public static int[] pillBounds(int cx, int textWidth, int maxW) {
        int safeMax = Math.max(24, maxW);
        int w = Math.min(safeMax, Math.max(1, textWidth) + S16 + S8);
        int x = Math.max(0, cx - w / 2);
        return new int[]{x, w};
    }

    /** Y so the pill bottom sits above the footer/bottom bar instead of hugging the screen edge. */
    public static int toastY(int screenHeight, int lineHeight) {
        return Math.max(24, screenHeight - S16 - (lineHeight + S4) - S12);
    }

    public static void pill(GuiGraphics g, Font font, int cx, int y, String text, int dotColor, float visibility, int maxW) {
        visibility = Anim.clamp01(visibility);
        if (visibility <= 0f) return;
        int textMax = Math.max(12, Math.max(24, maxW) - S16 - S8);
        String clipped = font.width(text) > textMax ? KeybindOverviewScreen.clip(font, text, textMax) : text;
        int[] b = pillBounds(cx, font.width(clipped), maxW);
        int x = b[0], w = b[1];
        int h = font.lineHeight + S4;
        int drawY = y + Math.round((1f - Anim.easeOutCubic(visibility)) * 4f);
        g.fill(x, drawY, x + w, drawY + h, Anim.alpha(0xF0161822, visibility));
        g.renderOutline(x, drawY, w, h, Anim.alpha(PANEL_EDGE, visibility));
        g.fill(x + S4, drawY + h / 2 - 1, x + S4 + 3, drawY + h / 2 + 2, Anim.alpha(dotColor, visibility));
        g.drawString(font, clipped, x + S4 + 3 + S4, drawY + (h - font.lineHeight) / 2, Anim.alpha(TEXT, visibility), false);
    }
}

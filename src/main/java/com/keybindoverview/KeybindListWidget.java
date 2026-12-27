package com.keybindoverview;

import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_350;

/**
 * Two-row-type list: group header rows (click = collapse toggle) and keybind rows
 * (click = rebind capture). Rows compute their layout from their own x/y (set by the
 * list every frame) and a fixed row width handed in by the screen.
 */
public class KeybindListWidget extends class_350<KeybindListWidget.Row> {

    private static final int FOCUS_COLOR = 0xFF66CCFF;
    /** Shared entry-animation clock - only one overview screen is active at a time. */
    static long animStartMs = 0;
    static final long ANIM_TOTAL_MS = 700;

    public static void startEntryAnimation() {
        animStartMs = net.minecraft.class_156.method_658();
    }

    private final int rowWidth;
    private int focusedIndex = -1;
    private boolean rtl = false;

    public KeybindListWidget(class_310 mc, int width, int height, int y, int itemHeight) {
        super(mc, width, height, y, itemHeight);
        this.rowWidth = Math.max(80, width - 20);
    }

    @Override
    public int method_25322() {
        return this.rowWidth;
    }

    public void setRows(List<Row> rows) {
        method_25314(rows);
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            r.index = i;
            r.focused = (i == focusedIndex);
            if (r instanceof BindRow br) br.setRtl(rtl);
        }
        method_44382(0);
    }

    public List<Row> rows() {
        return List.copyOf(method_25396());
    }

    /** Keyboard-navigation focus; -1 hides the highlight. */
    public void setFocusedIndex(int index) {
        this.focusedIndex = index;
        List<Row> all = method_25396();
        for (int i = 0; i < all.size(); i++) {
            all.get(i).focused = (i == index);
        }
    }

    public int focusedIndex() {
        return focusedIndex;
    }

    public void setRtl(boolean rtl) {
        this.rtl = rtl;
        for (Row r : method_25396()) {
            if (r instanceof BindRow br) br.setRtl(rtl);
        }
    }

    public boolean isRtl() {
        return rtl;
    }

    @Override
    protected void method_47399(net.minecraft.class_6382 output) {
        int i = focusedIndex;
        if (i < 0 || i >= method_25396().size()) return;
        Row row = method_25396().get(i);
        output.method_37034(net.minecraft.class_6381.field_33788,
                net.minecraft.class_2561.method_43470(row.narration()));
        output.method_37034(net.minecraft.class_6381.field_33789,
                net.minecraft.class_2561.method_43470((i + 1) + " / " + method_25396().size()));
    }

    public abstract static class Row extends class_350.class_351<Row> {
        int index = -1;
        boolean focused = false;
        /** Stable identity so keyboard focus survives a rebuild. */
        String rowId = "";

        public abstract void renderContent(class_332 g, int mouseX, int mouseY, boolean hovered, float delta);

        public abstract boolean isHeader();

        /** Keyboard activation (Enter / Space). */
        public abstract void activate();

        /** Text spoken by the narrator. */
        public abstract String narration();

        /** 0..1 entrance progress; 1 once the stagger has finished. */
        protected float entryAnim() {
            if (index < 0 || !Anim.enabled()) return 1f;
            long now = net.minecraft.class_156.method_658();
            long elapsed = now - animStartMs;
            if (elapsed < 0 || elapsed >= ANIM_TOTAL_MS) return 1f;
            // total stagger stays under ~320ms no matter how long the list is
            long delay = Math.min(index, 20) * 12L;
            return Anim.easeOutCubic(Anim.progress(animStartMs + Anim.dur(delay), now, Anim.dur(200)));
        }

        public String rowId() {
            return rowId;
        }

        public void setRowId(String id) {
            this.rowId = id == null ? "" : id;
        }
    }

    /** Coloured band with the group display name; clicking toggles collapse. */
    public static class HeaderRow extends Row {
        private final String text;
        private final int color;
        private final int rowWidth;
        private final Consumer<String> onHeaderClick;
        private final String groupKey;
        private final boolean collapsed;

        public HeaderRow(String text, int color, int rowWidth, String groupKey,
                         boolean collapsed, Consumer<String> onHeaderClick) {
            this.rowId = "group:" + groupKey;
            this.text = text;
            this.color = color;
            this.rowWidth = rowWidth;
            this.groupKey = groupKey;
            this.collapsed = collapsed;
            this.onHeaderClick = onHeaderClick;
        }

        @Override
        public boolean isHeader() {
            return true;
        }

        @Override
        public String narration() {
            return (collapsed ? "collapsed group " : "group ") + text;
        }

        @Override
        public void activate() {
            if (onHeaderClick != null) onHeaderClick.accept(groupKey);
        }

        @Override
        public void renderContent(class_332 g, int mouseX, int mouseY, boolean hovered, float delta) {
            class_327 font = class_310.method_1551().field_1772;
            float a = entryAnim();
            int x = method_46426();
            int y = method_46427() + (int) ((1f - a) * 10f);
            int h = getContentHeight();
            g.method_25294(x, y, x + rowWidth, y + h, Anim.alpha(0x50333B4D, a));
            String arrow = collapsed ? "+" : "-";
            String label = KeybindOverviewScreen.clip(font, "[" + arrow + "] " + text, rowWidth - 12);
            g.method_51433(font, label, x + 6, y + (h - font.field_2000) / 2, Anim.alpha(color, a), true);
            if (focused) {
                g.method_73198(x, y, rowWidth, h, Anim.alpha(FOCUS_COLOR, a));
            }
        }

        @Override
        public boolean mouseClicked(net.minecraft.class_11909 event, boolean doubled) {
            // A double click must not toggle twice (collapse + expand = no visible change).
            if (doubled) return false;
            if (event.method_74245() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                    && method_25405(event.comp_4798(), event.comp_4799()) && onHeaderClick != null) {
                onHeaderClick.accept(groupKey);
                return true;
            }
            return false;
        }
    }

    /** "Keybind name ..... bound key" line; unbound grey, conflicts red, modified yellow. */
    public static class BindRow extends Row {
        private final String nameText;
        private final String keyText;
        private final int nameColor;
        private final int keyColor;
        private final int rowWidth;
        private final Consumer<Void> onClick;
        private final String badge;
        private final int badgeColor;
        private boolean rtl = false;
        private String rawName = "";

        public BindRow(String nameText, String keyText, int nameColor, int keyColor, int rowWidth,
                       Consumer<Void> onClick) {
            this(nameText, keyText, nameColor, keyColor, rowWidth, onClick, null, 0);
        }

        public BindRow(String nameText, String keyText, int nameColor, int keyColor, int rowWidth,
                       Consumer<Void> onClick, String badge, int badgeColor) {
            this.nameText = nameText;
            this.keyText = keyText;
            this.nameColor = nameColor;
            this.keyColor = keyColor;
            this.rowWidth = rowWidth;
            this.onClick = onClick;
            this.badge = badge;
            this.badgeColor = badgeColor;
        }

        public void setRtl(boolean rtl) {
            this.rtl = rtl;
        }

        public void setRawName(String rawName) {
            this.rawName = rawName == null ? "" : rawName;
        }

        public String rawName() {
            return rawName;
        }

        public String nameText() {
            return nameText;
        }

        @Override
        public boolean isHeader() {
            return false;
        }

        @Override
        public String narration() {
            return nameText + ", " + keyText + (badge == null ? "" : ", conflict");
        }

        @Override
        public void activate() {
            if (onClick != null) onClick.accept(null);
        }

        @Override
        public void renderContent(class_332 g, int mouseX, int mouseY, boolean hovered, float delta) {
            class_327 font = class_310.method_1551().field_1772;
            float a = entryAnim();
            int x = method_46426();
            int y = method_46427() + (int) ((1f - a) * 10f);
            int h = getContentHeight();
            if (hovered) {
                g.method_25294(x, y, x + rowWidth, y + h, Anim.alpha(0x20FFFFFF, a));
            }
            int keyW = font.method_1727(keyText);
            int badgeW = badge == null ? 0 : font.method_1727(badge) + 4;
            int nameMax = Math.max(20, rowWidth - keyW - badgeW - 30);
            String name = KeybindOverviewScreen.clip(font, nameText, nameMax);
            int textY = y + (h - font.field_2000) / 2;

            if (rtl) {
                int nameW = font.method_1727(name);
                g.method_51433(font, name, x + rowWidth - 10 - nameW, textY, Anim.alpha(nameColor, a), true);
                g.method_51433(font, keyText, x + 8, textY, Anim.alpha(keyColor, a), true);
                if (badge != null) {
                    g.method_51433(font, badge, x + 8 + keyW + 4, textY, Anim.alpha(badgeColor, a), true);
                }
            } else {
                g.method_51433(font, name, x + 10, textY, Anim.alpha(nameColor, a), true);
                g.method_51433(font, keyText, x + rowWidth - 8 - keyW, textY, Anim.alpha(keyColor, a), true);
                if (badge != null) {
                    g.method_51433(font, badge, x + rowWidth - 8 - keyW - badgeW, textY,
                            Anim.alpha(badgeColor, a), true);
                }
            }
            if (focused) {
                g.method_73198(x, y, rowWidth, h, Anim.alpha(FOCUS_COLOR, a));
            }
        }

        @Override
        public boolean mouseClicked(net.minecraft.class_11909 event, boolean doubled) {
            // The second click of a double click used to land in the capture state and
            // silently rebind the entry to the left mouse button.
            if (doubled) return false;
            if (event.method_74245() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                    && method_25405(event.comp_4798(), event.comp_4799()) && onClick != null) {
                onClick.accept(null);
                return true;
            }
            return false;
        }
    }
}

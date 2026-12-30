package com.keybindoverview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Two-row-type list: group header rows (click = collapse toggle) and keybind rows
 * (click = rebind capture). Rows compute their layout from their own x/y (set by the
 * list every frame) and a fixed row width handed in by the screen.
 */
public class KeybindListWidget extends AbstractSelectionList<KeybindListWidget.Row> {

    /** Shared entry-animation clock - only one overview screen is active at a time. */
    static long animStartMs = 0;
    static final long ANIM_TOTAL_MS = 700;

    public static void startEntryAnimation() {
        animStartMs = net.minecraft.util.Util.getMillis();
    }

    private final int rowWidth;
    private int focusedIndex = -1;
    private boolean rtl = false;
    private boolean scrollbarDragging = false;
    private double scrollbarGrabOffset = 0.0;
    static final int SCROLLBAR_SHIFT_LEFT = 4;

    public KeybindListWidget(Minecraft mc, int width, int height, int y, int itemHeight) {
        super(mc, width, height, y, itemHeight);
        this.rowWidth = Math.max(80, width - 20);
    }

    @Override
    public int getRowWidth() {
        return this.rowWidth;
    }

    /** One source of truth for vanilla rendering, vanilla hover and our drag handling. */
    @Override
    protected int scrollBarX() {
        return super.scrollBarX() - SCROLLBAR_SHIFT_LEFT;
    }

    public void setRows(List<Row> rows) {
        scrollbarDragging = false;
        // Rebuilt model objects inherit their old motion, so filtering or collapsing never
        // makes a persistent row's hover/focus/press channel jump back to zero.
        Map<String, RowMotion> previous = new HashMap<>();
        for (Row old : children()) previous.put(old.rowId(), old.motion);
        for (Row row : rows) {
            RowMotion motion = previous.get(row.rowId());
            if (motion != null) row.motion = motion;
        }
        replaceEntries(rows);
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            r.index = i;
            r.focused = (i == focusedIndex);
            if (r instanceof BindRow br) br.setRtl(rtl);
        }
        setScrollAmount(0);
    }

    public List<Row> rows() {
        return List.copyOf(children());
    }

    /** Keyboard-navigation focus; -1 hides the highlight. */
    public void setFocusedIndex(int index) {
        this.focusedIndex = index;
        List<Row> all = children();
        for (int i = 0; i < all.size(); i++) {
            all.get(i).focused = (i == index);
        }
    }

    public int focusedIndex() {
        return focusedIndex;
    }

    public void setRtl(boolean rtl) {
        this.rtl = rtl;
        for (Row r : children()) {
            if (r instanceof BindRow br) br.setRtl(rtl);
        }
    }

    public boolean isRtl() {
        return rtl;
    }

    public boolean isScrollbarDragging() {
        return scrollbarDragging;
    }

    /** Track hit area used by the parent to cancel any pending smooth-wheel motion. */
    public boolean isScrollbarAt(double mouseX, double mouseY) {
        return scrollable()
                && ScrollDragMath.inside(mouseX, scrollBarX() - 2, SCROLLBAR_WIDTH + 4)
                && ScrollDragMath.inside(mouseY, getY(), getHeight());
    }

    @Override
    public boolean updateScrolling(MouseButtonEvent event) {
        // Keep the parent's private scrolling/cursor state on the exact same shifted track.
        super.updateScrolling(event);
        if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT || !isScrollbarAt(event.x(), event.y())) {
            return false;
        }
        int thumbHeight = scrollerHeight();
        int thumbY = scrollBarY();
        boolean onThumb = ScrollDragMath.inside(event.y(), thumbY, thumbHeight);
        scrollbarGrabOffset = onThumb
                ? ScrollDragMath.grabOffset(event.y(), thumbY, thumbHeight)
                : thumbHeight / 2.0;
        scrollbarDragging = true;
        if (!onThumb) {
            // Track clicks centre the thumb under the pointer; thumb clicks never jump.
            setScrollAmount(ScrollDragMath.scrollForDrag(event.y(), getY(), getHeight(),
                    thumbHeight, maxScrollAmount(), scrollbarGrabOffset));
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (scrollbarDragging && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            setScrollAmount(ScrollDragMath.scrollForDrag(event.y(), getY(), getHeight(),
                    scrollerHeight(), maxScrollAmount(), scrollbarGrabOffset));
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            scrollbarDragging = false;
            scrollbarGrabOffset = 0.0;
        }
        super.onRelease(event);
    }

    @Override
    protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
        int i = focusedIndex;
        if (i < 0 || i >= children().size()) return;
        Row row = children().get(i);
        output.add(net.minecraft.client.gui.narration.NarratedElementType.TITLE,
                net.minecraft.network.chat.Component.literal(row.narration()));
        output.add(net.minecraft.client.gui.narration.NarratedElementType.POSITION,
                net.minecraft.network.chat.Component.literal((i + 1) + " / " + children().size()));
    }

    private static final class RowMotion {
        final Anim.Channel hover = new Anim.Channel(0f);
        final Anim.Channel focus = new Anim.Channel(0f);
        final Anim.Channel press = new Anim.Channel(0f);
        long pressUntil;
        final IndexMarquee.Clock marquee = new IndexMarquee.Clock();
    }

    public abstract static class Row extends AbstractSelectionList.Entry<Row> {
        int index = -1;
        boolean focused = false;
        private RowMotion motion = new RowMotion();
        /** Stable identity so keyboard focus survives a rebuild. */
        String rowId = "";

        public abstract void extractContent(GuiGraphicsExtractor g, boolean hovered);

        public abstract boolean isHeader();

        /** Keyboard activation (Enter / Space). */
        public abstract void activate();

        /** Text spoken by the narrator. */
        public abstract String narration();

        /** 0..1 entrance progress; 1 once the stagger has finished. */
        protected float entryAnim() {
            if (index < 0) return 1f;
            long now = net.minecraft.util.Util.getMillis();
            long elapsed = now - animStartMs;
            if (elapsed < 0 || elapsed >= ANIM_TOTAL_MS) return 1f;
            // 16 rows x 8ms + 160ms fade = 288ms, whatever the list length
            long delay = Math.min(index, 16) * 8L;
            return Anim.easeOutCubic(Anim.progress(animStartMs + Anim.dur(delay), now, Anim.dur(160)));
        }

        protected float hover(long now, boolean hovered) {
            return motion.hover.update(hovered ? 1f : 0f, now, 20f);
        }

        protected float focus(long now) {
            return motion.focus.update(focused ? 1f : 0f, now, 18f);
        }

        protected float press(long now) {
            return motion.press.update(now < motion.pressUntil ? 1f : 0f, now, 30f);
        }

        protected void pulsePress() {
            motion.pressUntil = net.minecraft.util.Util.getMillis() + 130L;
        }

        protected int marqueeOffset(int textWidth, int viewportWidth, long now, boolean hovered) {
            return motion.marquee.offset(textWidth, viewportWidth, now, hovered);
        }

        protected void drawMarquee(GuiGraphicsExtractor g, Font font, String text, int left, int top,
                                   int width, int color, long now, boolean hovered) {
            IndexMarquee.draw(g, font, text, left, top, width, color, true, now, hovered,
                    motion.marquee);
        }

        public String rowId() {
            return rowId;
        }

        public void setRowId(String id) {
            this.rowId = id == null ? "" : id;
        }
    }

    /** Group band: self-drawn +/- glyph, group colour square, white name, grey count. */
    public static class HeaderRow extends Row {
        private final String name;
        private final String count;
        private final int groupColor;
        private final int rowWidth;
        private final Consumer<String> onHeaderClick;
        private final String groupKey;
        private final boolean collapsed;

        public HeaderRow(String name, String count, int groupColor, int rowWidth, String groupKey,
                         boolean collapsed, Consumer<String> onHeaderClick) {
            this.rowId = "group:" + groupKey;
            this.name = name;
            this.count = count == null ? "" : count;
            this.groupColor = groupColor;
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
            return (collapsed ? "collapsed group " : "group ") + name + " " + count;
        }

        @Override
        public void activate() {
            pulsePress();
            if (onHeaderClick != null) onHeaderClick.accept(groupKey);
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, boolean hovered) {
            int mouseX = g.mouseX();
            int mouseY = g.mouseY();
            float delta = g.deltaTracker().getGameTimeDeltaPartialTick(true);

            Font font = Minecraft.getInstance().font;
            long now = net.minecraft.util.Util.getMillis();
            float a = entryAnim();
            float hover = hover(now, hovered);
            float focus = focus(now);
            float press = press(now);
            int x = getX();
            int y = getY() + Math.round((1f - a) * 10f + press - hover * 0.5f);
            int h = getContentHeight();
            int band = Ui.mix(0x50333B4D, 0x68515B70, hover * 0.65f);
            g.fill(x, y, x + rowWidth, y + h, Anim.alpha(band, a));

            int textY = y + (h - font.lineHeight) / 2;
            int cx = x + Ui.S8;
            Ui.plusMinus(g, cx, y + (h - 5) / 2, collapsed, Anim.alpha(Ui.TEXT_DIM, a));
            cx += 5 + Ui.S8;
            Ui.swatch(g, cx, y + (h - 8) / 2, 8, Anim.alpha(groupColor, a));
            cx += 8 + Ui.S8;

            int countW = font.width(count);
            int nameWidth = Math.max(1, rowWidth - (cx - x) - countW - Ui.S16);
            drawMarquee(g, font, name, cx, textY, nameWidth, Anim.alpha(Ui.TEXT, a), now, hovered);
            if (countW > 0) {
                g.text(font, count, x + rowWidth - Ui.S8 - countW, textY,
                        Anim.alpha(Ui.TEXT_DIM, a), true);
            }
            if (focus > 0.001f) {
                g.outline(x, y, rowWidth, h, Anim.alpha(Ui.ACCENT, a * focus));
            }
        }

        @Override
        public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubled) {
            // A double click must not toggle twice (collapse + expand = no visible change).
            if (doubled) return false;
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                    && isMouseOver(event.x(), event.y()) && onHeaderClick != null) {
                activate();
                return true;
            }
            return false;
        }
    }

    /**
     * One binding: name, a dotted leader, then the key as a keycap chip. A conflict is only
     * expressed through the chip outline and a badge - the text itself stays neutral, so a
     * long list does not turn into a wall of coloured words.
     */
    public static class BindRow extends Row {
        private final String nameText;
        private final String keyText;
        private final int keyColor;
        private final int rowWidth;
        private final Consumer<Void> onClick;
        private final String badge;
        private final int badgeColor;
        private int chipEdge = Ui.CHIP_EDGE;
        private boolean rtl = false;
        private String rawName = "";
        private String ruleId = "";
        private String modName = "";
        private String description = "";
        private KeybindGroups.ConflictLevel conflict = KeybindGroups.ConflictLevel.NONE;
        private boolean unbound = false;
        private boolean canRebind = true;

        public BindRow(String nameText, String keyText, int keyColor, int rowWidth,
                       Consumer<Void> onClick) {
            this(nameText, keyText, keyColor, rowWidth, onClick, null, 0);
        }

        public BindRow(String nameText, String keyText, int keyColor, int rowWidth,
                       Consumer<Void> onClick, String badge, int badgeColor) {
            this.nameText = nameText;
            this.keyText = keyText;
            this.keyColor = keyColor;
            this.rowWidth = rowWidth;
            this.onClick = onClick;
            this.badge = badge;
            this.badgeColor = badgeColor;
        }

        public void setChipEdge(int chipEdge) {
            this.chipEdge = chipEdge;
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

        public void setRuleId(String ruleId) {
            this.ruleId = ruleId == null ? "" : ruleId;
        }

        public String ruleId() {
            return ruleId;
        }

        public String nameText() {
            return nameText;
        }

        public String keyText() {
            return keyText;
        }

        public void setMetadata(String modName, String description, KeybindGroups.ConflictLevel conflict,
                                boolean unbound, boolean canRebind) {
            this.modName = modName == null ? "" : modName;
            this.description = description == null ? "" : description;
            this.conflict = conflict == null ? KeybindGroups.ConflictLevel.NONE : conflict;
            this.unbound = unbound;
            this.canRebind = canRebind;
        }

        public String modName() {
            return modName;
        }

        public String description() {
            return description;
        }

        public KeybindGroups.ConflictLevel conflict() {
            return conflict;
        }

        public boolean unbound() {
            return unbound;
        }

        public boolean canRebind() {
            return canRebind;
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
            pulsePress();
            if (onClick != null) onClick.accept(null);
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, boolean hovered) {
            int mouseX = g.mouseX();
            int mouseY = g.mouseY();
            float delta = g.deltaTracker().getGameTimeDeltaPartialTick(true);

            Font font = Minecraft.getInstance().font;
            long now = net.minecraft.util.Util.getMillis();
            float a = entryAnim();
            float hover = hover(now, hovered);
            float focus = focus(now);
            float press = press(now);
            int x = getX();
            int y = getY() + Math.round((1f - a) * 10f - hover + press);
            int h = getContentHeight();
            int rowBg = Ui.mix(0x08FFFFFF, 0x24FFFFFF, hover);
            g.fill(x, y, x + rowWidth, y + h, Anim.alpha(rowBg, a));
            if (focus > 0.001f) {
                g.outline(x, y, rowWidth, h, Anim.alpha(Ui.ACCENT, a * focus));
            }

            int chipH = Math.min(h - 2, font.lineHeight + 3);
            int maxChipW = Math.max(40, rowWidth * 3 / 5);
            String shownKey = KeybindOverviewScreen.clip(font, keyText, maxChipW - Ui.S8);
            int chipW = font.width(shownKey) + Ui.S8;
            int badgeW = badge == null ? 0 : font.width(badge) + Ui.S4;
            boolean hasComment = description != null && !description.isBlank();
            int commentW = hasComment ? 12 : 0;
            int nameMax = Math.max(1, rowWidth - chipW - badgeW - commentW - Ui.S16 - Ui.S12);
            String label = nameText;
            int fullNameW = font.width(label);
            int nameW = Math.min(fullNameW, nameMax);
            int nameOffset = marqueeOffset(fullNameW, nameMax, now, hovered);
            boolean scrollingName = fullNameW > nameMax;
            int chipY = y + (h - chipH) / 2;
            int textY = y + (h - font.lineHeight) / 2;
            int leaderY = y + h / 2;
            int leaderColor = Anim.alpha(0xFF3B3F52, a);
            int edge = Anim.alpha(Ui.mix(chipEdge, Ui.ACCENT, hover * 0.35f), a);
            int keyCol = Anim.alpha(keyColor, a);
            int displayNameColor = Anim.alpha(Ui.functionNameColor(), a);

            if (rtl) {
                int chipX = x + Ui.S8;
                int nameRight = x + rowWidth - Ui.S8;
                int nameAreaLeft = scrollingName ? nameRight - nameMax : nameRight - nameW;
                int nameX = scrollingName ? nameAreaLeft - nameOffset : nameRight - nameW;
                drawName(g, font, label, nameAreaLeft, nameRight, nameX, textY,
                        displayNameColor, scrollingName);
                int commentEnd = nameAreaLeft;
                if (hasComment && nameAreaLeft - 11 >= chipX + chipW + badgeW + Ui.S4) {
                    Ui.commentBadge(g, font, nameAreaLeft - 11, y, h, Anim.alpha(Ui.ACCENT, a * 0.72f));
                    commentEnd -= 11;
                }
                Ui.leader(g, chipX + chipW + badgeW + Ui.S8, commentEnd - Ui.S4, leaderY, leaderColor);
                Ui.keycap(g, font, chipX, chipY, chipH, shownKey, edge, keyCol, hover, press);
                if (badge != null) {
                    g.text(font, badge, chipX + chipW + Ui.S4, textY,
                            Anim.alpha(badgeColor, a), true);
                }
            } else {
                int chipX = x + rowWidth - Ui.S8 - chipW;
                int nameX = x + Ui.S12;
                drawName(g, font, label, nameX, nameX + nameMax, nameX - nameOffset, textY,
                        displayNameColor, scrollingName);
                int leaderStart = nameX + nameW + Ui.S8;
                if (hasComment) {
                    int bx = nameX + nameW + Ui.S4;
                    if (bx + 8 <= chipX - badgeW - Ui.S4) {
                        Ui.commentBadge(g, font, bx, y, h, Anim.alpha(Ui.ACCENT, a * 0.72f));
                        leaderStart = bx + 8 + Ui.S4;
                    }
                }
                Ui.leader(g, leaderStart, chipX - badgeW - Ui.S4, leaderY, leaderColor);
                if (badge != null) {
                    g.text(font, badge, chipX - badgeW, textY, Anim.alpha(badgeColor, a), true);
                }
                Ui.keycap(g, font, chipX, chipY, chipH, shownKey, edge, keyCol, hover, press);
            }
        }

        private void drawName(GuiGraphicsExtractor g, Font font, String text, int areaLeft, int areaRight,
                              int textX, int textY, int color, boolean clip) {
            if (!clip) {
                g.text(font, text, textX, textY, color, true);
                return;
            }
            // The marquee must stay inside its own row and never paint over the key chip.
            g.enableScissor(areaLeft, textY - 1, areaRight, textY + font.lineHeight + 1);
            try {
                g.text(font, text, textX, textY, color, true);
            } finally {
                g.disableScissor();
            }
        }

        @Override
        public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubled) {
            // The second click of a double click used to land in the capture state and
            // silently rebind the entry to the left mouse button.
            if (doubled) return false;
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                    && isMouseOver(event.x(), event.y()) && onClick != null) {
                activate();
                return true;
            }
            return false;
        }
    }
}

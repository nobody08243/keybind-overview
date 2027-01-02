package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Snapshot import/export and named presets.
 *
 * <p>Presets and exported snapshots share one JSON schema, so loading a preset and importing
 * a snapshot are the same operation. Every destructive or bulk action asks first, and the
 * screen reports its own results instead of writing a toast on the parent screen that is
 * usually gone by the time the player comes back.
 */
public class ProfileScreen extends Screen {

    private static final int ROW_H = 18;
    private int panelW() { return Math.max(180, Math.min(440, this.width - 2 * Ui.S12)); }
    private int panelX() { return (this.width - panelW()) / 2; }
    private int dividerY = 74;
    private int footerDividerY = 200;

    private final KeybindOverviewScreen parent;
    private final Anim.Transition transition = new Anim.Transition(260, 120);
    private EditBox nameBox;
    private String pendingName = "";
    private String message = null;
    private int messageColor = 0xFFA0E8A0;
    private long messageUntil = 0;
    private long messageStartMs = 0;
    private List<String> profiles = new ArrayList<>();
    private int selected = 0;
    private int lastSelected = -1;
    private final SmoothScroll listScroll = new SmoothScroll();
    private double renderedScroll;
    private int viewTop, viewBottom;
    private int visibleRows = 1;
    private int listTop = 104;
    /** {x0, y0, x1, y1, index, action} where action 0 = load, 1 = delete. */
    private final List<int[]> rowRects = new ArrayList<>();
    private final List<int[]> arrowRects = new ArrayList<>();

    public ProfileScreen(KeybindOverviewScreen parent) {
        super(ModLanguage.text("gui.keybindoverview.presets_title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        profiles = KeybindSnapshots.listProfiles();
        if (selected >= profiles.size()) selected = Math.max(0, profiles.size() - 1);

        int w = panelW();
        int x = panelX();
        // Combined save row: [Preset name input (flex)] [Save preset]
        Component saveLbl = ModLanguage.text("gui.keybindoverview.preset_save");
        int saveW = Math.min(Math.max(58, Ui.measuredWidth(font, saveLbl)), Math.max(58, w / 3));
        int boxW = Math.max(60, w - saveW - Ui.S4);
        nameBox = new EditBox(this.font, x, 30, boxW, Ui.BTN_H, Component.empty());
        nameBox.setHint(ModLanguage.text("gui.keybindoverview.preset_name_hint"));
        nameBox.setMaxLength(40);
        nameBox.setValue(pendingName);
        nameBox.setResponder(s -> pendingName = s);
        Ui.tooltip(nameBox, "gui.keybindoverview.tooltip.profile_name");
        addRenderableWidget(nameBox);
        addRenderableWidget(Ui.button(font, Ui.fittedLabel(font, saveLbl, saveW),
                "gui.keybindoverview.tooltip.profile_save", x + boxW + Ui.S4, 30, saveW, Ui.BTN_H, b -> onSave()));

        // Snapshot actions row: equal-width [Import] [Export]
        List<ButtonFlow.Rect> ioRow = CoexistenceFooterLayout.rowRects(x, w, 53, Ui.BTN_H, Ui.S4, 2);
        addRenderableWidget(Ui.button(font,
                Ui.fittedLabel(font, ModLanguage.text("gui.keybindoverview.import_btn"), ioRow.get(0).width()),
                "gui.keybindoverview.tooltip.profile_import",
                ioRow.get(0).x(), ioRow.get(0).y(), ioRow.get(0).width(), Ui.BTN_H, b -> onImport()));
        addRenderableWidget(Ui.button(font,
                Ui.fittedLabel(font, ModLanguage.text("gui.keybindoverview.export_short"), ioRow.get(1).width()),
                "gui.keybindoverview.tooltip.profile_export",
                ioRow.get(1).x(), ioRow.get(1).y(), ioRow.get(1).width(), Ui.BTN_H, b -> {
            if (parent.exportSnapshot()) {
                String msg = parent.lastExportMessage();
                say(msg != null && !msg.isBlank() ? msg : ModLanguage.get("gui.keybindoverview.export_done_here"), Ui.OK);
            } else {
                say(ModLanguage.get("gui.keybindoverview.export_failed_here"), Ui.FAIL);
            }
        }));
        dividerY = 53 + Ui.BTN_H + 5;
        listTop = dividerY + 6;

        // Back button cleanly anchored in the bottom footer (no longer mixed into top actions).
        int backY = this.height - Ui.BTN_H - Ui.S12 - 12;
        footerDividerY = backY - 5;
        int backW = Math.min(120, w);
        addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.back"),
                "gui.keybindoverview.tooltip.back",
                x + (w - backW) / 2, backY, backW, Ui.BTN_H, b -> onClose()));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int w = panelW();
        int x = panelX();
        Ui.panel(g, Math.max(0, x - Ui.S12), Ui.S8, Math.min(this.width, w + 2 * Ui.S12),
                this.height - 2 * Ui.S8, transition.visibility());
    }

    private void say(String msg, int color) {
        message = msg;
        messageColor = color;
        messageStartMs = Util.getMillis();
        messageUntil = messageStartMs + 4000;
        // hand it to the parent too, so it survives the exit animation and the screen switch
        if (parent != null) parent.showMessage(msg, color);
    }

    private void refreshList() {
        profiles = KeybindSnapshots.listProfiles();
        if (selected >= profiles.size()) selected = Math.max(0, profiles.size() - 1);
    }

    // ------------------------------------------------------------------ actions

    private void onSave() {
        String typed = nameBox.getValue();
        if (KeybindSnapshots.sanitize(typed) == null) {
            // Keep what the player typed so they can fix it.
            say(ModLanguage.get("gui.keybindoverview.preset_name_invalid"), 0xFFFF7777);
            return;
        }
        if (KeybindSnapshots.profileExists(typed)) {
            String safe = KeybindSnapshots.sanitize(typed);
            this.minecraft.setScreen(new ConfirmScreen(this,
                    ModLanguage.text("gui.keybindoverview.confirm_title"),
                    ModLanguage.text("gui.keybindoverview.confirm_overwrite", safe),
                    ModLanguage.text("gui.keybindoverview.confirm_action_overwrite"),
                    ModLanguage.text("gui.keybindoverview.cancel"),
                    () -> doSave(typed), true));
            return;
        }
        doSave(typed);
    }

    private void doSave(String typed) {
        this.minecraft.setScreen(this);
        String saved = parent.saveProfile(typed);
        refreshList();
        if (saved != null) {
            // jump to the preset that was just written instead of leaving the list where it was
            int i = profiles.indexOf(saved);
            if (i >= 0) {
                selected = i;
                lastSelected = -1;
            }
        }
        if (saved == null) {
            say(ModLanguage.get("gui.keybindoverview.preset_save_failed_here"), 0xFFFF7777);
        } else {
            say(ModLanguage.get("gui.keybindoverview.preset_saved", saved), 0xFFA0E8A0);
            nameBox.setValue("");
            pendingName = "";
        }
    }

    private void onLoad(String name) {
        this.minecraft.setScreen(new ConfirmScreen(this,
                ModLanguage.text("gui.keybindoverview.confirm_title"),
                ModLanguage.text("gui.keybindoverview.confirm_load", name),
                ModLanguage.text("gui.keybindoverview.confirm_action_load"),
                ModLanguage.text("gui.keybindoverview.cancel"),
                () -> {
                    this.minecraft.setScreen(this);
                    var res = parent.loadProfile(name);
                    if (!res.ok()) {
                        say(ModLanguage.get("gui.keybindoverview.import_failed." + res.errorCode()), 0xFFFF7777);
                    } else if (res.applied() == 0 || res.failed() > 0 || res.skipped() > 0
                            || res.missing() > 0 || res.backup() == null) {
                        say(ModLanguage.get("gui.keybindoverview.preset_loaded_here", ToastFormats.shortPresetName(name),
                                res.applied(), res.skipped(), res.missing(), res.failed()), 0xFFFFD97A);
                    } else {
                        say(ModLanguage.get("gui.keybindoverview.preset_loaded_here", ToastFormats.shortPresetName(name),
                                res.applied(), res.skipped(), res.missing(), res.failed()), 0xFFA0E8A0);
                    }
                }, true));
    }

    private void onDelete(String name) {
        this.minecraft.setScreen(new ConfirmScreen(this,
                ModLanguage.text("gui.keybindoverview.confirm_title"),
                ModLanguage.text("gui.keybindoverview.confirm_delete", name),
                ModLanguage.text("gui.keybindoverview.confirm_action_delete"),
                ModLanguage.text("gui.keybindoverview.cancel"),
                () -> {
                    this.minecraft.setScreen(this);
                    boolean gone = parent.deleteProfile(name);
                    refreshList();
                    if (gone) {
                        say(ModLanguage.get("gui.keybindoverview.preset_deleted", name), 0xFFA0E8A0);
                    } else {
                        say(ModLanguage.get("gui.keybindoverview.preset_delete_failed", name), 0xFFFF7777);
                    }
                }, true));
    }

    private void onImport() {
        List<java.nio.file.Path> candidates = KeybindSnapshots.importCandidates();
        if (candidates.isEmpty()) {
            // no confirm dialog with a meaningless target - just say there is nothing to import
            say(ModLanguage.get("gui.keybindoverview.import_none"), 0xFFFF7777);
            return;
        }
        String target = KeybindSnapshots.displayName(candidates.get(0));
        this.minecraft.setScreen(new ConfirmScreen(this,
                ModLanguage.text("gui.keybindoverview.confirm_title"),
                ModLanguage.text("gui.keybindoverview.confirm_import", target),
                ModLanguage.text("gui.keybindoverview.confirm_action_import"),
                ModLanguage.text("gui.keybindoverview.cancel"),
                () -> {
                    this.minecraft.setScreen(this);
                    var res = parent.importSnapshot();
                    if (!res.ok()) {
                        say(ModLanguage.get("gui.keybindoverview.import_failed." + res.errorCode()), 0xFFFF7777);
                    } else if (res.applied() == 0 || res.failed() > 0 || res.skipped() > 0
                            || res.missing() > 0 || res.backup() == null) {
                        say(ModLanguage.get("gui.keybindoverview.import_done_here", res.source(),
                                res.applied(), res.skipped(), res.missing(), res.failed()), 0xFFFFD97A);
                    } else {
                        say(ModLanguage.get("gui.keybindoverview.import_done_here", res.source(),
                                res.applied(), res.skipped(), res.missing(), res.failed()), 0xFFA0E8A0);
                    }
                }, true));
    }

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

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (transition.tick() || !transition.inputReady()) return true;
        if (doubled) return true; // a double click must not delete two presets
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int[] r : arrowRects) {
                if (event.x() >= r[0] && event.x() <= r[2] && event.y() >= r[1] && event.y() <= r[3]) {
                    listScroll.scrollByPixels(r[4] * ROW_H * SmoothScroll.DEFAULT_STEP_LINES);
                    return true;
                }
            }
            for (int[] r : rowRects) {
                if (event.y() >= viewTop && event.y() < viewBottom && event.x() >= r[0] && event.x() <= r[2] && event.y() >= r[1] && event.y() <= r[3]) {
                    if (r[4] < 0 || r[4] >= profiles.size()) continue;
                    selected = r[4];
                    String name = profiles.get(r[4]);
                    if (r[5] == 0) onLoad(name);
                    else onDelete(name);
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // the wheel must not reach the list while a transition is running
        if (transition.tick() || !transition.inputReady()) return true;
        listScroll.setBounds(profiles.size() * ROW_H, Math.max(1, viewBottom - viewTop));
        listScroll.onWheel(scrollY, ROW_H * SmoothScroll.DEFAULT_STEP_LINES);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (transition.tick() || !transition.inputReady()) return true;
        int key = event.key();
        if (!nameBox.isFocused()) {
            if (key == GLFW.GLFW_KEY_UP) {
                selected = Math.max(0, selected - 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_DOWN) {
                selected = Math.min(Math.max(0, profiles.size() - 1), selected + 1);
                return true;
            }
            if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && selected >= 0 && selected < profiles.size()) {
                onLoad(profiles.get(selected));
                return true;
            }
            if (key == GLFW.GLFW_KEY_DELETE && selected >= 0 && selected < profiles.size()) {
                onDelete(profiles.get(selected));
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        transition.tick();
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(this.font, this.title, this.width / 2, Ui.S12,
                Anim.alpha(Ui.TEXT, transition.visibility()));
        Ui.accentRule(g, this.width / 2, Ui.S12 + this.font.lineHeight + 2,
                Anim.alpha(Ui.ACCENT, transition.visibility()));

        int w = panelW();
        int x = panelX();
        int y = listTop;
        rowRects.clear();
        arrowRects.clear();
        Ui.divider(g, x, dividerY, w, transition.visibility());
        Ui.divider(g, x, footerDividerY, w, transition.visibility());

        g.drawString(this.font,
                KeybindOverviewScreen.clip(this.font, ModLanguage.get("gui.keybindoverview.presets_list"),
                        Math.max(40, w - 28)), x, y, Ui.TEXT_DIM, false);
        y += Ui.S12;

        int bottom = Math.max(y + ROW_H, footerDividerY - 4);
        visibleRows = Math.max(1, (bottom - y) / ROW_H);
        int vpTop = y;
        int vpH = Math.max(ROW_H, visibleRows * ROW_H);
        viewTop = vpTop;
        viewBottom = vpTop + vpH;
        Ui.innerBox(g, x - 4, vpTop - 2, w + 8, vpH + 4, transition.visibility());
        listScroll.setBounds(profiles.size() * ROW_H, vpH);
        if (selected != lastSelected) {
            lastSelected = selected;
            listScroll.ensureIndexVisible(selected, ROW_H, vpH);
        }
        double s = listScroll.update(Util.getMillis());
        renderedScroll = s;

        if (listScroll.maxScroll() > 0) {
            Ui.triangle(g, x + w - 18, y - 9, false, s > 0.5 ? Ui.TEXT : Ui.TEXT_FAINT);
            Ui.triangle(g, x + w - 8, y - 9, true, s < listScroll.maxScroll() - 0.5 ? Ui.TEXT : Ui.TEXT_FAINT);
            arrowRects.add(new int[]{x + w - 22, y - 13, x + w - 11, y - 1, -1});
            arrowRects.add(new int[]{x + w - 12, y - 13, x + w - 1, y - 1, 1});
        }

        if (profiles.isEmpty()) {
            g.drawCenteredString(this.font, KeybindOverviewScreen.clip(this.font,
                    ModLanguage.get("gui.keybindoverview.presets_empty"), Math.max(40, w - 8)),
                    x + w / 2, vpTop + Math.max(2, (vpH - this.font.lineHeight) / 2), Ui.TEXT_FAINT);
        } else {
            int loadW = this.font.width(ModLanguage.get("gui.keybindoverview.preset_load")) + 8;
            int delW = this.font.width(ModLanguage.get("gui.keybindoverview.preset_delete")) + 8;
            int start = SmoothScroll.firstDrawnIndex(s, ROW_H, profiles.size());
            int end = SmoothScroll.lastDrawnExclusive(s, ROW_H, vpH, profiles.size());
            g.enableScissor(x - 4, vpTop, x + w + 2, viewBottom);
            try {
            for (int i = start; i < end; i++) {
                String name = profiles.get(i);
                int rowY = SmoothScroll.rowScreenY(vpTop, ROW_H, i, s);
                boolean hovered = mouseY >= vpTop && mouseY < viewBottom && mouseX >= x - 2 && mouseX <= x + w && mouseY >= rowY && mouseY < rowY + ROW_H;
                if (i == selected) {
                    g.fill(x - 2, rowY, x + w, rowY + ROW_H - 1, 0x2466CCFF);
                    g.fill(x - 2, rowY, x, rowY + ROW_H - 1, Ui.ACCENT);
                } else if (hovered) {
                    g.fill(x - 2, rowY, x + w, rowY + ROW_H - 1, 0x18FFFFFF);
                }
                int textY = rowY + (ROW_H - 1 - this.font.lineHeight) / 2;
                g.drawString(this.font,
                        KeybindOverviewScreen.clip(this.font, name, Math.max(24, w - loadW - delW - Ui.S12)),
                        x + 2, textY, Ui.TEXT, true);

                int lx0 = x + w - loadW - delW - Ui.S4;
                int dx0 = x + w - delW - 2;
                boolean lHov = hovered && mouseX >= lx0 && mouseX < lx0 + loadW;
                boolean dHov = hovered && mouseX >= dx0 && mouseX < dx0 + delW;
                g.fill(lx0, rowY + 2, lx0 + loadW, rowY + ROW_H - 3, lHov ? 0xFF284258 : 0xFF1F2A3A);
                g.renderOutline(lx0, rowY + 2, loadW, ROW_H - 5, lHov ? Ui.ACCENT : 0xFF3E4E68);
                g.drawString(this.font, ModLanguage.get("gui.keybindoverview.preset_load"), lx0 + 4, textY, Ui.ACCENT, false);
                g.fill(dx0, rowY + 2, dx0 + delW, rowY + ROW_H - 3, dHov ? 0xFF4E232A : 0xFF321C22);
                g.renderOutline(dx0, rowY + 2, delW, ROW_H - 5, dHov ? Ui.FAIL : 0xFF6B3A42);
                g.drawString(this.font, ModLanguage.get("gui.keybindoverview.preset_delete"), dx0 + 4, textY, Ui.FAIL, false);
                rowRects.add(new int[]{lx0, rowY, lx0 + loadW, rowY + ROW_H, i, 0});
                rowRects.add(new int[]{dx0, rowY, dx0 + delW, rowY + ROW_H, i, 1});
                if (mouseY >= vpTop && mouseY < viewBottom && mouseY >= rowY && mouseY < rowY + ROW_H) {
                    if (lHov) Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.profile_load", mouseX, mouseY);
                    if (dHov) Ui.hoverTooltip(g, font, "gui.keybindoverview.tooltip.profile_delete", mouseX, mouseY);
                }
            }
            } finally { g.disableScissor(); }
            Ui.scrollbar(g, x + w + 1, vpTop, viewBottom, s, listScroll.maxScroll(),
                    profiles.size() * ROW_H, vpH, false, transition.visibility());
        }

        boolean showMsg = message != null && Util.getMillis() < messageUntil;
        if (showMsg) {
            // a pill inside the panel, not a line that can be half cut by the panel edge
            int toastMaxW = Math.min(520, this.width - Ui.S16);
            String text = KeybindOverviewScreen.clip(this.font, message, toastMaxW - Ui.S16 - Ui.S8);
            Ui.pill(g, this.font, this.width / 2, Ui.toastY(this.height, this.font.lineHeight), text, messageColor,
                    Anim.window(Util.getMillis(), messageStartMs, messageUntil, 100L, 180L), toastMaxW);
        } else {
            g.drawCenteredString(this.font,
                    KeybindOverviewScreen.clip(this.font, ModLanguage.get("gui.keybindoverview.presets_footer"),
                            this.width - 2 * Ui.S8),
                    this.width / 2, this.height - Ui.S16 - Ui.S4, Ui.TEXT_DIM);
        }
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.fill(0, 0, this.width, this.height, overlay);
        }
    }


    Screen kbo$parent() { return parent; }
}

package com.keybindoverview;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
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
 * Snapshot import/export and named presets.
 *
 * <p>Presets and exported snapshots share one JSON schema, so loading a preset and importing
 * a snapshot are the same operation. Every destructive or bulk action asks first, and the
 * screen reports its own results instead of writing a toast on the parent screen that is
 * usually gone by the time the player comes back.
 */
public class ProfileScreen extends class_437 {

    private static final int ROW_H = 14;

    private final KeybindOverviewScreen parent;
    private final Anim.Transition transition = new Anim.Transition(260, 120);
    private class_342 nameBox;
    private String pendingName = "";
    private String message = null;
    private int messageColor = 0xFFA0E8A0;
    private long messageUntil = 0;
    private List<String> profiles = new ArrayList<>();
    private int selected = 0;
    private int lastSelected = -1;
    private int scroll = 0;
    private int visibleRows = 1;
    /** {x0, y0, x1, y1, index, action} where action 0 = load, 1 = delete. */
    private final List<int[]> rowRects = new ArrayList<>();
    private final List<int[]> arrowRects = new ArrayList<>();

    public ProfileScreen(KeybindOverviewScreen parent) {
        super(class_2561.method_43471("gui.keybindoverview.presets_title"));
        this.parent = parent;
    }

    @Override
    protected void method_25426() {
        profiles = KeybindSnapshots.listProfiles();
        if (selected >= profiles.size()) selected = Math.max(0, profiles.size() - 1);

        int w = Math.min(260, Math.max(110, this.field_22789 - 24));
        int x = (this.field_22789 - w) / 2;
        nameBox = new class_342(this.field_22793, x, 28, w, 18, class_2561.method_43473());
        nameBox.method_47404(class_2561.method_43471("gui.keybindoverview.preset_name_hint"));
        nameBox.method_1880(40);
        nameBox.method_1852(pendingName);
        nameBox.method_1863(s -> pendingName = s);
        method_37063(nameBox);

        int bw = Math.max(52, Math.min(120, (w - 6) / 2));
        int by = 52;
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.preset_save"), b -> onSave())
                .method_46434(x, by, bw, 18).method_46431());
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.import_btn"), b -> onImport())
                .method_46434(x + bw + 6, by, bw, 18).method_46431());
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.export_short"), b -> {
            parent.exportSnapshot();
            say(class_1074.method_4662("gui.keybindoverview.export_done_here"), 0xFFA0E8A0);
        }).method_46434(x, by + 22, bw, 18).method_46431());
        method_37063(class_4185.method_46430(class_2561.method_43471("gui.keybindoverview.back"), b -> method_25419())
                .method_46434(x + bw + 6, by + 22, bw, 18).method_46431());
    }

    private void say(String msg, int color) {
        message = msg;
        messageColor = color;
        messageUntil = class_156.method_658() + 4000;
    }

    private void refreshList() {
        profiles = KeybindSnapshots.listProfiles();
        if (selected >= profiles.size()) selected = Math.max(0, profiles.size() - 1);
    }

    // ------------------------------------------------------------------ actions

    private void onSave() {
        String typed = nameBox.method_1882();
        if (KeybindSnapshots.sanitize(typed) == null) {
            // Keep what the player typed so they can fix it.
            say(class_1074.method_4662("gui.keybindoverview.preset_name_invalid"), 0xFFFF7777);
            return;
        }
        if (KeybindSnapshots.profileExists(typed)) {
            String safe = KeybindSnapshots.sanitize(typed);
            this.field_22787.method_1507(new ConfirmScreen(this,
                    class_2561.method_43471("gui.keybindoverview.confirm_title"),
                    class_2561.method_43469("gui.keybindoverview.confirm_overwrite", safe),
                    class_2561.method_43471("gui.keybindoverview.confirm_yes"),
                    class_2561.method_43471("gui.keybindoverview.confirm_no"),
                    () -> doSave(typed), true));
            return;
        }
        doSave(typed);
    }

    private void doSave(String typed) {
        this.field_22787.method_1507(this);
        String saved = parent.saveProfile(typed);
        refreshList();
        if (saved == null) {
            say(class_1074.method_4662("gui.keybindoverview.preset_save_failed_here"), 0xFFFF7777);
        } else {
            say(class_1074.method_4662("gui.keybindoverview.preset_saved", saved), 0xFFA0E8A0);
            nameBox.method_1852("");
            pendingName = "";
        }
    }

    private void onLoad(String name) {
        this.field_22787.method_1507(new ConfirmScreen(this,
                class_2561.method_43471("gui.keybindoverview.confirm_title"),
                class_2561.method_43469("gui.keybindoverview.confirm_load", name),
                class_2561.method_43471("gui.keybindoverview.confirm_yes"),
                class_2561.method_43471("gui.keybindoverview.confirm_no"),
                () -> {
                    this.field_22787.method_1507(this);
                    var res = parent.loadProfile(name);
                    if (!res.ok()) {
                        say(class_1074.method_4662("gui.keybindoverview.import_failed." + res.errorCode()), 0xFFFF7777);
                    } else if (res.applied() == 0 || res.failed() > 0) {
                        say(class_1074.method_4662("gui.keybindoverview.preset_loaded_here", name,
                                res.applied(), res.skipped(), res.missing(), res.failed()), 0xFFFFD97A);
                    } else {
                        say(class_1074.method_4662("gui.keybindoverview.preset_loaded_here", name,
                                res.applied(), res.skipped(), res.missing(), res.failed()), 0xFFA0E8A0);
                    }
                }, true));
    }

    private void onDelete(String name) {
        this.field_22787.method_1507(new ConfirmScreen(this,
                class_2561.method_43471("gui.keybindoverview.confirm_title"),
                class_2561.method_43469("gui.keybindoverview.confirm_delete", name),
                class_2561.method_43471("gui.keybindoverview.confirm_yes"),
                class_2561.method_43471("gui.keybindoverview.confirm_no"),
                () -> {
                    this.field_22787.method_1507(this);
                    boolean gone = parent.deleteProfile(name);
                    refreshList();
                    if (gone) {
                        say(class_1074.method_4662("gui.keybindoverview.preset_deleted", name), 0xFFA0E8A0);
                    } else {
                        say(class_1074.method_4662("gui.keybindoverview.preset_delete_failed", name), 0xFFFF7777);
                    }
                }, true));
    }

    private void onImport() {
        List<java.nio.file.Path> candidates = KeybindSnapshots.importCandidates();
        if (candidates.isEmpty()) {
            // no confirm dialog with a meaningless target - just say there is nothing to import
            say(class_1074.method_4662("gui.keybindoverview.import_none"), 0xFFFF7777);
            return;
        }
        String target = KeybindSnapshots.displayName(candidates.get(0));
        this.field_22787.method_1507(new ConfirmScreen(this,
                class_2561.method_43471("gui.keybindoverview.confirm_title"),
                class_2561.method_43469("gui.keybindoverview.confirm_import", target),
                class_2561.method_43471("gui.keybindoverview.confirm_yes"),
                class_2561.method_43471("gui.keybindoverview.confirm_no"),
                () -> {
                    this.field_22787.method_1507(this);
                    var res = parent.importSnapshot();
                    if (!res.ok()) {
                        say(class_1074.method_4662("gui.keybindoverview.import_failed." + res.errorCode()), 0xFFFF7777);
                    } else if (res.applied() == 0 || res.failed() > 0) {
                        say(class_1074.method_4662("gui.keybindoverview.import_done_here", res.source(),
                                res.applied(), res.skipped(), res.missing(), res.failed()), 0xFFFFD97A);
                    } else {
                        say(class_1074.method_4662("gui.keybindoverview.import_done_here", res.source(),
                                res.applied(), res.skipped(), res.missing(), res.failed()), 0xFFA0E8A0);
                    }
                }, true));
    }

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

    // ------------------------------------------------------------------ input

    @Override
    public boolean method_25402(class_11909 event, boolean doubled) {
        if (transition.tick() || transition.closing()) return true;
        if (doubled) return true; // a double click must not delete two presets
        if (event.method_74245() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int[] r : arrowRects) {
                if (event.comp_4798() >= r[0] && event.comp_4798() <= r[2] && event.comp_4799() >= r[1] && event.comp_4799() <= r[3]) {
                    scroll += r[4];
                    return true;
                }
            }
            for (int[] r : rowRects) {
                if (event.comp_4798() >= r[0] && event.comp_4798() <= r[2] && event.comp_4799() >= r[1] && event.comp_4799() <= r[3]) {
                    selected = r[4];
                    String name = profiles.get(r[4]);
                    if (r[5] == 0) onLoad(name);
                    else onDelete(name);
                    return true;
                }
            }
        }
        return super.method_25402(event, doubled);
    }

    @Override
    public boolean method_25401(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll += scrollY > 0 ? -1 : 1;
        return true;
    }

    @Override
    public boolean method_25404(class_11908 event) {
        if (transition.tick() || transition.closing()) return true;
        int key = event.comp_4795();
        if (!nameBox.method_25370()) {
            if (key == GLFW.GLFW_KEY_UP) {
                selected = Math.max(0, selected - 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_DOWN) {
                selected = Math.min(Math.max(0, profiles.size() - 1), selected + 1);
                return true;
            }
            if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && !profiles.isEmpty()) {
                onLoad(profiles.get(selected));
                return true;
            }
            if (key == GLFW.GLFW_KEY_DELETE && !profiles.isEmpty()) {
                onDelete(profiles.get(selected));
                return true;
            }
        }
        return super.method_25404(event);
    }

    @Override
    public void method_25394(class_332 g, int mouseX, int mouseY, float delta) {
        super.method_25394(g, mouseX, mouseY, delta);
        if (transition.tick()) return;
        g.method_27534(this.field_22793, this.field_22785, this.field_22789 / 2, 10,
                Anim.alpha(0xFFFFFFFF, transition.visibility()));

        int w = Math.min(260, Math.max(110, this.field_22789 - 24));
        int x = (this.field_22789 - w) / 2;
        int y = 104;
        rowRects.clear();
        arrowRects.clear();

        g.method_51433(this.field_22793, class_1074.method_4662("gui.keybindoverview.presets_list"), x, y, 0xFFA0A0A0, false);
        y += 12;

        int bottom = this.field_22790 - 26;
        visibleRows = Math.max(1, (bottom - y) / ROW_H);
        int maxScroll = Math.max(0, profiles.size() - visibleRows);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        if (selected != lastSelected) {
            lastSelected = selected;
            if (selected < scroll) scroll = selected;
            if (selected >= scroll + visibleRows) scroll = selected - visibleRows + 1;
        }

        if (maxScroll > 0) {
            g.method_51433(this.field_22793, "\u25B2", x + w - 20, y - 12,
                    scroll > 0 ? 0xFFFFFFFF : 0xFF505050, false);
            g.method_51433(this.field_22793, "\u25BC", x + w - 10, y - 12,
                    scroll < maxScroll ? 0xFFFFFFFF : 0xFF505050, false);
            arrowRects.add(new int[]{x + w - 22, y - 13, x + w - 11, y - 1, -1});
            arrowRects.add(new int[]{x + w - 12, y - 13, x + w - 1, y - 1, 1});
        }

        if (profiles.isEmpty()) {
            g.method_51433(this.field_22793, class_1074.method_4662("gui.keybindoverview.presets_empty"), x, y, 0xFF707070, false);
        } else {
            int loadW = this.field_22793.method_1727(class_1074.method_4662("gui.keybindoverview.preset_load")) + 6;
            int delW = this.field_22793.method_1727(class_1074.method_4662("gui.keybindoverview.preset_delete")) + 6;
            for (int i = scroll; i < Math.min(profiles.size(), scroll + visibleRows); i++) {
                String name = profiles.get(i);
                int rowY = y + (i - scroll) * ROW_H;
                boolean hovered = mouseX >= x && mouseX <= x + w && mouseY >= rowY && mouseY < rowY + ROW_H;
                if (i == selected) {
                    g.method_25294(x - 2, rowY - 1, x + w, rowY + ROW_H, 0x30FFFFFF);
                } else if (hovered) {
                    g.method_25294(x - 2, rowY - 1, x + w, rowY + ROW_H, 0x18FFFFFF);
                }
                g.method_51433(this.field_22793,
                        KeybindOverviewScreen.clip(this.field_22793, name, w - loadW - delW - 12),
                        x, rowY + 2, 0xFFE8E8E8, true);

                int lx0 = x + w - loadW - delW - 6;
                int dx0 = x + w - delW - 2;
                g.method_51433(this.field_22793, class_1074.method_4662("gui.keybindoverview.preset_load"), lx0, rowY + 2, 0xFF66CCFF, true);
                g.method_51433(this.field_22793, class_1074.method_4662("gui.keybindoverview.preset_delete"), dx0, rowY + 2, 0xFFFF7777, true);
                rowRects.add(new int[]{lx0 - 2, rowY, lx0 + loadW, rowY + ROW_H, i, 0});
                rowRects.add(new int[]{dx0 - 2, rowY, dx0 + delW, rowY + ROW_H, i, 1});
            }
        }

        String footer = message != null && class_156.method_658() < messageUntil
                ? message
                : class_1074.method_4662("gui.keybindoverview.presets_footer");
        int color = message != null && class_156.method_658() < messageUntil ? messageColor : 0xFF8A8A8A;
        g.method_25300(this.field_22793,
                KeybindOverviewScreen.clip(this.field_22793, footer, this.field_22789 - 16),
                this.field_22789 / 2, this.field_22790 - 14, color);
        int overlay = transition.overlayArgb();
        if (overlay != 0) {
            g.method_25294(0, 0, this.field_22789, this.field_22790, overlay);
        }
    }
}

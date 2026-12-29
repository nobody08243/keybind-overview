package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.nio.file.Path;
import java.util.List;

/** Offline import by a pasteable full path, with an explicit overwrite confirmation step. */
public final class CatalogImportScreen extends Screen {
    private final CatalogScreen parent;
    private EditBox pathBox;
    private String error;

    public CatalogImportScreen(CatalogScreen parent) {
        super(ModLanguage.text("gui.keybindoverview.catalog_import"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int x = Ui.narrowX(width);
        int w = Ui.narrowW(width);
        pathBox = new EditBox(font, x, 66, w, Ui.BTN_H, Component.empty());
        pathBox.setMaxLength(2048);
        pathBox.setHint(ModLanguage.text("gui.keybindoverview.catalog_path_hint"));
        Ui.tooltip(pathBox, "gui.keybindoverview.tooltip.catalog_path");
        addRenderableWidget(pathBox);
        List<String> keys = List.of("catalog_import", "catalog_open", "cancel");
        List<Integer> widths = keys.stream().map(k -> Ui.measuredWidth(font,
                ModLanguage.text("gui.keybindoverview." + k))).toList();
        ButtonFlow.Result flow = ButtonFlow.flow(widths, x, 106, w, Ui.S4, Ui.BTN_H);
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            Runnable action = switch (key) {
                case "catalog_import" -> this::tryImport;
                case "catalog_open" -> parent::openFolder;
                default -> this::onClose;
            };
            addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview." + key,
                    "gui.keybindoverview.tooltip." + key, flow.rects().get(i), b -> action.run()));
        }
    }

    private void tryImport() {
        final Path source;
        try { source = Path.of(pathBox.getValue().trim()); }
        catch (Exception e) { error = String.valueOf(e.getMessage()); return; }
        if (CoexistenceCatalogStore.importFile(source, false)) {
            success(source);
            return;
        }
        if ("exists".equals(CoexistenceCatalogStore.lastError())) {
            String detail = CoexistenceCatalogStore.lastErrorDetail();
            minecraft.setScreen(new ConfirmScreen(this, ModLanguage.text("gui.keybindoverview.confirm_title"),
                    ModLanguage.text("gui.keybindoverview.catalog_confirm_overwrite", detail),
                    ModLanguage.text("gui.keybindoverview.catalog_overwrite"),
                    ModLanguage.text("gui.keybindoverview.cancel"), () -> {
                minecraft.setScreen(this);
                if (CoexistenceCatalogStore.importFile(source, true)) success(source);
                else error = CoexistenceCatalogStore.lastErrorDetail();
            }, true));
        } else error = CoexistenceCatalogStore.lastErrorDetail();
    }

    private void success(Path source) {
        parent.refreshAfterEdit();
        parent.say(ModLanguage.get("gui.keybindoverview.catalog_imported", source.toString()), Ui.OK);
        minecraft.setScreen(parent);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int x = Ui.narrowX(width);
        int w = Ui.narrowW(width);
        g.drawCenteredString(font, title, width / 2, 16, Ui.TEXT);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_path"), x, 52, Ui.TEXT, false);
        String help = ModLanguage.get("gui.keybindoverview.catalog_path_help");
        g.drawString(font, KeybindOverviewScreen.clip(font, help, w), x, 92, Ui.TEXT_DIM, false);
        if (error != null) {
            List<FormattedCharSequence> lines = font.split(Component.literal(error), w);
            int y = Math.min(height - 30, 150);
            for (int i = 0; i < Math.min(3, lines.size()); i++) g.drawString(font, lines.get(i), x, y + i * 11, Ui.FAIL, false);
        }
    }
}

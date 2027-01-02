package com.keybindoverview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;

/** Offline import by a pasteable full path, with an explicit overwrite confirmation step. */
public final class CatalogImportScreen extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger("KeybindOverview");
    private final CatalogScreen parent;
    private EditBox pathBox;
    private String error;
    private java.util.List<CoexistenceCatalogs.View> preImportViews;

    public CatalogImportScreen(CatalogScreen parent) {
        super(ModLanguage.text("gui.keybindoverview.catalog_import"));
        this.parent = parent;
    }

    private int buttonY = 112;
    private int actionsBottom = 130;

    private net.minecraft.client.gui.components.Button importBtn;

    @Override
    protected void init() {
        int x = Ui.narrowX(width);
        int w = Ui.narrowW(width);
        pathBox = new EditBox(font, x, 60, w, Ui.BTN_H, Component.empty());
        pathBox.setMaxLength(2048);
        pathBox.setHint(ModLanguage.text("gui.keybindoverview.catalog_path_hint"));
        Ui.tooltip(pathBox, "gui.keybindoverview.tooltip.catalog_path");
        addRenderableWidget(pathBox);
        List<FormattedCharSequence> helpLines = font.split(
                ModLanguage.text("gui.keybindoverview.catalog_path_help"), Math.max(80, w));
        buttonY = 60 + Ui.BTN_H + 8 + helpLines.size() * (font.lineHeight + 2) + 12;
        int openW = Math.max(58, Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.catalog_open")));
        int cancelW = Math.max(48, Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.cancel")));
        int impW = Math.max(58, Ui.measuredWidth(font, ModLanguage.text("gui.keybindoverview.catalog_import")));
        if (openW + cancelW + impW + 2 * Ui.S4 + 8 <= w) {
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.catalog_open"),
                    "gui.keybindoverview.tooltip.catalog_open", x, buttonY, openW, Ui.BTN_H, b -> parent.openFolder()));
            int impX = x + w - impW;
            int cancelX = impX - Ui.S4 - cancelW;
            addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.cancel"),
                    "gui.keybindoverview.tooltip.cancel", cancelX, buttonY, cancelW, Ui.BTN_H, b -> onClose()));
            importBtn = addRenderableWidget(Ui.button(font, ModLanguage.text("gui.keybindoverview.catalog_import"),
                    "gui.keybindoverview.tooltip.catalog_import", impX, buttonY, impW, Ui.BTN_H, b -> tryImport()));
            actionsBottom = buttonY + Ui.BTN_H;
        } else {
            List<String> keys = List.of("catalog_open", "cancel", "catalog_import");
            List<Integer> widths = List.of(openW, cancelW, impW);
            ButtonFlow.Result flow = ButtonFlow.flow(widths, x, buttonY, w, Ui.S4, Ui.BTN_H);
            actionsBottom = flow.bottom();
            addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.catalog_open",
                    "gui.keybindoverview.tooltip.catalog_open", flow.rects().get(0), b -> parent.openFolder()));
            addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.cancel",
                    "gui.keybindoverview.tooltip.cancel", flow.rects().get(1), b -> onClose()));
            importBtn = addRenderableWidget(Ui.measuredButton(font, "gui.keybindoverview.catalog_import",
                    "gui.keybindoverview.tooltip.catalog_import", flow.rects().get(2), b -> tryImport()));
        }
    }

    private String localizedImportError() {
        String code = CoexistenceCatalogStore.lastError();
        if ("exists".equals(code)) code = "conflict";
        if (code == null || !java.util.Set.of("parse", "type", "version", "io", "missing", "conflict", "invalid", "schema", "not_found", "path", "too_large", "too_deep", "is_directory").contains(code)) code = "parse";
        String detail = CoexistenceCatalogStore.lastErrorDetail();
        String fn = detail == null || detail.isBlank() ? "" : CatalogErrorText.fileNameOf(detail);
        String reasonKey = "gui.keybindoverview.coexistence_error." + code;
        if ("parse".equals(code) && detail != null) {
            if (detail.contains("exceeds size limit")) reasonKey = "gui.keybindoverview.coexistence_error.too_large";
            else if (detail.contains("exceeds depth limit")) reasonKey = "gui.keybindoverview.coexistence_error.too_deep";
        }
        return ModLanguage.get("gui.keybindoverview.catalog_error", ModLanguage.get(reasonKey), fn);
    }

    private void tryImport() {
        preImportViews = CoexistenceCatalogStore.views();
        final Path source;
        try { source = Path.of(pathBox.getValue().trim()); }
        catch (Exception e) { LogSanitizer.warn(LOGGER, "Invalid catalog import path", e); error = ModLanguage.get("gui.keybindoverview.coexistence_error.path"); return; }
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
                else error = localizedImportError();
            }, true));
        } else error = localizedImportError();
    }

    private void success(Path source) {
        for (var cv : CoexistenceCatalogStore.views()) {
            if (!cv.valid() || cv.catalog() == null) continue;
            CoexistenceCatalogs.View pv = preImportViews == null ? null : preImportViews.stream().filter(x -> x.catalog() != null && x.catalog().id().equals(cv.catalog().id())).findFirst().orElse(null);
            if (pv == null || !java.util.Objects.equals(pv.catalog(), cv.catalog())) {
                KeybindOverviewScreen.recordCatalogUndo(cv.catalog().id(), pv != null ? pv.catalog() : null, pv != null && pv.file() != null);
            }
            break;
        }
        parent.refreshAfterEdit();
        LOGGER.info("Imported catalog file: {}", source.getFileName()); parent.say(ModLanguage.get("gui.keybindoverview.catalog_imported", source.getFileName() != null ? source.getFileName().toString() : source.toString()), Ui.OK);
        minecraft.setScreen(parent);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int x = Math.max(0, Ui.narrowX(width) - Ui.S12);
        int w = Math.min(width - x, Ui.narrowW(width) + 2 * Ui.S12);
        Ui.panel(g, x, Ui.S12, w, Math.max(120, Math.min(height - 2 * Ui.S12, actionsBottom + 48)), 1f);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int x = Ui.narrowX(width);
        int w = Ui.narrowW(width);
        g.drawCenteredString(font, title, width / 2, 22, Ui.TEXT);
        Ui.accentRule(g, width / 2, 22 + font.lineHeight + 2, Ui.ACCENT);
        g.drawString(font, ModLanguage.get("gui.keybindoverview.catalog_path"), x, 46, Ui.TEXT, false);
        int hy = 60 + Ui.BTN_H + 8;
        for (FormattedCharSequence line : font.split(
                ModLanguage.text("gui.keybindoverview.catalog_path_help"), Math.max(80, w))) {
            g.drawString(font, line, x, hy, Ui.TEXT_DIM, false);
            hy += font.lineHeight + 2;
        }
        Ui.divider(g, x, buttonY - 5, w, 1f);
        if (importBtn != null) {
            g.renderOutline(importBtn.getX() - 1, importBtn.getY() - 1,
                    importBtn.getWidth() + 2, importBtn.getHeight() + 2, Ui.ACCENT);
        }
        if (error != null) {
            List<FormattedCharSequence> lines = font.split(Component.literal(error), Math.max(60, w - Ui.S12));
            int y = Math.min(height - 24, actionsBottom + Ui.S8);
            int maxLines = Math.max(1, Math.min(3, (height - y - Ui.S8) / (font.lineHeight + 2)));
            int boxH = maxLines * (font.lineHeight + 2) + 6;
            g.fill(x, y, x + w, y + boxH, 0xCC2A161A);
            g.renderOutline(x, y, w, boxH, 0x88FF7777);
            for (int i = 0; i < maxLines && i < lines.size(); i++) {
                g.drawString(font, lines.get(i), x + 6, y + 3 + i * (font.lineHeight + 2), Ui.FAIL, false);
            }
        }
    }
}

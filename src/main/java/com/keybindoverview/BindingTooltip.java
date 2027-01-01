package com.keybindoverview;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Shared rich binding tooltip assembly (full name, mod name + key, wrapped description, action hint). */
public final class BindingTooltip {
    private BindingTooltip() {}

    public static List<Component> build(Font font, String fullName, String modName, String keyText,
                                        KeybindGroups.ConflictLevel conflict, String description,
                                        String actionKey, int wrapW) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(fullName == null ? "" : fullName));
        String meta = (modName == null ? "" : modName) + " \u00b7 " + (keyText == null ? "" : keyText);
        if (conflict == KeybindGroups.ConflictLevel.HARD) {
            meta += " \u00b7 " + ModLanguage.get("gui.keybindoverview.tooltip_conflict_hard");
        } else if (conflict == KeybindGroups.ConflictLevel.POTENTIAL) {
            meta += " \u00b7 " + ModLanguage.get("gui.keybindoverview.tooltip_conflict_potential");
        } else if (conflict == KeybindGroups.ConflictLevel.SOFT) {
            meta += " \u00b7 " + ModLanguage.get("gui.keybindoverview.tooltip_conflict_soft");
        }
        lines.add(Component.literal(meta).withStyle(ChatFormatting.GRAY));
        if (description != null && !description.isBlank()) {
            lines.add(Component.empty());
            int w = Math.min(300, Math.max(100, wrapW));
            for (String para : description.split("\n")) {
                if (para.isBlank()) continue;
                for (FormattedCharSequence seq : font.split(Component.literal(para.trim()), w)) {
                    lines.add(Component.literal(CatalogGroupScreen.seqToString(seq))
                            .withStyle(ChatFormatting.GRAY));
                }
            }
        }
        lines.add(Component.empty());
        lines.add(ModLanguage.text(actionKey));
        return lines;
    }
}
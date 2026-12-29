package com.keybindoverview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/**
 * Small translation facade backed only by Minecraft's active language.
 *
 * <p>There is deliberately no mod-owned language selection or preference file here. Vanilla
 * resolves translatable components when they are rendered and resolves {@link I18n} lookups when
 * they are requested, so reopening or rebuilding a screen after a game-language change uses the
 * newly selected language. An old preference file, if one exists, is simply ignored and left
 * untouched.</p>
 */
public final class ModLanguage {
    private ModLanguage() {}

    public static String get(String key, Object... args) {
        return I18n.get(key, args);
    }

    public static Component text(String key, Object... args) {
        return Component.translatable(key, args);
    }

    /** Optional mod-owned description key; absent keys stay absent instead of showing their ID. */
    public static String optional(String key) {
        return key != null && I18n.exists(key) ? I18n.get(key) : "";
    }

    /** Cache identity for translated model snapshots. */
    public static String currentId() {
        return Minecraft.getInstance().getLanguageManager().getSelected();
    }
}

package com.keybindoverview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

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

    /** Resolves only keys actually supplied by the active game/mod resources; no translation table. */
    public static String bindingName(String modId, String rawKey, String... fallbacks) {
        for (String candidate : bindingTranslationKeys(modId, rawKey)) {
            if (I18n.exists(candidate)) return I18n.get(candidate);
        }
        if (fallbacks != null) for (String fallback : fallbacks) {
            if (fallback != null && !fallback.isBlank()) return fallback;
        }
        return rawKey == null || rawKey.isBlank() ? "?" : rawKey;
    }

    static List<String> bindingTranslationKeys(String modId, String rawKey) {
        List<String> keys = new ArrayList<>();
        if (rawKey == null || rawKey.isBlank()) return keys;
        keys.add(rawKey);
        if (rawKey.indexOf('.') < 0 && modId != null && !modId.isBlank()) {
            keys.add(modId + ".config." + rawKey);
            keys.add(modId + ".hotkey." + rawKey);
        }
        return List.copyOf(keys);
    }

    /** Optional mod-owned description key; absent keys stay absent instead of showing their ID. */
    public static String optional(String key) {
        return key != null && I18n.exists(key) ? I18n.get(key) : "";
    }

    /** Cache identity for translated model snapshots. */
    public static String currentId() {
        return Minecraft.getInstance().getLanguageManager().getSelected();
    }

    /** Pure String.format wrapper matching I18n placeholder formatting without I18n fallback strings. */
    public static String formatMessage(String template, Object... args) {
        if (template == null) return "";
        if (args == null || args.length == 0) return template;
        try {
            return String.format(java.util.Locale.ROOT, template, args);
        } catch (RuntimeException e) {
            return template;
        }
    }
}

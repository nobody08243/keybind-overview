package com.keybindoverview;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Optional malilib compat (read via reflection, everything guarded): malilib 0.27.x
 * hotkeys (MiniHUD / Tweakeroo / Litematica / ...) are KeybindMulti instances that do
 * NOT live in the vanilla KeyMapping registry, so they must be enumerated through
 * malilib itself: InputEventHandler.getKeybindManager().getKeybindCategories() ->
 * KeybindCategory(getModName, getCategory, getHotkeys) -> IHotkey.getName() +
 * getKeybind() -> IKeybind.getKeys() (GLFW codes, multi-key combos stored
 * comma-separated).
 *
 * <p>The live {@code hotkey} object is kept so the overview can also rebind malilib
 * hotkeys in-game (IKeybind: clearKeys/addKey/markDirty; ConfigHotkey:
 * setValueFromString for restore-default). Persistence of such changes depends on
 * malilib's own config save cycle.
 */
public final class MalilibCompat {

    private static final Logger LOGGER = LoggerFactory.getLogger("KeybindOverview");

    public record MalilibHotkey(String modName, String categoryKey, String categoryName,
                                String configName, String displayName, String description,
                                String primarySaveKey, List<String> extraSaveKeys,
                                boolean unbound, Boolean isDefault, Object hotkey) {}

    private MalilibCompat() {}

    public static List<MalilibHotkey> collect() {
        return collect(null);
    }

    /** Collects standard malilib KeybindCategory hotkeys and records their live IKeybind objects. */
    static List<MalilibHotkey> collect(java.util.Set<Object> seenKeybinds) {
        List<MalilibHotkey> out = new ArrayList<>();
        if (!FabricLoader.getInstance().isModLoaded("malilib")) return out;
        try {
            Class<?> managerClass = Class.forName("fi.dy.masa.malilib.event.InputEventHandler");
            Object manager = managerClass.getMethod("getKeybindManager").invoke(null);
            Object categories = manager.getClass().getMethod("getKeybindCategories").invoke(manager);
            for (Object category : (List<?>) categories) {
                try {
                    String modName = (String) category.getClass().getMethod("getModName").invoke(category);
                    String categoryName = readCategoryName(category);
                    List<?> hotkeys = (List<?>) category.getClass().getMethod("getHotkeys").invoke(category);
                    for (Object hotkey : hotkeys) {
                        try {
                            Object keybind = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
                            if (seenKeybinds != null && keybind != null) seenKeybinds.add(keybind);
                            String configName = (String) hotkey.getClass().getMethod("getName").invoke(hotkey);
                            String guiDisplayName = readDisplayText(hotkey, "getConfigGuiDisplayName");
                            String translatedName = readDisplayText(hotkey, "getTranslatedName");
                            String prettyName = readDisplayText(hotkey, "getPrettyName");
                            String displayName = preferredDisplayName(guiDisplayName, translatedName, prettyName, configName);
                            String description = normalizeComment(readComment(hotkey), configName);
                            if (!description.isEmpty() && displayName != null
                                    && description.equals(stripFormatting(displayName).trim())) description = "";
                            List<?> keys = (List<?>) keybind.getClass().getMethod("getKeys").invoke(keybind);
                            String primary = null;
                            List<String> extras = new ArrayList<>();
                            if (keys != null) {
                                for (Object k : keys) {
                                    int code = ((Number) k).intValue();
                                    String name = keyCodeToSaveKey(code);
                                    if (name == null || name.equals("key.keyboard.unknown")) continue;
                                    if (primary == null) primary = name;
                                    else extras.add(name);
                                }
                            }
                            boolean unbound = (primary == null);
                            Boolean isDefault = readIsDefault(hotkey);
                            out.add(new MalilibHotkey(modName == null ? "?" : modName,
                                    rawCategoryKey(category), categoryName == null ? "?" : categoryName,
                                    configName == null ? "?" : configName,
                                    displayName, description == null ? "" : description,
                                    primary == null ? "" : primary, List.copyOf(extras),
                                    unbound, isDefault, hotkey));
                        } catch (Throwable t) {
                            LogSanitizer.debug(LOGGER, "Failed to read malilib hotkey in {}", t, modName);
                        }
                    }
                } catch (Throwable t) {
                    LogSanitizer.warn(LOGGER, "Failed to read malilib keybind category {}", t, category);
                }
            }
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "malilib compat failed; hotkeys will not be listed", t);
        }
        return out;
    }

    /** Uses malilib's own current-language display pipeline, preserving any source color codes. */
    private static String readString(Object target, String method) {
        try {
            Object value = target.getClass().getMethod(method).invoke(target);
            return value instanceof String s && !s.isBlank() ? s : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Reads a String or Minecraft Component while preserving legacy/RGB color formatting. */
    static String readDisplayText(Object target, String method) {
        try {
            Object value = target.getClass().getMethod(method).invoke(target);
            if (value instanceof String s) return s.isBlank() ? null : s;
            if (value instanceof net.minecraft.network.chat.Component comp) {
                String serialized = componentToLegacy(comp);
                return serialized.isBlank() ? null : serialized;
            }
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Reads comment text from malilib/masa/tweakermore config objects (String or Component). */
    static String readComment(Object hotkey) {
        for (String method : new String[]{"getComment", "getTranslatedComment", "getCommentComponent"}) {
            String value = readDisplayText(hotkey, method);
            if (value != null && !value.isBlank()) return value;
        }
        return null;
    }

    /** Serializes a Component's inline style colors to legacy § codes for uniform list/tooltip rendering. */
    static String componentToLegacy(net.minecraft.network.chat.Component component) {
        if (component == null) return "";
        StringBuilder out = new StringBuilder();
        final String[] lastCode = {""};
        component.visit((style, text) -> {
            if (text == null || text.isEmpty()) return java.util.Optional.empty();
            String code = styleToLegacyCode(style);
            if (!code.equals(lastCode[0])) {
                if (code.isEmpty() && !lastCode[0].isEmpty()) out.append("\u00A7r");
                else if (!code.isEmpty()) {
                    if (!lastCode[0].isEmpty()) out.append("\u00A7r");
                    out.append(code);
                }
                lastCode[0] = code;
            }
            out.append(text);
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return out.toString();
    }

    private static String styleToLegacyCode(net.minecraft.network.chat.Style style) {
        if (style == null || style.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        net.minecraft.network.chat.TextColor color = style.getColor();
        if (color != null) {
            String name = color.serialize();
            String mapped = switch (name) {
                case "black" -> "\u00A70";
                case "dark_blue" -> "\u00A71";
                case "dark_green" -> "\u00A72";
                case "dark_aqua" -> "\u00A73";
                case "dark_red" -> "\u00A74";
                case "dark_purple" -> "\u00A75";
                case "gold" -> "\u00A76";
                case "gray" -> "\u00A77";
                case "dark_gray" -> "\u00A78";
                case "blue" -> "\u00A79";
                case "green" -> "\u00A7a";
                case "aqua" -> "\u00A7b";
                case "red" -> "\u00A7c";
                case "light_purple" -> "\u00A7d";
                case "yellow" -> "\u00A7e";
                case "white" -> "\u00A7f";
                default -> nearestLegacyColor(color.getValue());
            };
            sb.append(mapped);
        }
        if (style.isBold()) sb.append("\u00A7l");
        if (style.isItalic()) sb.append("\u00A7o");
        if (style.isUnderlined()) sb.append("\u00A7n");
        if (style.isStrikethrough()) sb.append("\u00A7m");
        if (style.isObfuscated()) sb.append("\u00A7k");
        return sb.toString();
    }

    /** Maps an arbitrary RGB TextColor to the closest standard Minecraft formatting code. */
    private static String nearestLegacyColor(int rgb) {
        int[] palette = {
                0x000000, 0x0000AA, 0x00AA00, 0x00AAAA,
                0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
                0x555555, 0x5555FF, 0x55FF55, 0x55FFFF,
                0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
        };
        char[] codes = {'0','1','2','3','4','5','6','7','8','9','a','b','c','d','e','f'};
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int best = 15;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < palette.length; i++) {
            int dr = r - ((palette[i] >> 16) & 0xFF);
            int dg = g - ((palette[i] >> 8) & 0xFF);
            int db = b - (palette[i] & 0xFF);
            int d = dr * dr + dg * dg + db * db;
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return "\u00A7" + codes[best];
    }

    /** Normalizes line endings and removes blank edges or obvious untranslated key placeholders. */
    static String normalizeComment(String raw, String configName) {
        if (raw == null || raw.isBlank()) return "";
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (normalized.isEmpty()) return "";
        String plain = stripFormatting(normalized);
        if (configName != null && plain.equals(configName)) return "";
        if (plain.indexOf(' ') < 0 && plain.indexOf('\n') < 0
                && (plain.contains(".comment.") || plain.endsWith(".comment"))) {
            return "";
        }
        return normalized;
    }

    /** Strips Minecraft legacy § formatting codes (including §x hex sequences). */
    public static String stripFormatting(String s) {
        if (s == null || s.isEmpty() || s.indexOf('\u00A7') < 0) return s == null ? "" : s;
        StringBuilder out = new StringBuilder(s.length());
        int len = s.length();
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            if (c == '\u00A7' && i + 1 < len) {
                char next = Character.toLowerCase(s.charAt(i + 1));
                if (next == 'x' && i + 13 < len) {
                    i += 13;
                    continue;
                }
                i++;
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    /** Exact GUI display name first, translated name second, pretty name third, raw ID last. */
    static String preferredDisplayName(String guiDisplayName, String translated, String pretty, String raw) {
        if (guiDisplayName != null && !guiDisplayName.isBlank()) return guiDisplayName;
        return preferredDisplayName(translated, pretty, raw);
    }

    /** Translation first, malilib's readable pretty name second, stable raw ID only as a last resort. */
    static String preferredDisplayName(String translated, String pretty, String raw) {
        if (translated != null && !translated.isBlank()) return translated;
        if (pretty != null && !pretty.isBlank()) return pretty;
        return raw == null || raw.isBlank() ? "?" : raw;
    }

    /**
     * getCategory() returns a translated display string in current malilib. Its backing field
     * still holds the stable translation key supplied at registration; rules use that key.
     * Older builds without the field use an empty key rather than a localized identity.
     */
    private static String rawCategoryKey(Object category) {
        if (category == null) return "";
        try {
            var field = category.getClass().getDeclaredField("categoryName");
            field.setAccessible(true);
            Object value = field.get(category);
            return value instanceof String s ? s : "";
        } catch (Throwable t) {
            return "";
        }
    }

    /** malilib uses getCategory() in 0.27.x; keep getCategoryName() fallback for older builds. */
    private static String readCategoryName(Object category) {
        try {
            Method m = category.getClass().getMethod("getCategory");
            Object v = m.invoke(category);
            return v != null ? String.valueOf(v) : "?";
        } catch (NoSuchMethodException ignored) {
            try {
                Method m = category.getClass().getMethod("getCategoryName");
                Object v = m.invoke(category);
                return v != null ? String.valueOf(v) : "?";
            } catch (Throwable t) {
                LogSanitizer.debug(LOGGER, "malilib category has neither getCategory() nor getCategoryName()", t);
                return "?";
            }
        } catch (Throwable t) {
            LogSanitizer.debug(LOGGER, "Failed to invoke getCategory() on malilib category", t);
            return "?";
        }
    }

    /** Maps malilib key codes (positive = GLFW key, -100..-93 = mouse buttons) to InputConstants names. */
    static String keyCodeToSaveKey(int code) {
        if (code >= -100 && code <= -90) {
            return InputConstantsHolder.MOUSE.getOrCreate(code + 100).getName();
        }
        if (code < 0) return null;
        return InputConstantsHolder.KEYSYM.getOrCreate(code).getName();
    }

    /** Checks the keybind itself (not boolean value on ConfigBooleanHotkeyed) for modification. */
    private static Boolean readIsDefault(Object hotkey) {
        try {
            Object kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            return readIsDefaultFromKeybind(kb);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Boolean readIsDefaultFromKeybind(Object kb) {
        if (kb == null) return null;
        try {
            try {
                Object v = kb.getClass().getMethod("isModified").invoke(kb);
                if (v instanceof Boolean b) return !b;
            } catch (NoSuchMethodException ignored) {
            }
            try {
                Object cur = kb.getClass().getMethod("getStringValue").invoke(kb);
                Object def = kb.getClass().getMethod("getDefaultStringValue").invoke(kb);
                if (cur instanceof String cs && def instanceof String ds) {
                    return cs.equalsIgnoreCase(ds);
                }
            } catch (NoSuchMethodException ignored) {
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Reads the raw storage string of a malilib keybind for exact undo. */
    public static String getHotkeyStringValue(Object hotkey) {
        if (hotkey instanceof LpctoolsCompat.LiveHandle lpc) {
            return LpctoolsCompat.getStringValue(lpc);
        }
        try {
            Object kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            return readKeybindString(kb);
        } catch (Throwable t) {
            return null;
        }
    }

    static String readKeybindString(Object kb) {
        if (kb == null) return null;
        try {
            Object v = kb.getClass().getMethod("getStringValue").invoke(kb);
            return v instanceof String s ? s : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Restores a malilib keybind to an exact storage string (used by Undo). */
    public static boolean setHotkeyStringValue(Object hotkey, String value) {
        if (hotkey instanceof LpctoolsCompat.LiveHandle lpc) {
            return LpctoolsCompat.setStringValue(lpc, value);
        }
        if (value == null) {
            LOGGER.warn("Skipping malilib hotkey restore because raw snapshot value is unavailable");
            return false;
        }
        try {
            Object kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            if (!setKeybindString(kb, value)) return false;
            saveMalilibConfigs();
            return true;
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "Failed to restore malilib hotkey value {}", t, value);
            return false;
        }
    }

    static boolean setKeybindString(Object kb, String value) {
        if (kb == null || value == null) return false;
        try {
            kb.getClass().getMethod("setValueFromString", String.class).invoke(kb, value);
            kb.getClass().getMethod("markDirty").invoke(kb);
            return true;
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "Failed to apply malilib keybind string {}", t, value);
            return false;
        }
    }

    /** Clears all keys on a malilib hotkey (unbind). */
    public static boolean unbindLive(Object hotkey) {
        if (hotkey instanceof LpctoolsCompat.LiveHandle lpc) {
            return LpctoolsCompat.unbind(lpc);
        }
        try {
            Object kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            if (!unbindKeybind(kb)) return false;
            saveMalilibConfigs();
            return true;
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "Failed to unbind malilib hotkey {}", t, hotkey);
            return false;
        }
    }

    static boolean unbindKeybind(Object kb) {
        if (kb == null) return false;
        try {
            kb.getClass().getMethod("clearKeys").invoke(kb);
            kb.getClass().getMethod("markDirty").invoke(kb);
            return true;
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "Failed to clear malilib keybind {}", t, kb);
            return false;
        }
    }

    /** Best-effort immediate save via malilib ConfigManager after live rebind/reset. */
    static void saveMalilibConfigs() {
        try {
            Class<?> cmClass = Class.forName("fi.dy.masa.malilib.config.ConfigManager");
            Object cm = cmClass.getMethod("getInstance").invoke(null);
            for (String mName : new String[]{"saveAllConfigs", "onConfigsChanged"}) {
                try {
                    Method m = cm.getClass().getMethod(mName);
                    m.invoke(cm);
                    return;
                } catch (NoSuchMethodException ignored) {
                }
            }
        } catch (Throwable t) {
            LogSanitizer.debug(LOGGER, "Unable to trigger immediate malilib config save", t);
        }
    }

    /** Rebinds a malilib hotkey to a single GLFW key code (keyboard only). */
    public static boolean rebindLive(Object hotkey, int glfwCode) {
        return rebindLiveCombo(hotkey, new int[]{glfwCode});
    }

    /**
     * Rebinds a malilib hotkey to a full multi-key combo (keyboard only).
     * The old implementation always cleared the keybind and added one key, which silently
     * destroyed existing combos; the whole combo is now written as-is.
     */
    public static boolean rebindLiveCombo(Object hotkey, int[] glfwCodes) {
        if (hotkey instanceof LpctoolsCompat.LiveHandle lpc) {
            return LpctoolsCompat.rebindCombo(lpc, glfwCodes);
        }
        if (glfwCodes == null || glfwCodes.length == 0) return false;
        try {
            Object kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            if (!rebindKeybindCombo(kb, glfwCodes)) return false;
            saveMalilibConfigs();
            return true;
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "Failed to rebind malilib hotkey {} to combo {}",
                    t, hotkey, java.util.Arrays.toString(glfwCodes));
            return false;
        }
    }

    static boolean rebindKeybindCombo(Object kb, int[] glfwCodes) {
        if (kb == null || glfwCodes == null || glfwCodes.length == 0) return false;
        String previous = readKeybindString(kb);
        try {
            kb.getClass().getMethod("clearKeys").invoke(kb);
            Method addKey = kb.getClass().getMethod("addKey", int.class);
            for (int code : glfwCodes) {
                if (code >= 0) addKey.invoke(kb, code);
            }
            kb.getClass().getMethod("markDirty").invoke(kb);
            return true;
        } catch (Throwable t) {
            if (previous != null) {
                try {
                    kb.getClass().getMethod("setValueFromString", String.class).invoke(kb, previous);
                    kb.getClass().getMethod("markDirty").invoke(kb);
                } catch (Throwable ignored) {
                    LOGGER.warn("Could not roll back malilib keybind after a failed rebind");
                }
            }
            LogSanitizer.warn(LOGGER, "Failed to rebind malilib keybind {} to combo {}",
                    t, kb, java.util.Arrays.toString(glfwCodes));
            return false;
        }
    }

    /** Restores a malilib hotkey to its configured default (supports ConfigHotkey & ConfigBooleanHotkeyed). */
    public static boolean restoreDefaultLive(Object hotkey) {
        if (hotkey instanceof LpctoolsCompat.LiveHandle lpc) {
            return LpctoolsCompat.restoreDefault(lpc);
        }
        try {
            Object kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            if (!restoreKeybindDefault(kb, hotkey)) return false;
            saveMalilibConfigs();
            return true;
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "Failed to restore default for malilib hotkey {}", t, hotkey);
            return false;
        }
    }

    static boolean restoreKeybindDefault(Object kb, Object hotkey) {
        if (kb == null) return false;
        try {
            try {
                Method m = kb.getClass().getMethod("resetToDefault");
                m.invoke(kb);
                kb.getClass().getMethod("markDirty").invoke(kb);
                return true;
            } catch (NoSuchMethodException ignored) {
            }
            String def = invokeOptionalString(kb, "getDefaultStringValue");
            if (def == null && hotkey != null) def = invokeOptionalString(hotkey, "getDefaultHotkeyStringValue");
            if (def == null && hotkey != null) def = invokeOptionalString(hotkey, "getDefaultStringValue");
            if (def != null) {
                try {
                    kb.getClass().getMethod("setValueFromString", String.class).invoke(kb, def);
                } catch (NoSuchMethodException ignored) {
                    if (hotkey != null) {
                        hotkey.getClass().getMethod("setValueFromString", String.class).invoke(hotkey, def);
                    } else {
                        throw ignored;
                    }
                }
                kb.getClass().getMethod("markDirty").invoke(kb);
                return true;
            }
            LOGGER.warn("Could not find default reset method for malilib keybind {}", kb.getClass().getName());
            return false;
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "Failed to restore default for malilib keybind {}", t, kb);
            return false;
        }
    }

    private static String invokeOptionalString(Object target, String methodName) {
        try {
            Object v = target.getClass().getMethod(methodName).invoke(target);
            return v instanceof String s ? s : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Cached vanilla enum access (avoids repeating InputConstants.Type lookups). */
    private static final class InputConstantsHolder {
        static final com.mojang.blaze3d.platform.InputConstants.Type KEYSYM =
                com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM;
        static final com.mojang.blaze3d.platform.InputConstants.Type MOUSE =
                com.mojang.blaze3d.platform.InputConstants.Type.MOUSE;
    }
}

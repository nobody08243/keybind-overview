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
                            String configName = (String) hotkey.getClass().getMethod("getName").invoke(hotkey);
                            String translatedName = readString(hotkey, "getTranslatedName");
                            String prettyName = readString(hotkey, "getPrettyName");
                            String displayName = preferredDisplayName(translatedName, prettyName, configName);
                            String description = readString(hotkey, "getComment");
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
                            LOGGER.debug("Failed to read malilib hotkey in {}", modName, t);
                        }
                    }
                } catch (Throwable t) {
                    LOGGER.warn("Failed to read malilib keybind category {}", category, t);
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("malilib compat failed; hotkeys will not be listed", t);
        }
        return out;
    }

    /** Uses malilib's own current-language display pipeline, never a mod-owned translation table. */
    private static String readString(Object target, String method) {
        try {
            Object value = target.getClass().getMethod(method).invoke(target);
            return value instanceof String s && !s.isBlank() ? s : null;
        } catch (Throwable t) {
            return null;
        }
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
                LOGGER.debug("malilib category has neither getCategory() nor getCategoryName()", t);
                return "?";
            }
        } catch (Throwable t) {
            LOGGER.debug("Failed to invoke getCategory() on malilib category", t);
            return "?";
        }
    }

    /** Maps malilib key codes (positive = GLFW key, -100..-93 = mouse buttons) to InputConstants names. */
    private static String keyCodeToSaveKey(int code) {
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
        try {
            Object kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            Object v = kb.getClass().getMethod("getStringValue").invoke(kb);
            return v instanceof String s ? s : "";
        } catch (Throwable t) {
            return "";
        }
    }

    /** Restores a malilib keybind to an exact storage string (used by Undo). */
    public static boolean setHotkeyStringValue(Object hotkey, String value) {
        try {
            Object kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            kb.getClass().getMethod("setValueFromString", String.class).invoke(kb, value == null ? "" : value);
            kb.getClass().getMethod("markDirty").invoke(kb);
            saveMalilibConfigs();
            return true;
        } catch (Throwable t) {
            LOGGER.warn("Failed to restore malilib hotkey value {}", value, t);
            return false;
        }
    }

    /** Clears all keys on a malilib hotkey (unbind). */
    public static boolean unbindLive(Object hotkey) {
        try {
            Object kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            kb.getClass().getMethod("clearKeys").invoke(kb);
            kb.getClass().getMethod("markDirty").invoke(kb);
            saveMalilibConfigs();
            return true;
        } catch (Throwable t) {
            LOGGER.warn("Failed to unbind malilib hotkey {}", hotkey, t);
            return false;
        }
    }

    /** Best-effort immediate save via malilib ConfigManager after live rebind/reset. */
    private static void saveMalilibConfigs() {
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
            LOGGER.debug("Unable to trigger immediate malilib config save", t);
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
        if (glfwCodes == null || glfwCodes.length == 0) return false;
        String previous = null;
        Object kb = null;
        try {
            kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            try {
                Object v = kb.getClass().getMethod("getStringValue").invoke(kb);
                if (v instanceof String str) previous = str;
            } catch (Throwable ignored) {
                // no readable previous value; rollback below becomes best effort
            }
            kb.getClass().getMethod("clearKeys").invoke(kb);
            Method addKey = kb.getClass().getMethod("addKey", int.class);
            for (int code : glfwCodes) {
                if (code >= 0) addKey.invoke(kb, code);
            }
            kb.getClass().getMethod("markDirty").invoke(kb);
            saveMalilibConfigs();
            return true;
        } catch (Throwable t) {
            // The keybind may already have been cleared - put the old value back instead of
            // leaving the player with a half-applied (or empty) hotkey.
            if (kb != null && previous != null) {
                try {
                    kb.getClass().getMethod("setValueFromString", String.class).invoke(kb, previous);
                    kb.getClass().getMethod("markDirty").invoke(kb);
                    saveMalilibConfigs();
                } catch (Throwable ignored) {
                    LOGGER.warn("Could not roll back malilib hotkey after a failed rebind");
                }
            }
            LOGGER.warn("Failed to rebind malilib hotkey {} to combo {}",
                    hotkey, java.util.Arrays.toString(glfwCodes), t);
            return false;
        }
    }

    /** Restores a malilib hotkey to its configured default (supports ConfigHotkey & ConfigBooleanHotkeyed). */
    public static boolean restoreDefaultLive(Object hotkey) {
        try {
            Object kb = hotkey.getClass().getMethod("getKeybind").invoke(hotkey);
            // 1) IKeybind.resetToDefault() works on both ConfigHotkey and ConfigBooleanHotkeyed
            try {
                Method m = kb.getClass().getMethod("resetToDefault");
                m.invoke(kb);
                kb.getClass().getMethod("markDirty").invoke(kb);
                saveMalilibConfigs();
                return true;
            } catch (NoSuchMethodException ignored) {
            }
            // 2) Fallback: read default string from hotkey or keybind
            String def = invokeOptionalString(kb, "getDefaultStringValue");
            if (def == null) def = invokeOptionalString(hotkey, "getDefaultHotkeyStringValue");
            if (def == null) def = invokeOptionalString(hotkey, "getDefaultStringValue");
            if (def != null) {
                try {
                    kb.getClass().getMethod("setValueFromString", String.class).invoke(kb, def);
                } catch (NoSuchMethodException ignored) {
                    hotkey.getClass().getMethod("setValueFromString", String.class).invoke(hotkey, def);
                }
                kb.getClass().getMethod("markDirty").invoke(kb);
                saveMalilibConfigs();
                return true;
            }
            LOGGER.warn("Could not find default reset method for malilib hotkey {}", hotkey.getClass().getName());
            return false;
        } catch (Throwable t) {
            LOGGER.warn("Failed to restore default for malilib hotkey {}", hotkey, t);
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

package com.keybindoverview;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Optional read-only adapter for the Command Keys mod (dev.terminalmc.commandkeys), which
 * does not register vanilla KeyMappings: it stores InputConstants.Key names in its own
 * config and hooks raw key events via mixins. We therefore read config/commandkeys.json
 * directly (tolerantly - any unexpected shape yields no group).
 *
 * <p>Config shape (per its mc1.21.11 sources): root has "profiles": [{name, links: [...],
 * macros: [{name, keybind: {keyName, limitKeyName}, altKeybind: {...}, messages:
 * [{string, delayTicks}]}]}], "spDefault"/"mpDefault" indices. The displayed profile
 * mirrors Command Keys' own selection: a profile whose "links" contain the current server
 * address / level name wins, otherwise the configured singleplayer / multiplayer default.
 * Inactive profiles remain hidden and entries are strictly read-only.
 *
 * <p>Known boundary: {@code limitKeyName} is currently passed as an extra key in the combo
 * signature; do not change that conflict-signature policy without explicit user confirmation.
 */
public final class CommandKeysAdapter {

    public record MacroEntry(String label, String keyText, String saveKey, String limitSaveKey, boolean unbound) {}

    public record Result(String profileName, List<MacroEntry> entries) {}

    private CommandKeysAdapter() {}

    /** @return null when Command Keys is not loaded or its config file is absent/unreadable. */
    public static Result read(Minecraft mc) {
        if (!FabricLoader.getInstance().isModLoaded("commandkeys")) return null;
        try {
            Path file = FabricLoader.getInstance().getConfigDir().resolve("commandkeys.json");
            if (!Files.isRegularFile(file)) return null;
            JsonObject root = JsonParser.parseString(JsonFileLimits.readJsonWithLimit(file, JsonFileLimits.DEFAULT_MAX_BYTES)).getAsJsonObject();

            JsonArray profileArr = root.getAsJsonArray("profiles");
            if (profileArr == null) return null;
            List<JsonObject> profiles = new ArrayList<>();
            for (JsonElement el : profileArr) {
                if (el.isJsonObject()) profiles.add(el.getAsJsonObject());
            }
            if (profiles.isEmpty()) return null;

            boolean singleplayer = mc.getSingleplayerServer() != null;
            String current = null;
            if (singleplayer) {
                try {
                    current = mc.getSingleplayerServer().getWorldData().getLevelName();
                } catch (Throwable ignored) {
                }
            } else if (mc.getCurrentServer() != null) {
                current = mc.getCurrentServer().ip;
            }
            JsonObject active = pickActive(profiles, current,
                    singleplayer ? getInt(root, "spDefault", 0) : getInt(root, "mpDefault", 0));

            List<MacroEntry> entries = new ArrayList<>();
            JsonArray macros = active.getAsJsonArray("macros");
            if (macros != null) {
                for (JsonElement el : macros) {
                    if (!el.isJsonObject()) continue;
                    JsonObject macro = el.getAsJsonObject();
                    String label = macroLabel(macro);
                    addKeybindEntry(entries, label, macro.get("keybind"), false);
                    addKeybindEntry(entries, label + " (alt)", macro.get("altKeybind"), true);
                }
            }
            return new Result(optString(active, "name", ""), List.copyOf(entries));
        } catch (Throwable t) {
            return null;
        }
    }

    private static void addKeybindEntry(List<MacroEntry> entries, String label, JsonElement kb, boolean isAlt) {
        if (kb == null || !kb.isJsonObject()) return;
        String keyName = optString(kb.getAsJsonObject(), "keyName", null);
        if (keyName == null || keyName.isBlank() || keyName.equals("key.keyboard.unknown")) {
            // Do not create phantom "(alt) Unbound" entries when altKeybind isn't actually set
            if (!isAlt) {
                entries.add(new MacroEntry(label, "", null, null, true));
            }
            return;
        }
        String limitName = optString(kb.getAsJsonObject(), "limitKeyName", null);
        boolean hasLimit = limitName != null && !limitName.isBlank()
                && !limitName.equals("key.keyboard.unknown");
        entries.add(new MacroEntry(label,
                comboKeyDisplay(keyName, limitName, hasLimit),
                keyName,
                hasLimit ? limitName : null,
                false));
    }

    private static JsonObject pickActive(List<JsonObject> profiles, String current, int defaultIdx) {
        if (current != null && !current.isBlank()) {
            for (JsonObject p : profiles) {
                JsonArray links = p.getAsJsonArray("links");
                if (links == null) continue;
                for (JsonElement l : links) {
                    if (l.isJsonPrimitive() && current.equals(l.getAsString())) return p;
                }
            }
        }
        int idx = Math.floorMod(defaultIdx, profiles.size());
        return profiles.get(idx);
    }

    private static String macroLabel(JsonObject macro) {
        String name = optString(macro, "name", "");
        if (!name.isBlank()) return name;
        // Never leak raw command/chat message text from unnamed macros
        return ModLanguage.get("gui.keybindoverview.unnamed_macro");
    }

    /** Translated key label like the vanilla controls screen shows ("Y", "Mouse 5"...). */
    /** Pure display helper: modifier keys first (Ctrl/Shift/Alt/Win) for Command Keys combos; matching/signature unchanged. */
    public static String comboKeyDisplay(String keyName, String limitName, boolean hasLimit) {
        return hasLimit ? KeybindGroups.comboDisplay(keyName, java.util.List.of(limitName)) : keyDisplay(keyName);
    }

    public static String keyDisplay(String keyName) {
        return KeybindGroups.keyDisplay(keyName);
    }

    private static String optString(JsonObject obj, String member, String def) {
        try {
            JsonElement el = obj.get(member);
            if (el != null && el.isJsonPrimitive()) return el.getAsString();
        } catch (Throwable ignored) {
        }
        return def;
    }

    private static int getInt(JsonObject obj, String member, int def) {
        try {
            JsonElement el = obj.get(member);
            if (el != null && el.isJsonPrimitive()) return el.getAsInt();
        } catch (Throwable ignored) {
        }
        return def;
    }
}

package com.keybindoverview;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Optional read-only adapter for Inventory Profiles Next (mod id inventoryprofilesnext, libipn).
 * Reads config/inventoryprofilesnext/inventoryprofiles.json: Hotkeys.main.keys and alternatives[].keys hold comma-separated KeyCodes names (e.g. "E", "LEFT_CONTROL,E");
 * an empty string means unbound. Never writes to IPN files.
 * Pure Java/Gson parsing (no Minecraft classes) so offline unit tests exercise the real logic.
 */
public final class IpnAdapter {
    public static final String MOD_ID = "inventoryprofilesnext";
    public static final String LIB_MOD_ID = "libipn";
    public static final String GROUP_KEY = "inventoryprofilesnext";
    public static final long MAX_BYTES = 4L * 1024 * 1024;

    public record IpnBinding(String id, String hotkeyId, boolean alternative,
                             String saveKey, List<String> extras, boolean unbound) {
        public IpnBinding {
            extras = extras == null ? List.of() : List.copyOf(extras);
        }

        public List<String> keySet() {
            if (unbound || saveKey == null || saveKey.isBlank()) return List.of();
            if (extras.isEmpty()) return List.of(saveKey);
            List<String> all = new ArrayList<>();
            all.add(saveKey);
            all.addAll(extras);
            return List.copyOf(all);
        }
    }

    public record ParseResult(List<IpnBinding> bindings, int skippedCount) {
        public ParseResult {
            bindings = List.copyOf(bindings);
        }

        public static ParseResult empty() {
            return new ParseResult(List.of(), 0);
        }
    }

    private static final FileChangeThrottle REFRESH_THROTTLE = new FileChangeThrottle(FileChangeThrottle.DEFAULT_INTERVAL_MS);
    private static volatile Path cachedPath;
    private static volatile long cachedMtime = Long.MIN_VALUE;
    private static volatile long cachedSize = -1L;
    private static volatile ParseResult cachedResult;

    private IpnAdapter() {}

    /**
     * Throttled read-only check suitable for calling from {@code Screen.tick()}.
     * Stats {@code inventoryprofiles.json} at most once per throttle window; returns true
     * and clears the cache only when existence, mtime, or size actually changed.
     */
    public static boolean pollIfChanged() {
        long now = System.currentTimeMillis();
        if (!REFRESH_THROTTLE.shouldCheck(now)) return false;
        try {
            boolean modLoaded = FabricLoader.getInstance().isModLoaded(MOD_ID)
                    || FabricLoader.getInstance().isModLoaded(LIB_MOD_ID);
            Path cfgDir = modLoaded ? FabricLoader.getInstance().getConfigDir() : null;
            Path file = cfgDir == null ? null : cfgDir.resolve("inventoryprofilesnext").resolve("inventoryprofiles.json");
            boolean exists = file != null && Files.isRegularFile(file);
            long mtime = exists ? Files.getLastModifiedTime(file).toMillis() : Long.MIN_VALUE;
            long size = exists ? Files.size(file) : -1L;
            if (!REFRESH_THROTTLE.updateSignature(exists, mtime, size)) return false;
            invalidateCache();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Clears the in-memory parse cache so the next {@link #read()} re-parses from disk. */
    public static void invalidateCache() {
        cachedResult = null;
        cachedPath = null;
        cachedMtime = Long.MIN_VALUE;
        cachedSize = -1L;
    }

    /** Runtime read with mtime+size cache. Null means no group should be created. */
    public static ParseResult read() {
        try {
            Path cfgDir = FabricLoader.getInstance().getConfigDir();
            if (cfgDir == null) return null;
            Path file = cfgDir.resolve("inventoryprofilesnext").resolve("inventoryprofiles.json");
            boolean exists = Files.isRegularFile(file);
            boolean modLoaded = FabricLoader.getInstance().isModLoaded(MOD_ID)
                    || FabricLoader.getInstance().isModLoaded(LIB_MOD_ID);
            if (!exists || !modLoaded) {
                invalidateCache();
                REFRESH_THROTTLE.sync(false, Long.MIN_VALUE, -1L, System.currentTimeMillis());
                return null;
            }
            long mtime = Files.getLastModifiedTime(file).toMillis();
            long size = Files.size(file);
            if (cachedResult != null && file.equals(cachedPath)
                    && mtime == cachedMtime && size == cachedSize) {
                return cachedResult;
            }
            ParseResult r = readFile(file);
            cachedPath = file;
            cachedMtime = mtime;
            cachedSize = size;
            cachedResult = r;
            REFRESH_THROTTLE.sync(true, mtime, size, System.currentTimeMillis());
            return r;
        } catch (Throwable t) {
            return null;
        }
    }

    public static ParseResult readFile(Path file) {
        try {
            if (file == null || !Files.isRegularFile(file)) return ParseResult.empty();
            return parse(JsonFileLimits.readJsonWithLimit(file, MAX_BYTES));
        } catch (Throwable t) {
            return ParseResult.empty();
        }
    }
    /** Pure parse of inventoryprofiles.json text. Never throws; corrupted json yields empty result. */
    public static ParseResult parse(String json) {
        try {
            if (json == null || json.isBlank()) return ParseResult.empty();
            JsonElement rootEl = JsonParser.parseString(json);
            if (rootEl == null || !rootEl.isJsonObject()) return ParseResult.empty();
            JsonElement hkEl = rootEl.getAsJsonObject().get("Hotkeys");
            if (hkEl == null) hkEl = rootEl;
            if (!hkEl.isJsonObject()) return ParseResult.empty();
            List<IpnBinding> out = new ArrayList<>();
            Map<String, Integer> idCounts = new LinkedHashMap<>();
            int skipped = 0;
            for (Map.Entry<String, JsonElement> en : hkEl.getAsJsonObject().entrySet()) {
                String hkId = en.getKey();
                if (hkId == null || hkId.isBlank()) { skipped++; continue; }
                JsonElement val = en.getValue();
                if (val == null || !val.isJsonObject()) { skipped++; continue; }
                JsonObject obj = val.getAsJsonObject();
                if (!obj.has("main") && !obj.has("keys") && !obj.has("alternatives")) { continue; }
                JsonElement mainEl = obj.has("main") ? obj.get("main") : (obj.has("keys") ? obj : null);
                if (mainEl != null) {
                    IpnBinding b = toBinding(hkId, "ipn:" + hkId + ":main", false, mainEl, idCounts);
                    if (b == null) skipped++; else out.add(b);
                }
                JsonElement altEl = obj.get("alternatives");
                if (altEl != null && altEl.isJsonArray()) {
                    int idx = 0;
                    for (JsonElement el : altEl.getAsJsonArray()) {
                        IpnBinding b = toBinding(hkId, "ipn:" + hkId + ":alt" + idx, true, el, idCounts);
                        if (b == null) skipped++; else out.add(b);
                        idx++;
                    }
                } else if (altEl != null && altEl.isJsonObject()) {
                    IpnBinding b = toBinding(hkId, "ipn:" + hkId + ":alt0", true, altEl, idCounts);
                    if (b == null) skipped++; else out.add(b);
                }
            }
            return new ParseResult(dedupeBindings(out), skipped);
        } catch (Throwable t) {
            return ParseResult.empty();
        }
    }

    private static IpnBinding toBinding(String hkId, String baseId, boolean alt,
                                        JsonElement kb, Map<String, Integer> idCounts) {
        JsonElement keysEl = kb;
        if (kb != null && kb.isJsonObject()) {
            JsonObject o = kb.getAsJsonObject();
            if (!o.has("keys")) return null;
            keysEl = o.get("keys");
        }
        List<String> mapped = mapKeys(keysEl);
        if (mapped == null) return null;
        String saveKey = "";
        List<String> extras = List.of();
        boolean unbound = mapped.isEmpty();
        if (!unbound) {
            int primaryIdx = 0;
            for (int i = 0; i < mapped.size(); i++) {
                if (!isModifierSaveKey(mapped.get(i))) { primaryIdx = i; break; }
            }
            saveKey = mapped.get(primaryIdx);
            List<String> ex = new ArrayList<>();
            for (int i = 0; i < mapped.size(); i++) if (i != primaryIdx) ex.add(mapped.get(i));
            extras = List.copyOf(ex);
        }
        Integer n = idCounts.get(baseId);
        String unique = n == null ? baseId : baseId + ":" + n;
        idCounts.put(baseId, n == null ? 2 : n + 1);
        return new IpnBinding(unique, hkId, alt, saveKey, extras, unbound);
    }
    /** Pure helper: true when the token maps to one of the six left/right Ctrl/Shift/Alt save keys. */
    public static boolean isModifierSaveKey(String saveKey) {
        return switch (saveKey) {
            case "key.keyboard.left.control", "key.keyboard.right.control",
                 "key.keyboard.left.shift", "key.keyboard.right.shift",
                 "key.keyboard.left.alt", "key.keyboard.right.alt" -> true;
            default -> false;
        };
    }

    /**
     * Maps IPN keys field to ordered MC saveKeys. Empty list = unbound; null = invalid/unknown
     * key token present (caller must skip and count the item).
     */
    public static List<String> mapKeys(JsonElement el) {
        List<String> rawTokens = new ArrayList<>();
        try {
            if (el == null || el.isJsonNull()) return List.of();
            if (el.isJsonPrimitive()) {
                for (String tok : el.getAsString().split(",")) rawTokens.add(tok.trim());
            } else if (el.isJsonArray()) {
                for (JsonElement e : el.getAsJsonArray()) {
                    if (e != null && e.isJsonPrimitive()) rawTokens.add(e.getAsString().trim());
                }
            } else {
                return null;
            }
        } catch (Throwable t) {
            return null;
        }
        List<String> mapped = new ArrayList<>();
        for (String tok : rawTokens) {
            if (tok == null || tok.isEmpty()) continue;
            if (tok.equalsIgnoreCase("UNKNOWN") || tok.equalsIgnoreCase("NONE")
                    || tok.equalsIgnoreCase("UNBOUND") || tok.equals("-1")) {
                continue;
            }
            String sk = tokenToSaveKey(tok);
            if (sk == null) return null;
            if (!mapped.contains(sk)) mapped.add(sk);
        }
        return List.copyOf(mapped);
    }

    /** Converts a single KeyCodes name (or GLFW code or key.keyboard.* id) to MC saveKey, null if unknown. */
    public static String tokenToSaveKey(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        if (s.startsWith("key.keyboard.") || s.startsWith("key.mouse.")) {
            if (s.endsWith("unknown")) return null;
            return s.toLowerCase(Locale.ROOT);
        }
        if (s.matches("-?\\d+")) {
            try { return glfwToSaveKey(Integer.parseInt(s)); }
            catch (NumberFormatException e) { return null; }
        }
        String u = s.toUpperCase(Locale.ROOT).replace('-', '_');
        if (u.startsWith("GLFW_KEY_")) u = u.substring(9);
        else if (u.startsWith("KEY_")) u = u.substring(4);
        switch (u) {
            case "LEFT_CONTROL": case "LEFT_CTRL": case "LCONTROL": case "LCTRL": case "CTRL": case "CONTROL": return "key.keyboard.left.control";
            case "RIGHT_CONTROL": case "RIGHT_CTRL": case "RCONTROL": case "RCTRL": return "key.keyboard.right.control";
            case "LEFT_SHIFT": case "LSHIFT": case "SHIFT": return "key.keyboard.left.shift";
            case "RIGHT_SHIFT": case "RSHIFT": return "key.keyboard.right.shift";
            case "LEFT_ALT": case "LALT": case "ALT": return "key.keyboard.left.alt";
            case "RIGHT_ALT": case "RALT": case "ALTGR": return "key.keyboard.right.alt";
            case "LEFT_SUPER": case "LEFT_WIN": case "LSUPER": case "SUPER": case "WIN": return "key.keyboard.left.win";
            case "RIGHT_SUPER": case "RIGHT_WIN": case "RSUPER": return "key.keyboard.right.win";
            case "SPACE": return "key.keyboard.space";
            case "APOSTROPHE": return "key.keyboard.apostrophe";
            case "COMMA": return "key.keyboard.comma";
            case "MINUS": return "key.keyboard.minus";
            case "PERIOD": return "key.keyboard.period";
            case "SLASH": return "key.keyboard.slash";
            case "SEMICOLON": return "key.keyboard.semicolon";
            case "EQUAL": case "EQUALS": return "key.keyboard.equal";
            case "LEFT_BRACKET": case "LBRACKET": return "key.keyboard.left.bracket";
            case "BACKSLASH": return "key.keyboard.backslash";
            case "RIGHT_BRACKET": case "RBRACKET": return "key.keyboard.right.bracket";
            case "GRAVE_ACCENT": case "GRAVE": return "key.keyboard.grave.accent";
            case "CAPS_LOCK": return "key.keyboard.caps.lock";
            case "SCROLL_LOCK": return "key.keyboard.scroll.lock";
            case "NUM_LOCK": return "key.keyboard.num.lock";
            case "PRINT_SCREEN": return "key.keyboard.print.screen";
            case "PAUSE": return "key.keyboard.pause";
            case "ESCAPE": case "ESC": return "key.keyboard.escape";
            case "ENTER": case "RETURN": return "key.keyboard.enter";
            case "TAB": return "key.keyboard.tab";
            case "BACKSPACE": return "key.keyboard.backspace";
            case "INSERT": return "key.keyboard.insert";
            case "DELETE": return "key.keyboard.delete";
            case "HOME": return "key.keyboard.home";
            case "END": return "key.keyboard.end";
            case "PAGE_UP": return "key.keyboard.page.up";
            case "PAGE_DOWN": return "key.keyboard.page.down";
            case "UP": return "key.keyboard.up";
            case "DOWN": return "key.keyboard.down";
            case "LEFT": return "key.keyboard.left";
            case "RIGHT": return "key.keyboard.right";
            case "BUTTON_1": case "MOUSE_LEFT": return "key.mouse.left";
            case "BUTTON_2": case "MOUSE_RIGHT": return "key.mouse.right";
            case "BUTTON_3": case "MOUSE_MIDDLE": return "key.mouse.middle";
            case "BUTTON_4": return "key.mouse.4";
            case "BUTTON_5": return "key.mouse.5";
            default: break;
        }
        if (u.matches("F([1-9]|1[0-9]|2[0-5])")) return "key.keyboard." + u.toLowerCase(Locale.ROOT);
        if (u.length() == 1 && ((u.charAt(0) >= 'A' && u.charAt(0) <= 'Z') || (u.charAt(0) >= '0' && u.charAt(0) <= '9'))) {
            return "key.keyboard." + u.toLowerCase(Locale.ROOT);
        }
        return null;
    }

    /** GLFW integer key code fallback (KeyCodes also accepts numeric strings). */
    public static String glfwToSaveKey(int code) {
        if (code >= 65 && code <= 90) return "key.keyboard." + Character.toLowerCase((char) code);
        if (code >= 48 && code <= 57) return "key.keyboard." + (char) code;
        if (code >= 290 && code <= 314) return "key.keyboard.f" + (code - 289);
        return switch (code) {
            case 32 -> "key.keyboard.space";
            case 39 -> "key.keyboard.apostrophe";
            case 44 -> "key.keyboard.comma";
            case 45 -> "key.keyboard.minus";
            case 46 -> "key.keyboard.period";
            case 47 -> "key.keyboard.slash";
            case 59 -> "key.keyboard.semicolon";
            case 61 -> "key.keyboard.equal";
            case 91 -> "key.keyboard.left.bracket";
            case 92 -> "key.keyboard.backslash";
            case 93 -> "key.keyboard.right.bracket";
            case 96 -> "key.keyboard.grave.accent";
            case 256 -> "key.keyboard.escape";
            case 257 -> "key.keyboard.enter";
            case 258 -> "key.keyboard.tab";
            case 259 -> "key.keyboard.backspace";
            case 260 -> "key.keyboard.insert";
            case 261 -> "key.keyboard.delete";
            case 262 -> "key.keyboard.right";
            case 263 -> "key.keyboard.left";
            case 264 -> "key.keyboard.down";
            case 265 -> "key.keyboard.up";
            case 266 -> "key.keyboard.page.up";
            case 267 -> "key.keyboard.page.down";
            case 268 -> "key.keyboard.home";
            case 269 -> "key.keyboard.end";
            case 280 -> "key.keyboard.caps.lock";
            case 281 -> "key.keyboard.scroll.lock";
            case 282 -> "key.keyboard.num.lock";
            case 283 -> "key.keyboard.print.screen";
            case 284 -> "key.keyboard.pause";
            case 340 -> "key.keyboard.left.shift";
            case 341 -> "key.keyboard.left.control";
            case 342 -> "key.keyboard.left.alt";
            case 343 -> "key.keyboard.left.win";
            case 344 -> "key.keyboard.right.shift";
            case 345 -> "key.keyboard.right.control";
            case 346 -> "key.keyboard.right.alt";
            case 347 -> "key.keyboard.right.win";
            default -> null;
        };
    }

    /** Readable fallback when IPN does not supply a translation for the hotkey id. */
    public static String prettyId(String id) {
        if (id == null || id.isBlank()) return "?";
        String[] parts = id.toLowerCase(Locale.ROOT).split("_+");
        List<String> words = new ArrayList<>();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            words.add(Character.toUpperCase(p.charAt(0)) + p.substring(1));
        }
        return words.isEmpty() ? "?" : String.join(" ", words);
    }
    /** Removes identical (hotkey, key signature) rows while keeping distinct combos and order. */
    public static List<IpnBinding> dedupeBindings(List<IpnBinding> in) {
        if (in == null || in.size() < 2) return in == null ? List.of() : in;
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<IpnBinding> out = new ArrayList<>();
        for (IpnBinding b : in) {
            if (b == null) continue;
            List<String> keys = new ArrayList<>(b.extras());
            keys.add(b.saveKey());
            java.util.Collections.sort(keys);
            String sig = b.hotkeyId() + "\u0000" + b.unbound() + "\u0000" + String.join("+", keys);
            if (seen.add(sig)) out.add(b);
        }
        return List.copyOf(out);
    }
}

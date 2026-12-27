package com.keybindoverview;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-mod colors for the keyboard view, plus the small amount of persistent mod config
 * (DPI-button toggle, colour-blind palette toggle, keybind -> mod grouping overrides).
 *
 * <p>Assignment = palette color by stable group index, cycling every 20 groups; user
 * overrides are stored per group key in {@code config/keybindoverview.json} and survive
 * restarts.
 *
 * <p>Config handling is deliberately forgiving: an unreadable file is backed up next to
 * the original (never silently discarded) and the reason is exposed through
 * {@link #lastLoadError()} so the UI can tell the player what happened.
 */
public final class KeybindColors {

    /** 20 visually distinct hues that stay readable on the dark keyboard background. */
    private static final int[] PALETTE = {
            0xFFFF5C5C, 0xFFFFA94D, 0xFFFFE066, 0xFF94D82D, 0xFF40C057,
            0xFF22B8CF, 0xFF339AF0, 0xFF5C7CFA, 0xFF9775FA, 0xFFDA77F2,
            0xFFF06595, 0xFFFF8787, 0xFFFFC078, 0xFFD8F5A2, 0xFF12B886,
            0xFF66D9E8, 0xFF74C0FC, 0xFF91A7FF, 0xFFE599F7, 0xFFFCC2D7
    };

    /**
     * Colour-blind safe variant (Okabe-Ito based, extended with lightness variants so 20
     * groups stay separable along the blue/yellow + lightness axes instead of red/green).
     */
    private static final int[] PALETTE_CB = {
            0xFFE69F00, 0xFF56B4E9, 0xFF009E73, 0xFFF0E442, 0xFF0072B2,
            0xFFD55E00, 0xFFCC79A7, 0xFFF5F5F5, 0xFF8B5A00, 0xFF1B6CA8,
            0xFF00614A, 0xFFB8A600, 0xFF00456B, 0xFF8F3D00, 0xFF8A4A6E,
            0xFF9A9A9A, 0xFFFFD166, 0xFFA8DDF5, 0xFF7FD1B9, 0xFFE8B4D0
    };

    private static final Logger LOGGER = LoggerFactory.getLogger("KeybindOverview");

    private static final Map<String, Integer> OVERRIDES = new HashMap<>();
    /** keybind translation key -> mod id, for bindings that cannot be attributed automatically. */
    private static final Map<String, String> GROUP_OVERRIDES = new HashMap<>();
    private static final Map<String, Integer> ASSIGNED_CACHE = new HashMap<>();
    /** Groups that had to reuse a palette colour (more groups than colours). */
    private static final java.util.Set<String> OVERFLOW = new java.util.HashSet<>();
    private static boolean dpiButton = false;
    private static boolean colorblind = false;
    /** 0 = animations off (and the conflict pulse with them), 1 = fast, 2 = normal. */
    private static int animMode = 2;
    private static Path file = null;
    /** Original document, kept so unknown/future fields are not wiped on save. */
    private static JsonObject document = null;
    private static String lastErrorCode = null;
    private static String lastErrorDetail = null;
    private static int[] activePalette = PALETTE;

    private KeybindColors() {}

    private static int[] palette0() {
        return colorblind ? PALETTE_CB : PALETTE;
    }

    private static int scaleColor(int argb, float f) {
        int r = Math.min(255, Math.max(0, Math.round(((argb >> 16) & 0xFF) * f)));
        int g = Math.min(255, Math.max(0, Math.round(((argb >> 8) & 0xFF) * f)));
        int b = Math.min(255, Math.max(0, Math.round((argb & 0xFF) * f)));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /**
     * Base palette, extended with lightness variants when there are more groups than colors,
     * so a 60-group pack does not end up with five identical reds.
     */
    private static int[] paletteFor(int groupCount) {
        int[] base = palette0();
        if (groupCount <= base.length) return base;
        int[] out = new int[groupCount];
        System.arraycopy(base, 0, out, 0, base.length);
        for (int i = base.length; i < out.length; i++) {
            int round = (i / base.length) % 3;
            // never 1.0 - that would duplicate the base colour exactly
            float f = round == 0 ? 0.58f : (round == 1 ? 0.76f : 0.9f);
            out[i] = scaleColor(base[i % base.length], f);
        }
        return out;
    }

    public static void load() {
        lastErrorCode = null;
        lastErrorDetail = null;
        document = null;
        try {
            Path f = FabricLoader.getInstance().getConfigDir().resolve("keybindoverview.json");
            file = f;
            OVERRIDES.clear();
            GROUP_OVERRIDES.clear();
            ASSIGNED_CACHE.clear();
            if (!Files.isRegularFile(f)) return;

            JsonObject root;
            try {
                root = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
            } catch (Throwable parseError) {
                // Never destroy a broken config: keep a timestamped copy so the player can fix it.
                backup(f);
                lastErrorCode = "parse";
                lastErrorDetail = parseError.getClass().getSimpleName();
                LOGGER.warn("KeybindOverview config is unreadable; backed up", parseError);
                return;
            }
            document = root;

            dpiButton = readBoolean(root, "dpiButton");
            colorblind = readBoolean(root, "colorblind");
            if (root.has("animMode") && root.get("animMode").isJsonPrimitive()) {
                try {
                    animMode = Math.max(0, Math.min(2, root.get("animMode").getAsInt()));
                } catch (Throwable ignored) {
                    animMode = 2;
                }
            }

            JsonElement colorsEl = root.get("colorOverrides");
            if (colorsEl != null && colorsEl.isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : colorsEl.getAsJsonObject().entrySet()) {
                    if (!e.getValue().isJsonPrimitive() || !e.getValue().getAsJsonPrimitive().isString()) {
                        // Keep every valid entry; only note that something was wrong.
                        lastErrorCode = "type";
                        lastErrorDetail = "colorOverrides." + e.getKey();
                        LOGGER.warn("Ignoring non-string color override for group '{}'", e.getKey());
                        continue;
                    }
                    Integer parsed = parseHexColor(e.getValue().getAsString());
                    if (parsed == null) {
                        lastErrorCode = "type";
                        lastErrorDetail = "colorOverrides." + e.getKey();
                        LOGGER.warn("Ignoring invalid color override '{}' for group '{}'",
                                e.getValue().getAsString(), e.getKey());
                        continue;
                    }
                    OVERRIDES.put(e.getKey(), parsed);
                }
            } else if (colorsEl != null) {
                lastErrorCode = "type";
                lastErrorDetail = "colorOverrides";
            }

            JsonElement groupsEl = root.get("groupOverrides");
            if (groupsEl != null && groupsEl.isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : groupsEl.getAsJsonObject().entrySet()) {
                    if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isString()) {
                        String modId = e.getValue().getAsString().trim();
                        if (!modId.isEmpty()) GROUP_OVERRIDES.put(e.getKey(), modId);
                    }
                }
            } else if (groupsEl != null) {
                lastErrorCode = "type";
                lastErrorDetail = "groupOverrides";
            }

            if (lastErrorCode != null) backup(f);
        } catch (Throwable t) {
            lastErrorCode = "io";
            lastErrorDetail = t.getClass().getSimpleName();
            LOGGER.warn("KeybindOverview config load failed", t);
        }
        activePalette = palette0();
    }

    /** Timestamped backup so a second failure does not overwrite the first one. */
    private static void backup(Path f) {
        try {
            String ts = java.time.LocalDateTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            Path target = f.resolveSibling(f.getFileName() + ".bad-" + ts);
            Files.copy(f, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // best effort
        }
    }

    private static boolean readBoolean(JsonObject root, String key) {
        return root.has(key) && root.get(key).isJsonPrimitive() && root.get(key).getAsBoolean();
    }

    /** Accepts #rrggbb / 0xrrggbb / rrggbb / rgb; returns null when unparseable. */
    private static Integer parseHexColor(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.startsWith("#")) s = s.substring(1);
        else if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2);
        if (!s.matches("(?i)[0-9a-f]{6}") && !s.matches("(?i)[0-9a-f]{3}")) return null;
        if (s.length() == 3) {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 3; i++) sb.append(s.charAt(i)).append(s.charAt(i));
            s = sb.toString();
        }
        try {
            return Integer.parseUnsignedInt(s, 16) & 0x00FFFFFF;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** @return null when the config loaded fine, otherwise a stable error code. */
    public static String lastErrorCode() {
        return lastErrorCode;
    }

    /** @return a short technical detail (never a full path), or null. */
    public static String lastErrorDetail() {
        return lastErrorDetail;
    }

    public static void save() {
        try {
            if (file == null) file = FabricLoader.getInstance().getConfigDir().resolve("keybindoverview.json");
            JsonObject root = document != null ? document.deepCopy() : new JsonObject();

            JsonObject overrides = new JsonObject();
            for (Map.Entry<String, Integer> e : OVERRIDES.entrySet()) {
                // Always 6 digits: Integer.toHexString() drops leading zeros, which used to
                // turn 0000ff into "ff" and made the override fail validation on next load.
                overrides.addProperty(e.getKey(), String.format("%06x", e.getValue() & 0x00FFFFFF));
            }
            JsonObject groupOverrides = new JsonObject();
            for (Map.Entry<String, String> e : GROUP_OVERRIDES.entrySet()) {
                groupOverrides.addProperty(e.getKey(), e.getValue());
            }

            root.addProperty("schemaVersion", 2);
            root.addProperty("dpiButton", dpiButton);
            root.addProperty("colorblind", colorblind);
            root.addProperty("animMode", animMode);
            root.add("colorOverrides", overrides);
            root.add("groupOverrides", groupOverrides);
            document = root;

            Files.createDirectories(file.getParent());
            // Atomic write: a crash mid-save must not leave a truncated config behind.
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, root.toString());
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to save KeybindOverview config", e);
        }
    }

    /**
     * Computes collision-free default colors for the active group list (up to palette
     * length groups), respecting user overrides. Coprime probe step (7) guarantees full
     * coverage; beyond the palette size colors repeat, which is expected.
     */
    public static void assignGroupColors(List<String> groupKeys) {
        int[] palette = paletteFor(groupKeys.size());
        activePalette = palette;
        ASSIGNED_CACHE.clear();
        OVERFLOW.clear();
        int baseLength = palette0().length;
        boolean[] used = new boolean[palette.length];
        for (int i = 0; i < palette.length; i++) {
            for (String gk : groupKeys) {
                Integer o = OVERRIDES.get(gk);
                if (o != null && (0xFF000000 | o) == palette[i]) {
                    used[i] = true; // an override must not collide with an assigned color
                    break;
                }
            }
        }
        for (String gk : groupKeys) {
            Integer o = OVERRIDES.get(gk);
            if (o != null) {
                ASSIGNED_CACHE.put(gk, 0xFF000000 | o);
                continue;
            }
            int h = gk == null ? 0 : gk.hashCode();
            h ^= (h >>> 16);
            h *= 0x7feb352d;
            h ^= (h >>> 15);
            int idx = Math.floorMod(h, palette.length);
            int chosen = idx;
            for (int step = 0; step < palette.length; step++) {
                int candidate = (idx + step * 7) % palette.length;
                if (!used[candidate]) {
                    chosen = candidate;
                    break;
                }
            }
            used[chosen] = true;
            ASSIGNED_CACHE.put(gk, palette[chosen]);
            if (chosen >= baseLength) OVERFLOW.add(gk);
        }
    }

    /** Color of a group: user override wins, otherwise assigned distinct palette color. */
    public static int colorFor(String groupKey, int groupIndex) {
        int[] palette = activePalette;
        Integer o = OVERRIDES.get(groupKey);
        if (o != null) return 0xFF000000 | o;
        Integer cached = ASSIGNED_CACHE.get(groupKey);
        if (cached != null) return cached;
        if (groupKey != null) {
            int h = groupKey.hashCode();
            h ^= (h >>> 16);
            h *= 0x7feb352d;
            h ^= (h >>> 15);
            return palette[Math.floorMod(h, palette.length)];
        }
        return defaultColor(groupIndex);
    }

    public static int defaultColor(int groupIndex) {
        int[] palette = activePalette;
        return palette[Math.floorMod(groupIndex, palette.length)];
    }

    /** True when the group reuses a palette colour because there were more groups than colours. */
    public static boolean isOverflow(String groupKey) {
        return OVERFLOW.contains(groupKey);
    }

    public static boolean isOverride(String groupKey) {
        return OVERRIDES.containsKey(groupKey);
    }

    public static boolean isDpiButton() {
        return dpiButton;
    }

    public static void setDpiButton(boolean v) {
        dpiButton = v;
        save();
    }

    public static int animMode() {
        return animMode;
    }

    public static void setAnimMode(int mode) {
        animMode = Math.max(0, Math.min(2, mode));
        save();
    }

    /** The conflict pulse is an animation, so it follows the animation switch. */
    public static boolean pulseEnabled() {
        return animMode != 0;
    }

    public static boolean isColorblind() {
        return colorblind;
    }

    public static void setColorblind(boolean v) {
        colorblind = v;
        ASSIGNED_CACHE.clear();
        activePalette = palette0();
        save();
    }

    /** @return the raw override value for the group, or null when it uses the palette default. */
    public static Integer overrideValue(String groupKey) {
        Integer o = OVERRIDES.get(groupKey);
        return o == null ? null : (0xFF000000 | o);
    }

    public static void setOverride(String groupKey, int argb) {
        OVERRIDES.put(groupKey, argb & 0x00FFFFFF);
        ASSIGNED_CACHE.remove(groupKey);
        save();
    }

    public static void reset(String groupKey) {
        OVERRIDES.remove(groupKey);
        ASSIGNED_CACHE.remove(groupKey);
        save();
    }

    public static int[] palette() {
        return palette0().clone();
    }

    // ------------------------------------------------------------------ grouping overrides

    /** @return mod id forced for this keybind translation key, or null. */
    public static String groupOverride(String keybindName) {
        return GROUP_OVERRIDES.get(keybindName);
    }

    public static void setGroupOverride(String keybindName, String modId) {
        if (modId == null || modId.isBlank()) GROUP_OVERRIDES.remove(keybindName);
        else GROUP_OVERRIDES.put(keybindName, modId.trim());
        save();
    }
}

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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
 * {@link #lastErrorCode()} so the UI can tell the player what happened.
 */
public final class KeybindColors {

    /**
     * 20 hues, one per colour family plus earth/neutral tones. The previous set carried four
     * yellows and three cyans, which were indistinguishable once more than a dozen groups
     * were on screen.
     */
    private static final int[] PALETTE = {
            0xFFE5484D, 0xFFF76B15, 0xFFFFB224, 0xFFC9C227, 0xFF8BC34A,
            0xFF2FBF71, 0xFF12A594, 0xFF22B8CF, 0xFF339AF0, 0xFF4C6EF5,
            0xFF7048E8, 0xFFAE3EC9, 0xFFA61E4D, 0xFFFFA8C5, 0xFFC2855A,
            0xFFE0A96D, 0xFF7A5C3E, 0xFF8A8F98, 0xFFB8BCC4, 0xFF5F6B7A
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
    private static final Map<String, Integer> SLOT_CACHE = new HashMap<>();
    private static int[] SLOT_PALETTE = null;
    /** Groups that had to reuse a palette colour (more groups than colours). */
    private static final java.util.Set<String> OVERFLOW = new java.util.HashSet<>();
    private static boolean dpiButton = false;
    private static boolean colorblind = false;
    /** True when current disk config failed to parse; save() then salvages instead of wiping. */
    private static boolean configLoadFailed = false;
    private static boolean fileExistedOnLoad = false;
    private static Path loadedFile = null;
    /** Persisted suppression of the synthesized empty default catalog after user archive. */
    private static boolean suppressedDefaultCatalog = false;
    /** 0 = animations off (and the conflict pulse with them), 1 = fast, 2 = normal. */
    private static Path file = null;
    /** Original document, kept so unknown/future fields are not wiped on save. */
    private static JsonObject document = null;
    private static final ConfigErrorState ERROR_STATE = new ConfigErrorState();
    private static volatile Runnable saveSuccessCallback = null;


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
    /** Lightness variants, used only when the base palette is exhausted for a group. */
    private static int[] extendedPalette(int[] base) {
        int[] out = new int[base.length * 3];
        int n = 0;
        for (float f : new float[]{0.58f, 0.76f, 0.9f}) {
            for (int b : base) {
                int c = scaleColor(b, f);
                boolean dup = false;
                for (int i = 0; i < n; i++) {
                    if (out[i] == c) {
                        dup = true;
                        break;
                    }
                }
                if (!dup) out[n++] = c;
            }
        }
        int[] trimmed = new int[n];
        System.arraycopy(out, 0, trimmed, 0, n);
        return trimmed;
    }

    private static int stableHash(String groupKey) {
        int h = groupKey == null ? 0 : groupKey.hashCode();
        h ^= (h >>> 16);
        h *= 0x7feb352d;
        h ^= (h >>> 15);
        return h;
    }

    private static boolean sessionBackupDone = false;

    public static void load() {
        load(FabricLoader.getInstance().getConfigDir().resolve("keybindoverview.json"));
    }

    public static void load(Path targetFile) {
        ERROR_STATE.clearCurrent();
        document = null;
        configLoadFailed = false;
        try {
            Path f = targetFile;
            file = f;
            loadedFile = f;
            fileExistedOnLoad = Files.isRegularFile(f);
            if (!fileExistedOnLoad) {
                OVERRIDES.clear(); GROUP_OVERRIDES.clear();
                dpiButton = false; colorblind = false; suppressedDefaultCatalog = false;
                return;
            }
            String raw = JsonFileLimits.readJsonWithLimit(f, JsonFileLimits.DEFAULT_MAX_BYTES);
            KeybindConfigParser.Parsed parsed = KeybindConfigParser.parse(raw);
            if (parsed.parseFailed()) {
                configLoadFailed = true;
                Boolean sd0 = KeybindConfigParser.salvageBooleanFromFile(f, "suppressedDefaultCatalog");
                if (sd0 != null) suppressedDefaultCatalog = sd0;
                backup(f);
                sessionBackupDone = true;
                ERROR_STATE.record("parse", "Malformed JSON in " + file.getFileName(), System.currentTimeMillis());
                document = parsed.document() != null ? parsed.document().deepCopy() : new JsonObject();
                OVERRIDES.clear();
                GROUP_OVERRIDES.clear();
                if (parsed.colorOverridesOk()) OVERRIDES.putAll(parsed.colorOverrides());
                if (parsed.groupOverridesOk()) GROUP_OVERRIDES.putAll(parsed.groupOverrides());
                if (parsed.colorblindPresent()) colorblind = parsed.colorblind();
                if (parsed.dpiButtonPresent()) dpiButton = parsed.dpiButton();
                JsonObject salvSc = KeybindConfigParser.salvageTopLevelScalarsFromFile(f);
                if (!parsed.dpiButtonPresent()) { Boolean d = KeybindConfigParser.topBool(salvSc, "dpiButton"); if (d != null) dpiButton = d; }
                if (!parsed.colorblindPresent()) { Boolean c = KeybindConfigParser.topBool(salvSc, "colorblind"); if (c != null) colorblind = c; }
                if (OVERRIDES.isEmpty()) OVERRIDES.putAll(KeybindConfigParser.salvageColorsFromFile(f));
                if (GROUP_OVERRIDES.isEmpty()) GROUP_OVERRIDES.putAll(KeybindConfigParser.salvageGroupsFromFile(f));
                LOGGER.warn("Keybind config malformed; salvaged {} color and {} group overrides", OVERRIDES.size(), GROUP_OVERRIDES.size());
                activePalette = palette0();
                return;
            }
            document = parsed.document();
            if (document.has("suppressedDefaultCatalog")) {
                try { suppressedDefaultCatalog = document.get("suppressedDefaultCatalog").getAsBoolean(); } catch (Throwable ignored) { }
            }
            if (parsed.dpiButtonPresent()) dpiButton = parsed.dpiButton();
            if (parsed.colorblindPresent()) colorblind = parsed.colorblind();
            if (parsed.colorOverridesOk()) {
                OVERRIDES.clear();
                OVERRIDES.putAll(parsed.colorOverrides());
            }
            if (parsed.groupOverridesOk()) {
                GROUP_OVERRIDES.clear();
                GROUP_OVERRIDES.putAll(parsed.groupOverrides());
            }
            if (!parsed.badFields().isEmpty()) {
                ERROR_STATE.record("type", parsed.badFields().get(0), System.currentTimeMillis());
                for (String bad : parsed.badFields()) LOGGER.warn("Ignoring malformed config field '{}'", bad);
                backup(f);
            }
            ASSIGNED_CACHE.clear();
        } catch (Throwable t) {
            configLoadFailed = true;
            ERROR_STATE.record("io", t.getClass().getSimpleName(), System.currentTimeMillis());
            if (file != null) {
                backup(file);
                sessionBackupDone = true;
                Boolean sdb = KeybindConfigParser.salvageBooleanFromFile(file, "suppressedDefaultCatalog");
                if (sdb != null) suppressedDefaultCatalog = sdb;
                JsonObject salv = KeybindConfigParser.salvageTopLevelScalarsFromFile(file);
            Boolean sdDpi = KeybindConfigParser.topBool(salv, "dpiButton");
            Boolean sdCb = KeybindConfigParser.topBool(salv, "colorblind");
            if (sdDpi != null) dpiButton = sdDpi;
            if (sdCb != null) colorblind = sdCb;
            OVERRIDES.clear();
            OVERRIDES.putAll(KeybindConfigParser.salvageColorsFromFile(file));
                GROUP_OVERRIDES.clear();
            GROUP_OVERRIDES.putAll(KeybindConfigParser.salvageGroupsFromFile(file));
            }
            LOGGER.warn("KeybindOverview config load failed ({})", t.getClass().getSimpleName());
        }
        activePalette = palette0();
    }
    /** Timestamped backup so a second failure does not overwrite the first one. */
    private static void backup(Path f) { KeybindConfigParser.backupConfigBytes(f); }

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
        return ERROR_STATE.codeAt(System.currentTimeMillis(), ConfigErrorState.DEFAULT_TTL_MS);
    }

    public static long lastErrorSavedAtMs() { return ERROR_STATE.lastSavedAtMs(); }

    /** @return a short technical detail (never a full path), or null. */
    public static String lastErrorDetail() { return ERROR_STATE.detail(); }

    /** Called after every successful config write: clears error state and notifies open screens. */
    public static void markSavedSuccess() {
        ERROR_STATE.markSaved(System.currentTimeMillis());
        Runnable cb = saveSuccessCallback;
        if (cb != null) { try { cb.run(); } catch (Throwable ignored) { } }
    }

    public static void setSaveSuccessCallback(Runnable callback) { saveSuccessCallback = callback; }
    /**
     * Resets all in-memory config fields if the backing config file existed on load/last save
     * and was subsequently deleted externally while the game remained open.
     */
    private static boolean resetIfExternallyDeleted() {
        if (file == null || !java.util.Objects.equals(file, loadedFile)) return false;
        if (!KeybindConfigParser.isExternalReset(fileExistedOnLoad, Files.exists(file))) return false;
        OVERRIDES.clear();
        GROUP_OVERRIDES.clear();
        ASSIGNED_CACHE.clear();
        SLOT_CACHE.clear();
        SLOT_PALETTE = null;
        OVERFLOW.clear();
        dpiButton = false;
        colorblind = false;
        suppressedDefaultCatalog = false;
        activePalette = palette0();
        document = null;
        configLoadFailed = false;
        sessionBackupDone = false;
        fileExistedOnLoad = false;
        ERROR_STATE.clearCurrent();
        return true;
    }

    public static void save() {
        if (file == null) return;
        resetIfExternallyDeleted();
        loadedFile = file;
        if (configLoadFailed && !sessionBackupDone && Files.isRegularFile(file)) {
            backup(file);
            sessionBackupDone = true;
        }
        String json = KeybindConfigParser.buildConfigJson(document, dpiButton, colorblind,
                suppressedDefaultCatalog, OVERRIDES, GROUP_OVERRIDES, configLoadFailed, file);
        if (json == null) {
            LOGGER.warn("Refusing to overwrite keybindoverview.json: unrecoverable override blocks; original kept with .bad backup");
            return;
        }
        try {
            JsonFileLimits.writeStringAtomically(file, json);

            document = JsonParser.parseString(json).getAsJsonObject();
            configLoadFailed = false;
            fileExistedOnLoad = true;
            sessionBackupDone = false;
            markSavedSuccess();
        } catch (Exception e) {
            LOGGER.warn("Failed to save KeybindOverview config ({})", e.getClass().getSimpleName());
        }
    }

    public static boolean isDefaultCatalogSuppressed() { return suppressedDefaultCatalog; }

    public static void setDefaultCatalogSuppressed(boolean value) {
        boolean reset = resetIfExternallyDeleted();
        if (!reset && suppressedDefaultCatalog == value && (file == null || Files.isRegularFile(file))) return;
        suppressedDefaultCatalog = value;
        save();
    }
    /**
     * Computes collision-free default colors for the active group list (up to palette
     * length groups), respecting user overrides. Coprime probe step (7) guarantees full
     * coverage; beyond the palette size colors repeat, which is expected.
     */
    /**
     * Assigns colours from the fixed base palette by a hash of the group key, resolving
     * collisions in sorted key order.
     *
     * <p>The previous version sized the palette by the number of groups, so installing or
     * removing one mod shifted every colour. Now a group keeps its colour as long as its
     * preferred slot is free; only a group whose slot is taken by a lexicographically smaller
     * key (or by a user override) can change.
     */
            public static synchronized void assignGroupColors(List<String> groupKeys) {
        int[] pal = palette0();
        if (SLOT_PALETTE != pal) { SLOT_CACHE.clear(); ASSIGNED_CACHE.clear(); OVERFLOW.clear(); SLOT_PALETTE = pal; }
        activePalette = pal;
        if (groupKeys != null) assignStickyRgbPure(activePalette, ASSIGNED_CACHE, groupKeys, OVERFLOW);
    }

    /** Reset session-pinned group color slots (new session / isolated session reset). */
    public static synchronized void resetStickyGroupColors() {
        SLOT_CACHE.clear();
        ASSIGNED_CACHE.clear();
        OVERFLOW.clear();
    }

    /** Pure session-sticky slot assignment: existing keys never move; new keys probe hash+7*k free slots. */
    public static void assignStickySlotsPure(int[] palette, Map<String, Integer> assignedSlots,
                                             java.util.Collection<String> groupKeys, Set<String> overflowOut) {
        if (palette == null || palette.length == 0 || assignedSlots == null) return;
        boolean[] usedBase = new boolean[palette.length];
        Set<Integer> usedDerived = new HashSet<>();
        for (Integer s : assignedSlots.values()) {
            if (s == null) continue;
            if (s < palette.length) usedBase[s] = true; else usedDerived.add(s);
        }
        java.util.TreeSet<String> fresh = new java.util.TreeSet<>();
        if (groupKeys != null) for (String k : groupKeys) if (k != null && !k.isEmpty() && !assignedSlots.containsKey(k)) fresh.add(k);
        for (String key : fresh) {
            int start = Math.floorMod(stableHash(key), palette.length);
            int slot = -1;
            for (int i = 0; i < palette.length; i++) { int cand = (start + i * 7) % palette.length; if (!usedBase[cand]) { slot = cand; usedBase[cand] = true; break; } }
            if (slot < 0) {
                outer:
                for (int cycle = 1; cycle <= 256; cycle++) {
                    for (int i = 0; i < palette.length; i++) {
                        int cand = cycle * palette.length + (start + i * 7) % palette.length;
                        if (!usedDerived.contains(cand)) { slot = cand; usedDerived.add(cand); break outer; }
                    }
                }
            }
            if (slot < 0) slot = start;
            assignedSlots.put(key, slot);
        }
    }

    /** Strict append-only final RGB cache: once assigned, an RGB never changes for the session. */
    public static void assignStickyRgbPure(int[] palette, Map<String, Integer> assignedRgb,
                                           java.util.Collection<String> groupKeys, Set<String> overflowOut) {
        if (palette == null || palette.length == 0 || assignedRgb == null) return;
        Set<Integer> usedRgb = new HashSet<>();
        for (Integer v : assignedRgb.values()) if (v != null) usedRgb.add(v & 0x00FFFFFF);
        boolean[] usedBase = new boolean[palette.length];
        for (Integer v : assignedRgb.values()) {
            if (v == null) continue;
            for (int i = 0; i < palette.length; i++) if ((palette[i] & 0x00FFFFFF) == (v & 0x00FFFFFF)) usedBase[i] = true;
        }
        java.util.TreeSet<String> fresh = new java.util.TreeSet<>();
        if (groupKeys != null) for (String k : groupKeys) if (k != null && !k.isEmpty() && !assignedRgb.containsKey(k)) fresh.add(k);
        for (String key : fresh) {
            int start = Math.floorMod(stableHash(key), palette.length);
            int chosen = -1;
            for (int i = 0; i < palette.length; i++) {
                int cand = (start + i * 7) % palette.length;
                if (!usedBase[cand]) { usedBase[cand] = true; chosen = palette[cand] & 0x00FFFFFF; break; }
            }
            if (chosen < 0) {
                outer:
                for (int cycle = 1; cycle < 10000; cycle++) {
                    for (int i = 0; i < palette.length; i++) {
                        int rgb = slotColor(palette, cycle * palette.length + (start + i * 7) % palette.length) & 0x00FFFFFF;
                        if (!usedRgb.contains(rgb)) { chosen = rgb; break outer; }
                    }
                }
                if (chosen < 0) {
                    chosen = (start * 0x9E3779 + assignedRgb.size() * 0x85EBCA) & 0x00FFFFFF;
                    while (usedRgb.contains(chosen)) chosen = (chosen + 0x1F) & 0x00FFFFFF;
                }
            }
            usedRgb.add(chosen);
            assignedRgb.put(key, 0xFF000000 | chosen);
        }
    }

    /** Base palette color for slot &lt; palette.length, otherwise a distinct derived shade. */
    public static int slotColor(int[] palette, int slot) {
        if (palette == null || palette.length == 0) return 0xFFFFFFFF;
        int base = palette[Math.floorMod(slot, palette.length)];
        if (slot < palette.length) return base;
        return 0xFF000000 | derivedRgb(palette, slot);
    }

    private static float hueOfRgb(int rgb) {
        return java.awt.Color.RGBtoHSB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, null)[0];
    }
    private static float hueDist(float a, float b) {
        float d = Math.abs(a - b) % 1f;
        return Math.min(d, 1f - d);
    }
    /** Golden-angle derived hues with >=20 deg separation from base palette and prior derived slots. */
    private static int derivedRgb(int[] palette, int slot) {
        int n = slot - palette.length;
        if (n < 0) return palette[Math.floorMod(slot, palette.length)] & 0x00FFFFFF;
        float[] chosen = new float[n + 1];
        for (int k = 0; k <= n; k++) {
            float h = (float) ((k * 0.61803398875 + 0.37) % 1.0);
            for (int guard = 0; guard < 256; guard++) {
                boolean ok = true;
                for (int pc : palette) if (hueDist(h, hueOfRgb(pc)) < 0.056f) { ok = false; break; }
                if (ok) for (int j = 0; j < k; j++) if (hueDist(h, chosen[j]) < 0.056f) { ok = false; break; }
                if (ok) break;
                h = (h + 0.38196601125f) % 1f;
            }
            chosen[k] = h;
        }
        return java.awt.Color.HSBtoRGB(chosen[n], 0.62f, 0.88f) & 0x00FFFFFF;
    }
    /** Pure order-independent group color assignment: sorted stable keys + stride-7 probing of free slots. */
    public static Map<String, Integer> assignColorsPure(int[] palette, java.util.Collection<String> groupKeys) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        if (palette == null || palette.length == 0 || groupKeys == null || groupKeys.isEmpty()) return Map.copyOf(out);
        Map<String, Integer> slots = new HashMap<>();
        Set<String> overflow = new HashSet<>();
        assignStickySlotsPure(palette, slots, groupKeys, overflow);
        for (Map.Entry<String, Integer> e : slots.entrySet()) out.put(e.getKey(), slotColor(palette, e.getValue()));
        return Map.copyOf(out);
    }

    /** Pure, order-independent palette slot derived solely from the group key. */
    public static int pureGroupColor(int[] palette, String groupKey) {
        return palette[Math.floorMod(stableHash(groupKey), palette.length)];
    }

    /** Color of a group: user override wins, otherwise session-pinned slot in the active palette. */
    public static int colorFor(String groupKey, int groupIndex) {
        Integer o = groupKey == null ? null : OVERRIDES.get(groupKey);
        if (o != null) return 0xFF000000 | o;
        if (groupKey != null) {
            int[] pal = palette0();
            if (SLOT_PALETTE != pal) { SLOT_CACHE.clear(); ASSIGNED_CACHE.clear(); OVERFLOW.clear(); SLOT_PALETTE = pal; activePalette = pal; }
            Integer rgb = ASSIGNED_CACHE.get(groupKey);
            if (rgb == null) {
                synchronized (KeybindColors.class) {
                    rgb = ASSIGNED_CACHE.get(groupKey);
                    if (rgb == null) { assignStickyRgbPure(activePalette, ASSIGNED_CACHE, List.of(groupKey), OVERFLOW); rgb = ASSIGNED_CACHE.get(groupKey); }
                }
            }
            return rgb != null ? rgb : (0xFF000000 | (pureGroupColor(activePalette, groupKey) & 0x00FFFFFF));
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
        resetIfExternallyDeleted();
        dpiButton = v;
        save();
    }

    public static boolean isColorblind() {
        return colorblind;
    }

    public static void setColorblind(boolean v) {
        resetIfExternallyDeleted();
        colorblind = v;
        ASSIGNED_CACHE.clear();
        SLOT_CACHE.clear();
        SLOT_PALETTE = null;
        activePalette = palette0();
        save();
    }

    /** @return the raw override value for the group, or null when it uses the palette default. */
    public static Integer overrideValue(String groupKey) {
        Integer o = OVERRIDES.get(groupKey);
        return o == null ? null : (0xFF000000 | o);
    }

    public static void setOverride(String groupKey, int argb) {
        resetIfExternallyDeleted();
        OVERRIDES.put(groupKey, argb & 0x00FFFFFF);
        ASSIGNED_CACHE.remove(groupKey);
        save();
    }

    public static void reset(String groupKey) {
        resetIfExternallyDeleted();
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

    /** Removes overrides whose key is not in {@code validKeys}; returns how many were dropped. */
    public static int pruneGroupOverrides(java.util.Set<String> validKeys) {
        int before = GROUP_OVERRIDES.size();
        GROUP_OVERRIDES.keySet().removeIf(k -> !validKeys.contains(k));
        int dropped = before - GROUP_OVERRIDES.size();
        if (dropped > 0) save();
        return dropped;
    }

    public static void setGroupOverride(String keybindName, String modId) {
        resetIfExternallyDeleted();
        if (modId == null || modId.isBlank()) GROUP_OVERRIDES.remove(keybindName);
        else GROUP_OVERRIDES.put(keybindName, modId.trim());
        save();
    }
}

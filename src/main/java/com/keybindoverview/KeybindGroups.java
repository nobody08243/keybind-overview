package com.keybindoverview;

import com.keybindoverview.mixin.KeyMappingAllAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.class_1074;
import net.minecraft.class_2561;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_3675;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Collects every keybinding in the game from three sources into one unified model:
 *
 * <ul>
 *   <li>the vanilla KeyMapping registry ({@code KeyMapping.ALL}) - vanilla + mods that
 *       register vanilla keybinds (Xaero, ...);</li>
 *   <li>malilib hotkeys (MiniHUD / Tweakeroo / Litematica / ... via {@link MalilibCompat},
 *       which do not live in the vanilla registry and may be multi-key combos);</li>
 *   <li>the Command Keys config adapter ({@link CommandKeysAdapter}, key+limitKey combos).</li>
 * </ul>
 *
 * <p>Groups are ordered: Minecraft ("原版") first, then mods alphabetically, then the
 * Command Keys adapter group last. Display names are the mods' original metadata names,
 * never translated.
 */
public final class KeybindGroups {

    /**
     * How badly a binding collides with another one.
     *
     * <ul>
     *   <li>{@code HARD} - two different mods want the exact same key, or a vanilla binding
     *       shares its key with a combo (vanilla {@code KeyMapping.matches} ignores
     *       modifiers, so plain {@code K} really does fire while {@code Ctrl+K} is pressed).</li>
     *   <li>{@code POTENTIAL} - two non-vanilla combos share a non-modifier key but differ in
     *       modifiers; whether they fire together depends on the owning mod's matcher.</li>
     *   <li>{@code SOFT} - duplicates inside a single mod's own group (usually intentional).</li>
     * </ul>
     */
    public enum ConflictLevel { NONE, SOFT, POTENTIAL, HARD }

    /** Keys whose press state is a modifier (used for combos and capture handling). */
    private static final Set<String> MODIFIER_SAVE_KEYS = Set.of(
            "key.keyboard.left.control", "key.keyboard.right.control",
            "key.keyboard.left.shift", "key.keyboard.right.shift",
            "key.keyboard.left.alt", "key.keyboard.right.alt",
            "key.keyboard.left.win", "key.keyboard.right.win");

    /** Mods that keep (some of) their keybinds outside the vanilla registry and malilib. */
    private static final List<String> INTERNAL_KEY_MODS = List.of(
            "roughlyenoughitems", "inventoryprofilesnext", "wthit", "jade");

    /**
     * @param display    entry display name (translated bind name / macro label)
     * @param rawName    untranslated identifier (translation key / config name) - searchable
     * @param id         stable identifier used by snapshots and profiles
     * @param keyText    bound-key display text ("F4" or "Z + C")
     * @param saveKey    primary underlying key name ("key.keyboard.f4")
     * @param extraKeys  additional combo keys (empty for single-key bindings)
     * @param unbound    no key bound
     * @param conflict   how badly this entry collides with others
     * @param conflictCount how many entries share the exact same key signature
     * @param isDefault  true/false for vanilla-system binds, null when unknown (malilib)
     * @param source     live vanilla KeyMapping (null for malilib / adapter entries)
     * @param liveHotkey live malilib hotkey object (null otherwise); enables in-game rebind
     * @param weakName   generic marker that only matches when nothing stronger did
     */
    public record BindEntry(String display, String rawName, String id, String keyText, String saveKey,
                            List<String> extraKeys, boolean unbound, ConflictLevel conflict,
                            int conflictCount, Boolean isDefault,
                            class_304 source, Object liveHotkey, String weakName) {

        /** Red-level conflict: something else really does fire on the same key press. */
        public boolean hasConflict() {
            return conflict == ConflictLevel.HARD;
        }

        public boolean hasAnyConflict() {
            return conflict != ConflictLevel.NONE;
        }

        public boolean canRebind() {
            return source != null || liveHotkey != null;
        }

        /** Primary key plus combo keys, in binding order. */
        public List<String> keySet() {
            if (saveKey == null || saveKey.isBlank()) return List.of();
            if (extraKeys == null || extraKeys.isEmpty()) return List.of(saveKey);
            List<String> all = new ArrayList<>(1 + extraKeys.size());
            all.add(saveKey);
            all.addAll(extraKeys);
            return all;
        }
    }

    /** @param adapter true for the Command Keys group (always shown last). */
    public record Group(String groupKey, String displayName, List<BindEntry> entries, boolean adapter) {}

    private KeybindGroups() {}

    /** Model cache: collecting walks every keybind and every malilib category, which is far
     *  too expensive to redo on every resize or filter change. */
    private static volatile List<Group> cache;
    private static volatile Map<String, ModContainer> containerCache;

    /** Call after anything that can change bindings (rebind, undo, import, profile load). */
    public static void invalidate() {
        cache = null;
    }

    public static boolean isModifierKey(String saveKey) {
        return saveKey != null && MODIFIER_SAVE_KEYS.contains(saveKey);
    }

    public static Map<String, ModContainer> modContainersById() {
        Map<String, ModContainer> local = containerCache;
        if (local != null) return local;
        Map<String, ModContainer> byId = new HashMap<>();
        Collection<ModContainer> containers = FabricLoader.getInstance().getAllMods();
        for (ModContainer c : containers) {
            byId.put(c.getMetadata().getId(), c);
        }
        containerCache = byId;
        return byId;
    }

    /** Display names of loaded mods whose internal keybinds cannot be listed here. */
    /** Number of distinct key signatures that are in a hard conflict (a pair counts once). */
    public static int countHardConflictSignatures(List<Group> groups) {
        Set<String> sigs = new HashSet<>();
        for (Group g : groups) {
            for (BindEntry e : g.entries()) {
                if (e.conflict() == ConflictLevel.HARD) {
                    sigs.add(comboSignature(e.saveKey(), e.extraKeys()));
                }
            }
        }
        return sigs.size();
    }

    public static List<String> loadedInternalKeyMods(Map<String, ModContainer> byId) {
        List<String> out = new ArrayList<>();
        for (String id : INTERNAL_KEY_MODS) {
            ModContainer c = byId.get(id);
            if (c != null) {
                String name = c.getMetadata().getName();
                out.add(name == null || name.isBlank() ? id : name);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ collection

    /** Raw entry before conflicts are known. */
    private static final class Raw {
        String groupKey;
        String display;
        String rawName;
        String id;
        String keyText;
        String saveKey;
        List<String> extras = List.of();
        boolean unbound;
        Boolean isDefault;
        class_304 source;
        Object liveHotkey;
        ConflictLevel level = ConflictLevel.NONE;
        int sigCount = 1;
        String sig = "";
        String weakName = "";

        List<String> keySet() {
            if (saveKey == null || saveKey.isBlank()) return List.of();
            if (extras == null || extras.isEmpty()) return List.of(saveKey);
            List<String> all = new ArrayList<>(1 + extras.size());
            all.add(saveKey);
            all.addAll(extras);
            return all;
        }
    }

    private static String uniqueId(Set<String> used, String base) {
        if (used.add(base)) return base;
        int i = 2;
        while (!used.add(base + "#" + i)) i++;
        return base + "#" + i;
    }

    /** Full model, ordered: Minecraft, mods a-z, Command Keys adapter last. */
    public static List<Group> collect(class_310 mc) {
        List<Group> local = cache;
        if (local != null) return local;
        List<Group> built = build(mc);
        cache = built;
        return built;
    }

    private static List<Group> build(class_310 mc) {
        Map<String, ModContainer> byId = modContainersById();
        Set<String> usedIds = new HashSet<>();
        Map<String, class_304> all = KeyMappingAllAccessor.keybindOverview$getAll();
        List<MalilibCompat.MalilibHotkey> malilib = MalilibCompat.collect();
        CommandKeysAdapter.Result adapter = CommandKeysAdapter.read(mc);

        List<Raw> raws = new ArrayList<>();
        Map<String, String> groupNames = new HashMap<>();

        // 1) vanilla registry
        for (class_304 km : all.values()) {
            Raw r = new Raw();
            r.groupKey = resolveGroupKey(km, byId);
            r.rawName = km.method_1431();
            r.display = class_2561.method_43471(km.method_1431()).getString();
            r.id = uniqueId(usedIds, "vanilla:" + km.method_1431());
            r.keyText = km.method_1415()
                    ? class_1074.method_4662("gui.keybindoverview.unbound")
                    : km.method_16007().getString();
            r.saveKey = km.method_1428();
            r.unbound = km.method_1415();
            r.isDefault = km.method_1427();
            r.source = km;
            raws.add(r);
            groupNames.putIfAbsent(r.groupKey, displayName(r.groupKey, byId));
        }

        // 2) malilib hotkeys (merged into their mod's group when identifiable)
        for (MalilibCompat.MalilibHotkey h : malilib) {
            Raw r = new Raw();
            r.groupKey = resolveModNameToGroupKey(h.modName(), byId);
            String entryOverride = KeybindColors.groupOverride("hotkey:" + h.configName());
            if (entryOverride != null && !entryOverride.isBlank()) r.groupKey = entryOverride;
            r.rawName = h.configName();
            r.display = h.configName();
            // Category matters: two hotkeys of the same mod can share a config name.
            r.id = uniqueId(usedIds, "malilib:" + h.modName() + "/" + h.categoryName() + "/" + h.configName());
            r.keyText = h.unbound()
                    ? class_1074.method_4662("gui.keybindoverview.unbound")
                    : comboDisplay(h.primarySaveKey(), h.extraSaveKeys());
            r.saveKey = h.primarySaveKey();
            r.extras = h.extraSaveKeys();
            r.unbound = h.unbound();
            r.isDefault = h.isDefault();
            r.liveHotkey = h.hotkey();
            raws.add(r);
            groupNames.putIfAbsent(r.groupKey, modNameFallback(h.modName(), byId));
        }

        // 3) Command Keys adapter entries (single "commandkeys" group, read-only)
        if (adapter != null && !adapter.entries().isEmpty()) {
            String dn = adapterDisplayName(byId);
            if (adapter.profileName() != null && !adapter.profileName().isBlank()) {
                dn = dn + " \u00B7 " + class_1074.method_4662("gui.keybindoverview.commandkeys_profile", adapter.profileName());
            }
            int index = 0;
            for (CommandKeysAdapter.MacroEntry me : adapter.entries()) {
                Raw r = new Raw();
                r.groupKey = "commandkeys";
                r.display = me.label();
                r.rawName = me.label();
                // Every Command Keys entry is a macro, but "macro" alone must not drag in all
                // of them - it is a weak marker that only shows when nothing else matched.
                r.weakName = "macro";
                r.id = uniqueId(usedIds, "commandkeys:" + (index++) + ":" + me.label());
                r.keyText = me.unbound() ? class_1074.method_4662("gui.keybindoverview.unbound") : me.keyText();
                r.saveKey = me.unbound() ? "" : me.saveKey();
                r.extras = me.limitSaveKey() != null ? List.of(me.limitSaveKey()) : List.of();
                r.unbound = me.unbound();
                r.isDefault = Boolean.FALSE;
                raws.add(r);
            }
            groupNames.put("commandkeys", dn);
        }

        classifyConflicts(raws);

        Map<String, List<BindEntry>> byGroup = new LinkedHashMap<>();
        for (Raw r : raws) {
            byGroup.computeIfAbsent(r.groupKey, k -> new ArrayList<>()).add(new BindEntry(
                    r.display, r.rawName, r.id, r.keyText, r.saveKey, r.extras,
                    r.unbound, r.level, r.sigCount, r.isDefault, r.source, r.liveHotkey,
                    r.weakName));
        }

        // 4) assemble: Minecraft first, then mods alphabetically (CommandKeys merged in one group)
        List<Group> result = new ArrayList<>();
        List<Group> others = new ArrayList<>();
        for (Map.Entry<String, List<BindEntry>> e : byGroup.entrySet()) {
            List<BindEntry> entries = new ArrayList<>(e.getValue());
            entries.sort((a, b) -> {
                // bound entries first so huge unbound lists (Tweakeroo/MiniHUD) don't bury active binds
                if (a.unbound() != b.unbound()) return a.unbound() ? 1 : -1;
                // vanilla entries first, then malilib/adapter; each sorted alphabetically by name
                if (a.source() == null && b.source() != null) return 1;
                if (a.source() != null && b.source() == null) return -1;
                return a.display().compareToIgnoreCase(b.display());
            });
            boolean isAdapterOnly = e.getKey().equals("commandkeys")
                    && entries.stream().noneMatch(en -> en.source() != null);
            Group g = new Group(e.getKey(), groupNames.getOrDefault(e.getKey(), e.getKey()),
                    List.copyOf(entries), isAdapterOnly);
            if (e.getKey().equals("minecraft")) result.add(g);
            else others.add(g);
        }
        others.sort((a, b) -> a.displayName().compareToIgnoreCase(b.displayName()));
        result.addAll(others);
        return result;
    }

    // ------------------------------------------------------------------ conflicts

    private static void escalate(Raw r, ConflictLevel level) {
        if (level.ordinal() > r.level.ordinal()) r.level = level;
    }

    /**
     * Classifies collisions.
     *
     * <p>Only an exact key-signature match across two different mods is {@code HARD} (red).
     * Everything that merely shares a key - including a vanilla binding whose key appears in
     * another mod's combo - is {@code POTENTIAL}: vanilla matching ignores modifiers, so it
     * may really fire, but flagging it red flooded large packs with false alarms.
     * Duplicates inside one mod's own group are {@code SOFT}.
     */
    private static void classifyConflicts(List<Raw> raws) {
        Map<String, List<Raw>> bySignature = new HashMap<>();
        Map<String, List<Raw>> byKey = new HashMap<>();

        for (Raw r : raws) {
            if (r.unbound || r.saveKey == null || r.saveKey.isBlank()) continue;
            r.sig = comboSignature(r.saveKey, r.extras);
            bySignature.computeIfAbsent(r.sig, k -> new ArrayList<>()).add(r);
            for (String k : r.keySet()) {
                if (k != null && !k.isBlank()) byKey.computeIfAbsent(k, k2 -> new ArrayList<>()).add(r);
            }
        }

        for (List<Raw> group : bySignature.values()) {
            if (group.size() < 2) continue;
            Set<String> groups = new HashSet<>();
            for (Raw r : group) groups.add(r.groupKey);
            ConflictLevel level = groups.size() > 1 ? ConflictLevel.HARD : ConflictLevel.SOFT;
            for (Raw r : group) {
                r.sigCount = group.size();
                escalate(r, level);
            }
        }

        for (Map.Entry<String, List<Raw>> entry : byKey.entrySet()) {
            List<Raw> bucket = entry.getValue();
            if (bucket.size() < 2) continue;
            boolean sharedKeyIsModifier = isModifierKey(entry.getKey());
            for (int i = 0; i < bucket.size(); i++) {
                Raw a = bucket.get(i);
                for (int j = i + 1; j < bucket.size(); j++) {
                    Raw b = bucket.get(j);
                    if (a.sig.equals(b.sig)) continue; // already handled above
                    boolean sameGroup = a.groupKey.equals(b.groupKey);
                    if (!sameGroup && sharedKeyIsModifier && a.source == null && b.source == null) {
                        // Two combos that merely both use Ctrl are not a collision.
                        continue;
                    }
                    ConflictLevel level = sameGroup ? ConflictLevel.SOFT : ConflictLevel.POTENTIAL;
                    escalate(a, level);
                    escalate(b, level);
                }
            }
        }
    }

    /** Order-independent signature for a key or multi-key combo. */
    public static String comboSignature(String primary, List<String> extras) {
        if (extras == null || extras.isEmpty()) return primary == null ? "" : primary;
        List<String> all = new ArrayList<>(1 + extras.size());
        if (primary != null) all.add(primary);
        for (String e : extras) {
            if (e != null && !e.isBlank()) all.add(e);
        }
        all.sort(String::compareTo);
        return String.join("+", all);
    }

    /** Uses InputConstants.getKey().getDisplayName() so keys like key.keyboard.y -> "Y", key.mouse.5 -> "Mouse Button 5". */
    public static String keyDisplay(String saveKey) {
        if (saveKey == null || saveKey.isBlank()) return class_1074.method_4662("gui.keybindoverview.unbound");
        try {
            class_3675.class_306 k = class_3675.method_15981(saveKey);
            if (!k.equals(class_3675.field_16237)) {
                return k.method_27445().getString();
            }
        } catch (Throwable ignored) {
        }
        try {
            return class_2561.method_43471(saveKey).getString();
        } catch (Throwable t) {
            return saveKey;
        }
    }

    /** "key.keyboard.z" + ["key.keyboard.c"] -> "Z + C" (translated key labels). */
    public static String comboDisplay(String primary, List<String> extras) {
        StringBuilder sb = new StringBuilder(keyDisplay(primary));
        for (String extra : extras) {
            sb.append(" + ").append(keyDisplay(extra));
        }
        return sb.toString();
    }

    /** Original mod name from its metadata, never translated; falls back to the mod id. */
    public static String displayName(String modId, Map<String, ModContainer> byId) {
        if (modId.equals("minecraft")) return class_1074.method_4662("gui.keybindoverview.vanilla");
        ModContainer c = byId.get(modId);
        if (c != null) {
            String name = c.getMetadata().getName();
            if (name != null && !name.isBlank()) return name;
        }
        return modId;
    }

    // ------------------------------------------------------------------ grouping

    private static String normalizeId(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) sb.append(c);
        }
        return sb.toString();
    }

    /**
     * Attributes a vanilla-registry keybinding to its owning mod.
     *
     * <p>Order: explicit user override, category namespace, longest {@code key.<modid>.…}
     * prefix, exact segment match against mod ids, exact segment match against normalized
     * mod metadata names, and finally the category path. Anything else falls back to
     * "minecraft" - add a {@code groupOverrides} entry in the config for those.
     */
    static String resolveGroupKey(class_304 km, Map<String, ModContainer> byId) {
        String override = KeybindColors.groupOverride(km.method_1431());
        if (override != null && !override.isBlank()) return override;

        String ns = km.method_1423().comp_4879().method_12836();
        if (!ns.equals("minecraft")) return ns;

        String hint = km.method_1431();
        if (hint.startsWith("key.")) hint = hint.substring(4);

        String best = null;
        for (String id : byId.keySet()) {
            if (hint.equals(id) || hint.startsWith(id + ".") || hint.startsWith(id + "_")
                    || hint.startsWith(id + "-")) {
                if (best == null || id.length() > best.length()) best = id;
            }
        }
        if (best != null) return best;

        String[] segments = hint.split("[._\\-]");
        for (String seg : segments) {
            if (byId.containsKey(seg)) return seg;
        }
        for (String seg : segments) {
            String norm = normalizeId(seg);
            if (norm.isEmpty()) continue;
            for (Map.Entry<String, ModContainer> e : byId.entrySet()) {
                String meta = e.getValue().getMetadata().getName();
                if (meta != null && norm.equals(normalizeId(meta))) return e.getKey();
            }
        }

        String path = km.method_1423().comp_4879().method_12832();
        for (String seg : path.split("[._\\-/]")) {
            if (byId.containsKey(seg)) return seg;
        }
        return "minecraft";
    }

    /** Map a malilib "mod name" (whatever the mod passed to addHotkeysForCategory) to a group key. */
    private static String resolveModNameToGroupKey(String modName, Map<String, ModContainer> byId) {
        String override = KeybindColors.groupOverride("malilib:" + modName);
        if (override != null && !override.isBlank()) return override;
        for (Map.Entry<String, ModContainer> e : byId.entrySet()) {
            String metaName = e.getValue().getMetadata().getName();
            if (modName.equalsIgnoreCase(e.getKey())
                    || (metaName != null && metaName.equalsIgnoreCase(modName))) {
                return e.getKey();
            }
        }
        String norm = normalizeId(modName);
        if (!norm.isEmpty()) {
            for (Map.Entry<String, ModContainer> e : byId.entrySet()) {
                String metaName = e.getValue().getMetadata().getName();
                if (norm.equals(normalizeId(e.getKey()))
                        || (metaName != null && norm.equals(normalizeId(metaName)))) {
                    return e.getKey();
                }
            }
        }
        return "malilib:" + modName.toLowerCase(Locale.ROOT);
    }

    /** Display name for a malilib-only group: original metadata name when matchable, else raw modName. */
    private static String modNameFallback(String modName, Map<String, ModContainer> byId) {
        for (Map.Entry<String, ModContainer> e : byId.entrySet()) {
            String metaName = e.getValue().getMetadata().getName();
            if (modName.equalsIgnoreCase(e.getKey())
                    || (metaName != null && metaName.equalsIgnoreCase(modName))) {
                return (metaName != null && !metaName.isBlank()) ? metaName : e.getKey();
            }
        }
        String norm = normalizeId(modName);
        if (!norm.isEmpty()) {
            for (Map.Entry<String, ModContainer> e : byId.entrySet()) {
                String metaName = e.getValue().getMetadata().getName();
                if (norm.equals(normalizeId(e.getKey()))
                        || (metaName != null && norm.equals(normalizeId(metaName)))) {
                    return (metaName != null && !metaName.isBlank()) ? metaName : e.getKey();
                }
            }
        }
        return modName;
    }

    private static String adapterDisplayName(Map<String, ModContainer> byId) {
        return displayName("commandkeys", byId);
    }
}

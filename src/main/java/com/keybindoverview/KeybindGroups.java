package com.keybindoverview;

import com.keybindoverview.mixin.KeyMappingAllAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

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
            "roughlyenoughitems", "wthit", "jade");

    /**
     * @param display    entry display name (translated bind name / macro label)
     * @param rawName    untranslated identifier (translation key / config name) - searchable
     * @param id         stable identifier used by snapshots and profiles
     * @param ruleId     translation-independent identity used by coexistence rules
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
    public record BindEntry(String display, String rawName, String id, String ruleId, String functionModId, String keyText,
                            String saveKey, List<String> extraKeys, boolean unbound, ConflictLevel conflict,
                            int conflictCount, Boolean isDefault,
                            KeyMapping source, Object liveHotkey, String weakName,
                            String description, boolean modifierAware) {

        /** Source-compatible constructor for callers that do not have optional metadata. */
        public BindEntry(String display, String rawName, String id, String ruleId, String keyText,
                         String saveKey, List<String> extraKeys, boolean unbound, ConflictLevel conflict,
                         int conflictCount, Boolean isDefault, KeyMapping source, Object liveHotkey,
                         String weakName) {
            this(display, rawName, id, ruleId, null, keyText, saveKey, extraKeys, unbound, conflict,
                    conflictCount, isDefault, source, liveHotkey, weakName, "", false);
        }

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
    private static volatile String cacheLanguage;
    private static volatile long cacheAtMs;
    private static volatile int lastHiddenCoexistencePairs;

    public static int hiddenCoexistencePairs() {
        return lastHiddenCoexistencePairs;
    }

    /** Call after anything that can change bindings (rebind, undo, import, profile load). */
    public static void invalidate() {
        cache = null;
        cacheAtMs = 0L;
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
        /** Separate from id so old snapshots/regroup overrides keep their existing keys. */
        String ruleId;
        /** Original owning mod, independent of cosmetic regrouping. */
        String functionModId;
        String keyText;
        String saveKey;
        List<String> extras = List.of();
        boolean unbound;
        Boolean isDefault;
        KeyMapping source;
        Object liveHotkey;
        ConflictLevel level = ConflictLevel.NONE;
        int sigCount = 1;
        String sig = "";
        String weakName = "";
        String description = "";
        /** Amecs successfully supplied the complete modifier state for this mapping. */
        boolean modifierAware;
        /** id before de-duplication - the stable key for a user regroup override */
        String baseId = "";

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
    public static List<Group> collect(Minecraft mc) {
        String language = ModLanguage.currentId();
        List<Group> local = cache;
        if (local != null && language.equals(cacheLanguage) && System.currentTimeMillis() - cacheAtMs < 500L) return local;
        List<Group> built = build(mc);
        cache = built;
        cacheLanguage = language;
        cacheAtMs = System.currentTimeMillis();
        return built;
    }

    private static List<Group> build(Minecraft mc) {
        Map<String, ModContainer> byId = modContainersById();
        Set<String> usedIds = new HashSet<>();
        Set<String> usedRuleIds = new HashSet<>();
        Map<String, KeyMapping> all = KeyMappingAllAccessor.keybindOverview$getAll();
        Set<Object> seenMalilibKeybinds = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        List<MalilibCompat.MalilibHotkey> malilib = MalilibCompat.collect(seenMalilibKeybinds);
        List<LpctoolsCompat.LpcHotkey> lpctools = LpctoolsCompat.collect(seenMalilibKeybinds);
        CommandKeysAdapter.Result adapter = CommandKeysAdapter.read(mc);

        List<Raw> raws = new ArrayList<>();
        Map<String, String> groupNames = new HashMap<>();
        // Precompute normalized mod-name -> modId once instead of scanning all mods per binding.
        Map<String, String> modByNormName = new HashMap<>(byId.size() * 2);
        for (Map.Entry<String, ModContainer> entry : byId.entrySet()) {
            String id = entry.getKey();
            modByNormName.putIfAbsent(normalizeId(id), id);
            String meta = entry.getValue().getMetadata().getName();
            if (meta != null && !meta.isBlank()) {
                modByNormName.putIfAbsent(normalizeId(meta), id);
            }
        }

        // 1) vanilla registry
        for (KeyMapping km : all.values()) {
            Raw r = new Raw();
            r.baseId = "vanilla:" + km.getName();
            r.ruleId = uniqueId(usedRuleIds, r.baseId);
            r.groupKey = resolveGroupKey(km, byId, modByNormName, true);
            r.functionModId = resolveGroupKey(km, byId, modByNormName, false);
            r.rawName = km.getName();
            r.display = ModLanguage.bindingName(r.functionModId, km.getName());
            r.id = uniqueId(usedIds, r.baseId);
            r.keyText = km.isUnbound()
                    ? ModLanguage.get("gui.keybindoverview.unbound")
                    : km.getTranslatedKeyMessage().getString();
            r.saveKey = km.saveString();
            AmecsCompat.Modifiers amecs = AmecsCompat.readBoundModifiers(km);
            // Only bindings with active non-empty Amecs modifiers participate in full-chord
            // exemption; bare Amecs bindings use the same conflict rule as regular bare keys.
            r.modifierAware = AmecsCompat.hasModifiers(amecs);
            r.extras = amecs == null ? List.of() : amecs.extraSaveKeys();
            r.description = resolveVanillaDescription(km.getName());
            r.unbound = km.isUnbound();
            r.isDefault = km.isDefault();
            r.source = km;
            raws.add(r);
            groupNames.putIfAbsent(r.groupKey, displayName(r.groupKey, byId));
        }

        // 2) malilib hotkeys (merged into their mod's group when identifiable)
        for (MalilibCompat.MalilibHotkey h : malilib) {
            Raw r = new Raw();
            r.baseId = "malilib:" + h.modName() + "/" + h.categoryName() + "/" + h.configName();
            r.ruleId = uniqueId(usedRuleIds,
                    "malilib:" + h.modName() + "/" + h.categoryKey() + "/" + h.configName());
            r.groupKey = resolveModNameToGroupKey(h.modName(), byId, modByNormName, true);
            r.functionModId = resolveModNameToGroupKey(h.modName(), byId, modByNormName, false);
            String entryOverride = KeybindColors.groupOverride(r.baseId);
            if (entryOverride != null && !entryOverride.isBlank()) r.groupKey = entryOverride;
            r.rawName = h.configName();
            // Prefer the source mod's live display string first so original colors/formatting
            // (e.g. MiniHUD/Tweakeroo/Litematica/TweakerMore § codes) match the source GUI strictly.
            if (h.displayName() != null && !h.displayName().isBlank()
                    && !MalilibCompat.stripFormatting(h.displayName()).equals(h.configName())) {
                r.display = h.displayName();
            } else {
                r.display = ModLanguage.bindingName(r.functionModId, h.configName(), h.displayName());
            }
            r.description = h.description();
            if (r.description == null || r.description.isBlank()) {
                r.description = resolveMalilibCommentFallback(r.functionModId, h.modName(), h.configName());
            }
            // Category matters: two hotkeys of the same mod can share a config name.
            r.id = uniqueId(usedIds, r.baseId);
            r.keyText = h.unbound()
                    ? ModLanguage.get("gui.keybindoverview.unbound")
                    : comboDisplay(h.primarySaveKey(), h.extraSaveKeys());
            r.saveKey = h.primarySaveKey();
            r.extras = h.extraSaveKeys();
            r.unbound = h.unbound();
            r.isDefault = h.isDefault();
            r.liveHotkey = h.hotkey();
            raws.add(r);
            groupNames.putIfAbsent(r.groupKey, modNameFallback(h.modName(), byId));
        }

        // 2b) LPCTools hotkeys registered via IKeybindManager without KeybindCategory
        for (LpctoolsCompat.LpcHotkey h : lpctools) {
            Raw r = new Raw();
            r.baseId = "lpctools:" + h.stableKey();
            r.ruleId = uniqueId(usedRuleIds, r.baseId);
            r.groupKey = resolveModNameToGroupKey(LpctoolsCompat.MOD_ID, byId, modByNormName, true);
            r.functionModId = LpctoolsCompat.MOD_ID;
            String entryOverride = KeybindColors.groupOverride(r.baseId);
            if (entryOverride != null && !entryOverride.isBlank()) r.groupKey = entryOverride;
            r.rawName = h.configName();
            r.display = (h.displayName() != null && !h.displayName().isBlank())
                    ? h.displayName()
                    : ModLanguage.bindingName(LpctoolsCompat.MOD_ID, h.configName());
            r.description = h.description();
            r.id = uniqueId(usedIds, r.baseId);
            r.keyText = h.unbound()
                    ? ModLanguage.get("gui.keybindoverview.unbound")
                    : comboDisplay(h.primarySaveKey(), h.extraSaveKeys());
            r.saveKey = h.primarySaveKey();
            r.extras = h.extraSaveKeys();
            r.unbound = h.unbound();
            r.isDefault = h.isDefault();
            r.modifierAware = false;
            r.liveHotkey = h.handle();
            raws.add(r);
            groupNames.putIfAbsent(r.groupKey, modNameFallback(LpctoolsCompat.MOD_ID, byId));
        }

        // 3) Command Keys adapter entries (single "commandkeys" group, read-only)
        if (adapter != null && !adapter.entries().isEmpty()) {
            String dn = adapterDisplayName(byId);
            if (adapter.profileName() != null && !adapter.profileName().isBlank()) {
                dn = dn + " \u00B7 " + ModLanguage.get("gui.keybindoverview.commandkeys_profile", adapter.profileName());
            }
            int index = 0;
            for (CommandKeysAdapter.MacroEntry me : adapter.entries()) {
                Raw r = new Raw();
                // baseId must be set before the id and before the override lookup: without it
                // the first macro got an empty id, the rest became "#2"/"#3", and regrouping
                // silently did nothing because the reader looks overrides up by baseId.
                r.baseId = "commandkeys:" + index + ":" + me.label();
                r.ruleId = uniqueId(usedRuleIds, r.baseId);
                r.groupKey = "commandkeys";
                r.functionModId = "commandkeys";
                String ckOverride = KeybindColors.groupOverride(r.baseId);
                if (ckOverride != null && !ckOverride.isBlank()) r.groupKey = ckOverride;
                r.display = me.label();
                r.rawName = me.label();
                // Every Command Keys entry is a macro, but "macro" alone must not drag in all
                // of them - it is a weak marker that only shows when nothing else matched.
                r.weakName = "macro";
                r.id = uniqueId(usedIds, r.baseId);
                index++;
                r.keyText = me.unbound() ? ModLanguage.get("gui.keybindoverview.unbound") : me.keyText();
                r.saveKey = me.unbound() ? "" : me.saveKey();
                r.extras = me.limitSaveKey() != null ? List.of(me.limitSaveKey()) : List.of();
                r.unbound = me.unbound();
                // External read-only IPN entries: null keeps them out of modified-only filter and badges.
                r.isDefault = null;
                raws.add(r);
            }
            groupNames.put("commandkeys", dn);
        }

        // 3b) Inventory Profiles Next adapter entries (single read-only group, only when present)
        IpnAdapter.ParseResult ipn = IpnAdapter.read();
        if (ipn != null && !ipn.bindings().isEmpty()) {
            String ipnGroupName;
            try {
                ipnGroupName = ModLanguage.get("gui.keybindoverview.ipn_group");
            } catch (Throwable t) {
                ipnGroupName = "Inventory Profiles Next";
            }
            for (IpnAdapter.IpnBinding b : ipn.bindings()) {
                Raw r = new Raw();
                r.baseId = b.id();
                r.ruleId = uniqueId(usedRuleIds, r.baseId);
                r.id = uniqueId(usedIds, r.baseId);
                r.groupKey = IpnAdapter.GROUP_KEY;
                r.functionModId = IpnAdapter.GROUP_KEY;
                r.rawName = b.hotkeyId();
                String label = "";
                String desc = "";
                try {
                    label = ModLanguage.optional("inventoryprofiles.config.name." + b.hotkeyId());
                    desc = ModLanguage.optional("inventoryprofiles.config.description." + b.hotkeyId());
                } catch (Throwable ignored) {}
                if (label == null || label.isBlank()) label = IpnAdapter.prettyId(b.hotkeyId());
                if (b.alternative()) label = label + " (alt)";
                r.display = label;
                r.description = desc == null ? "" : desc;
                r.keyText = b.unbound() ? ModLanguage.get("gui.keybindoverview.unbound")
                        : comboDisplay(b.saveKey(), b.extras());
                r.saveKey = b.unbound() ? "" : b.saveKey();
                r.extras = b.extras();
                r.unbound = b.unbound();
                // External read-only IPN entries: null keeps them out of modified-only filter and badges.
                r.isDefault = null;
                r.modifierAware = false;
                raws.add(r);
            }
            groupNames.put(IpnAdapter.GROUP_KEY, ipnGroupName);
        }
        classifyConflicts(raws);
        // drop regroup overrides whose entry no longer exists, so the config cannot rot
        Set<String> validOverrideKeys = new HashSet<>();
        for (Raw r : raws) {
            if (r.baseId != null && !r.baseId.isEmpty()) validOverrideKeys.add(r.baseId);
        }
        for (MalilibCompat.MalilibHotkey h : malilib) {
            validOverrideKeys.add("malilibmod:" + h.modName());
        }
        // Deliberately NOT pruning: an override for a mod that is temporarily not installed
        // is not garbage, it is the player's setting. Deleting it on every screen open threw
        // their regrouping away the moment they disabled a mod.

        Map<String, List<BindEntry>> byGroup = new LinkedHashMap<>();
        for (Raw r : raws) {
            byGroup.computeIfAbsent(r.groupKey, k -> new ArrayList<>()).add(new BindEntry(
                    r.display, r.rawName, r.id, r.ruleId, r.functionModId, r.keyText, r.saveKey, r.extras,
                    r.unbound, r.level, r.sigCount, r.isDefault, r.source, r.liveHotkey,
                    r.weakName, r.description, r.modifierAware));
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
                return MalilibCompat.stripFormatting(a.display())
                        .compareToIgnoreCase(MalilibCompat.stripFormatting(b.display()));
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
        if (!CoexistenceStore.isEnabled()) {
            lastHiddenCoexistencePairs = 0;
            classifyConflictsUnfiltered(raws);
            return;
        }
        List<CoexistenceFilter.Binding> bindings = new ArrayList<>();
        for (Raw r : raws) {
            String signature = r.unbound ? "" : comboSignature(r.saveKey, r.extras);
            bindings.add(new CoexistenceFilter.Binding(
                    r.ruleId, r.groupKey, r.keySet(), signature, r.source != null, r.modifierAware, r.functionModId));
        }
        CoexistenceFilter.Result filtered = CoexistenceFilter.apply(bindings,
                CoexistenceCatalogStore.confirmedPairs(bindings));
        for (Raw r : raws) {
            r.level = toConflictLevel(filtered.level(r.ruleId));
            // Keep the original exact-signature count; it describes the physical key group,
            // while hiddenCoexistencePairs separately describes removed relationships.
            r.sig = comboSignature(r.saveKey, r.extras);
        }
        Map<String, Integer> signatureCounts = new HashMap<>();
        for (Raw r : raws) {
            if (!r.sig.isBlank()) signatureCounts.merge(r.sig, 1, Integer::sum);
        }
        for (Raw r : raws) r.sigCount = signatureCounts.getOrDefault(r.sig, 0);
        lastHiddenCoexistencePairs = filtered.hidden().size();
    }

    private static ConflictLevel toConflictLevel(CoexistenceFilter.Level level) {
        return switch (level) {
            case HARD -> ConflictLevel.HARD;
            case POTENTIAL -> ConflictLevel.POTENTIAL;
            case SOFT -> ConflictLevel.SOFT;
            case NONE -> ConflictLevel.NONE;
        };
    }

    private static void classifyConflictsUnfiltered(List<Raw> raws) {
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
            for (Raw r : group) groups.add(r.functionModId != null ? r.functionModId : r.groupKey);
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
                    if (a.modifierAware && b.modifierAware
                            && CoexistenceFilter.hasModifierKey(a.keySet())
                            && CoexistenceFilter.hasModifierKey(b.keySet())) {
                        // Amecs matches the complete chord only when both bindings actually carry
                        // non-empty modifiers; bare Amecs bindings use the same rule as bare keys.
                        continue;
                    }
                    boolean sameGroup = java.util.Objects.equals(a.functionModId != null ? a.functionModId : a.groupKey, b.functionModId != null ? b.functionModId : b.groupKey);
                    if (!sameGroup && sharedKeyIsModifier
                            && (a.source == null || a.modifierAware)
                            && (b.source == null || b.modifierAware)) {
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
        if (saveKey == null || saveKey.isBlank()) return ModLanguage.get("gui.keybindoverview.unbound");
        try {
            InputConstants.Key k = InputConstants.getKey(saveKey);
            if (!k.equals(InputConstants.UNKNOWN)) {
                return k.getDisplayName().getString();
            }
        } catch (Throwable ignored) {
        }
        try {
            return ModLanguage.text(saveKey).getString();
        } catch (Throwable t) {
            return saveKey;
        }
    }

    /** Combo label with modifiers first (Ctrl, Shift, Alt, Super), display only; signature unchanged. */
    public static String comboDisplay(String primary, List<String> extras) {
        StringBuilder sb = new StringBuilder();
        for (String key : orderedComboKeys(primary, extras)) {
            if (sb.length() > 0) sb.append(" + ");
            sb.append(keyDisplay(key));
        }
        return sb.toString();
    }

    /** Pure, order-independent display order of combo saveKeys. */
    public static List<String> orderedComboKeys(String primary, List<String> extras) {
        List<String> all = new ArrayList<>();
        if (primary != null && !primary.isBlank()) all.add(primary);
        if (extras != null) for (String e : extras) {
            if (e != null && !e.isBlank() && !all.contains(e)) all.add(e);
        }
        List<String> sorted = new ArrayList<>(all);
        sorted.sort(java.util.Comparator.comparingInt(KeybindGroups::modifierRank));
        return List.copyOf(sorted);
    }

    static int modifierRank(String key) {
        if (key == null) return 4;
        String s = key.toLowerCase(java.util.Locale.ROOT);
        if (s.endsWith(".control") || s.endsWith(".ctrl") || s.equals("control") || s.equals("ctrl")) return 0;
        if (s.endsWith(".shift") || s.equals("shift")) return 1;
        if (s.endsWith(".alt") || s.equals("alt")) return 2;
        if (s.endsWith(".super") || s.endsWith(".win") || s.endsWith(".meta") || s.endsWith(".gui")) return 3;
        return 4;
    }
    /** Original mod name from its metadata, never translated; falls back to the mod id. */
    public static String displayName(String modId, Map<String, ModContainer> byId) {
        if (modId.equals("minecraft")) return ModLanguage.get("gui.keybindoverview.vanilla");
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
    private static String resolveVanillaDescription(String keyName) {
        if (keyName == null || keyName.isBlank()) return "";
        for (String suffix : new String[]{".desc", ".description", ".comment", ".tooltip"}) {
            String v = ModLanguage.optional(keyName + suffix);
            if (!v.isEmpty()) return MalilibCompat.normalizeComment(v, keyName);
        }
        return "";
    }

    /**
     * Fallback comment lookup for Masa family (MaLiLib, MiniHUD, Tweakeroo, Litematica,
     * ItemScroller, Syncmatica, etc.) and TweakerMore when live {@code getComment()} is blank.
     */
    private static String resolveMalilibCommentFallback(String modId, String modName, String configName) {
        if (configName == null || configName.isBlank()) return "";
        List<String> prefixes = new ArrayList<>(3);
        if (modId != null && !modId.isBlank()) prefixes.add(modId.toLowerCase(Locale.ROOT));
        String normMod = normalizeId(modName);
        if (!normMod.isEmpty() && !prefixes.contains(normMod)) prefixes.add(normMod);
        String lowerName = configName.toLowerCase(Locale.ROOT);
        for (String p : prefixes) {
            for (String candidate : new String[]{
                    p + ".config.comment." + configName,
                    p + ".config." + configName + ".comment",
                    p + ".config.hotkey.comment." + configName,
                    p + ".config.hotkeys.comment." + configName,
                    p + ".config.generic.comment." + configName,
                    p + ".config.tweak.comment." + configName,
                    p + ".config.tweaks.comment." + configName,
                    p + ".config.feature_toggle.comment." + configName,
                    p + ".config.info_line.comment." + configName,
                    p + ".config.renderer_toggle.comment." + configName,
                    p + ".hotkey.comment." + configName,
                    p + ".config.comment." + lowerName,
                    p + ".config." + lowerName + ".comment"
            }) {
                String value = ModLanguage.optional(candidate);
                if (!value.isEmpty()) {
                    String normalized = MalilibCompat.normalizeComment(value, configName);
                    if (!normalized.isEmpty()) return normalized;
                }
            }
        }
        String direct = ModLanguage.optional(configName + ".comment");
        return direct.isEmpty() ? "" : MalilibCompat.normalizeComment(direct, configName);
    }

    static String resolveGroupKey(KeyMapping km, Map<String, ModContainer> byId) {
        return resolveGroupKey(km, byId, null, true);
    }

    private static String resolveGroupKey(KeyMapping km, Map<String, ModContainer> byId,
                                          Map<String, String> modByNormName, boolean cosmeticOverride) {
        String override = cosmeticOverride ? KeybindColors.groupOverride("vanilla:" + km.getName()) : null;
        if (override != null && !override.isBlank()) return override;

        return inferModGroup(km.getCategory().id().getNamespace(), km.getCategory().id().getPath(),
                km.getName(), byId.keySet(), modByNormName);
    }

    /**
     * Pure mod attribution: category namespace wins only when it is a verified loaded mod id;
     * otherwise falls back to translation-key prefixes (key., keybind(s)., key.categories.),
     * longest loaded mod-id prefix, segment / metadata-name match, then category path.
     * Unknown namespaces are never returned as unverified group keys.
     */
    public static String inferModGroup(String categoryNamespace, String categoryPath, String keyName,
                                       Set<String> loadedModIds, Map<String, String> modByNormName) {
        Set<String> ids = loadedModIds == null ? Set.of() : loadedModIds;
        // Generic Fabric loader/API namespaces are shared by many mods as default categories, not a mod identity.
        Set<String> sharedNamespaces = Set.of("minecraft", "fabric", "fabric-api", "fabricloader", "quilt_loader");
        if (categoryNamespace != null && !categoryNamespace.isBlank() && !sharedNamespaces.contains(categoryNamespace)
                && ids.contains(categoryNamespace)) {
            return categoryNamespace;
        }
        String hint = keyName == null ? "" : keyName;
        for (String prefix : new String[]{"key.categories.", "keybinds.", "keybind.", "key."}) {
            if (hint.startsWith(prefix)) { hint = hint.substring(prefix.length()); break; }
        }
        String best = null;
        for (String id : ids) {
            if (id == null || id.isEmpty() || "minecraft".equals(id)) continue;
            if (hint.equals(id) || hint.startsWith(id + ".") || hint.startsWith(id + "_")
                    || hint.startsWith(id + "-")) {
                if (best == null || id.length() > best.length()) best = id;
            }
        }
        if (best != null) return best;

        String[] segments = hint.split("[._\\-]");
        for (String seg : segments) {
            if (ids.contains(seg) && !"minecraft".equals(seg)) return seg;
        }
        for (String seg : segments) {
            String norm = normalizeId(seg);
            if (norm.isEmpty()) continue;
            String matched = modByNormName != null ? modByNormName.get(norm) : null;
            if (matched != null && ids.contains(matched) && !"minecraft".equals(matched)) return matched;
        }
        if (categoryPath != null && !categoryPath.isBlank()) {
            for (String seg : categoryPath.split("[._\\-/]")) {
                if (ids.contains(seg) && !"minecraft".equals(seg)) return seg;
            }
        }
        return "minecraft";
    }

    /** Map a malilib "mod name" (whatever the mod passed to addHotkeysForCategory) to a group key. */
    private static String resolveModNameToGroupKey(String modName, Map<String, ModContainer> byId,
                                                   Map<String, String> modByNormName, boolean cosmeticOverride) {
        String override = cosmeticOverride ? KeybindColors.groupOverride("malilibmod:" + modName) : null;
        if (override != null && !override.isBlank()) return override;
        String matched = matchModId(modName, byId, modByNormName);
        if (matched != null) return matched;
        if (!cosmeticOverride) {
            String stable = normalizeId(modName);
            return stable.isEmpty() ? "unknown" : stable;
        }
        return "malilib:" + modName.toLowerCase(Locale.ROOT);
    }

    private static String matchModId(String modName, Map<String, ModContainer> byId,
                                     Map<String, String> modByNormName) {
        if (modName == null || modName.isBlank()) return null;
        if (byId.containsKey(modName)) return modName;
        String lower = modName.toLowerCase(Locale.ROOT);
        if (byId.containsKey(lower)) return lower;
        String norm = normalizeId(modName);
        if (!norm.isEmpty() && modByNormName != null) {
            String hit = modByNormName.get(norm);
            if (hit != null) return hit;
        }
        for (Map.Entry<String, ModContainer> e : byId.entrySet()) {
            String metaName = e.getValue().getMetadata().getName();
            if (modName.equalsIgnoreCase(e.getKey())
                    || (metaName != null && (metaName.equalsIgnoreCase(modName)
                    || (!norm.isEmpty() && norm.equals(normalizeId(metaName)))))) {
                return e.getKey();
            }
        }
        return null;
    }

    /** Display name for a malilib-only group: original metadata name when matchable, else raw modName. */
    private static String modNameFallback(String modName, Map<String, ModContainer> byId) {
        String id = matchModId(modName, byId, null);
        if (id != null) {
            ModContainer c = byId.get(id);
            String metaName = c != null ? c.getMetadata().getName() : null;
            return (metaName != null && !metaName.isBlank()) ? metaName : id;
        }
        return modName;
    }

    private static String adapterDisplayName(Map<String, ModContainer> byId) {
        return displayName("commandkeys", byId);
    }
}

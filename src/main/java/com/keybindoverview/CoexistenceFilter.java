package com.keybindoverview;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure, deterministic pairwise conflict model. No Minecraft, file, network or AI dependency. */
public final class CoexistenceFilter {
    private CoexistenceFilter() {}

    public enum Level { NONE, SOFT, POTENTIAL, HARD }

    /** signature is the existing order-independent combo signature. */
    public record Binding(String id, String groupKey, List<String> keys,
                          String signature, boolean vanilla, boolean modifierAware, String modId) {
        public Binding(String id, String groupKey, List<String> keys,
                       String signature, boolean vanilla, boolean modifierAware) {
            this(id, groupKey, keys, signature, vanilla, modifierAware, groupKey);
        }

        public Binding(String id, String groupKey, List<String> keys,
                       String signature, boolean vanilla) {
            this(id, groupKey, keys, signature, vanilla, false, groupKey);
        }

        public Binding {
            keys = keys == null ? List.of() : List.copyOf(keys);
            signature = signature == null ? "" : signature;
            modId = modId == null ? groupKey : modId;
        }

        boolean bound() {
            return !signature.isBlank();
        }
    }

    public record Relationship(CoexistencePair pair, Level level) {}

    public record Result(Map<String, Level> levels, List<Relationship> hidden) {
        public Result {
            levels = Map.copyOf(levels);
            hidden = List.copyOf(hidden);
        }

        public Level level(String id) {
            return levels.getOrDefault(id, Level.NONE);
        }
    }

    /** Reproduces the existing HARD/POTENTIAL/SOFT classification before filtering. */
    public static List<Relationship> relationships(List<Binding> bindings) {
        Map<String, List<Binding>> bySignature = new LinkedHashMap<>();
        Map<String, List<Binding>> byKey = new LinkedHashMap<>();
        for (Binding b : bindings) {
            if (!b.bound()) continue;
            bySignature.computeIfAbsent(b.signature(), k -> new ArrayList<>()).add(b);
            for (String key : b.keys()) {
                if (key != null && !key.isBlank()) byKey.computeIfAbsent(key, k -> new ArrayList<>()).add(b);
            }
        }
        Map<String, Relationship> out = new HashMap<>();
        for (List<Binding> same : bySignature.values()) {
            if (same.size() < 2) continue;
            Set<String> groups = new HashSet<>();
            for (Binding b : same) groups.add(b.modId() != null ? b.modId() : b.groupKey());
            Level level = groups.size() > 1 ? Level.HARD : Level.SOFT;
            for (int i = 0; i < same.size(); i++) {
                for (int j = i + 1; j < same.size(); j++) {
                    put(out, same.get(i), same.get(j), level);
                }
            }
        }
        for (Map.Entry<String, List<Binding>> entry : byKey.entrySet()) {
            List<Binding> bucket = entry.getValue();
            boolean modifier = isModifier(entry.getKey());
            for (int i = 0; i < bucket.size(); i++) {
                for (int j = i + 1; j < bucket.size(); j++) {
                    Binding a = bucket.get(i);
                    Binding b = bucket.get(j);
                    if (a.signature().equals(b.signature())) continue;
                    if (a.modifierAware() && b.modifierAware()
                            && hasModifierKey(a.keys()) && hasModifierKey(b.keys())) {
                        // Amecs compares the complete chord only when both sides actually carry
                        // non-empty modifiers; bare Amecs bindings use the same rule as bare keys.
                        continue;
                    }
                    boolean sameGroup = java.util.Objects.equals(a.modId(), b.modId());
                    if (!sameGroup && modifier
                            && (!a.vanilla() || a.modifierAware())
                            && (!b.vanilla() || b.modifierAware())) continue;
                    put(out, a, b, sameGroup ? Level.SOFT : Level.POTENTIAL);
                }
            }
        }
        return out.values().stream().sorted(Comparator.comparing(r -> r.pair())).toList();
    }

    /**
     * Counts HARD/POTENTIAL conflict pairs among the selected bindings that would newly be
     * suppressed by saving them in a coexistence group. Uses full chord signatures via
     * {@link #relationships(List)} so Ctrl+K is never treated as bare K, skips modifier-only
     * and same-source SOFT pairs, and excludes pairs already suppressed by existing rules.
     */
    public static int countResolvedConflictPairs(List<Binding> selected, Set<CoexistencePair> alreadyConfirmed) {
        if (selected == null || selected.size() < 2) return 0;
        Set<String> known = new HashSet<>();
        if (alreadyConfirmed != null) for (CoexistencePair p : alreadyConfirmed) if (p != null) known.add(p.key());
        int count = 0;
        for (Relationship r : relationships(selected)) {
            if (r.level() == Level.SOFT || r.level() == Level.NONE) continue;
            if (!known.contains(r.pair().key())) count++;
        }
        return count;
    }

    private static void put(Map<String, Relationship> out, Binding a, Binding b, Level level) {
        CoexistencePair pair = CoexistencePair.safe(a.id(), b.id());
        if (pair == null) return;
        Relationship old = out.get(pair.key());
        if (old == null || old.level().ordinal() < level.ordinal()) {
            out.put(pair.key(), new Relationship(pair, level));
        }
    }

    /** Hides only confirmed relationships, then recomputes each entry from remaining pairs. */
    public static Result apply(List<Binding> bindings, Collection<CoexistencePair> confirmed) {
        Set<String> confirmedKeys = new HashSet<>();
        for (CoexistencePair pair : confirmed) confirmedKeys.add(pair.key());
        Map<String, Level> levels = new HashMap<>();
        List<Relationship> hidden = new ArrayList<>();
        for (Relationship relation : relationships(bindings)) {
            if (confirmedKeys.contains(relation.pair().key())) {
                hidden.add(relation);
                continue;
            }
            for (String id : List.of(relation.pair().firstId(), relation.pair().secondId())) {
                levels.merge(id, relation.level(), CoexistenceFilter::stronger);
            }
        }
        return new Result(levels, hidden);
    }

    private static Level stronger(Level a, Level b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }

    /** True when any key in the collection is a Ctrl/Shift/Alt/Win modifier. */
    public static boolean hasModifierKey(Collection<String> keys) {
        if (keys == null || keys.isEmpty()) return false;
        for (String key : keys) {
            if (key != null && isModifier(key)) return true;
        }
        return false;
    }

    private static boolean isModifier(String key) {
        return switch (key) {
            case "key.keyboard.left.control", "key.keyboard.right.control",
                    "key.keyboard.left.shift", "key.keyboard.right.shift",
                    "key.keyboard.left.alt", "key.keyboard.right.alt",
                    "key.keyboard.left.win", "key.keyboard.right.win" -> true;
            default -> false;
        };
    }

    /** Pure conflict-level filter: 0=All, 1=Hard, 2=Potential, 3=Soft. */
    public static boolean matchesLevelFilter(String levelTag, int mode) {
        if (mode == 1) return "HARD".equals(levelTag);
        if (mode == 2) return "POTENTIAL".equals(levelTag) || "POT".equals(levelTag);
        if (mode == 3) return "SOFT".equals(levelTag);
        return true;
    }
}

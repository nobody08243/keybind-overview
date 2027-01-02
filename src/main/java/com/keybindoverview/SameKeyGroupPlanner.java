package com.keybindoverview;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Pure same-key one-click grouping planner. Uses strict key + modifier matching and is idempotent. */
public final class SameKeyGroupPlanner {
    private SameKeyGroupPlanner() {}

    public record Entry(CoexistenceCatalogs.FunctionRef ref, String key, List<String> mods, String label) {
        public Entry(CoexistenceCatalogs.FunctionRef ref, String key, List<String> mods) {
            this(ref, key, mods, key == null ? "" : key);
        }
        public Entry {
            mods = mods == null ? List.of() : List.copyOf(mods);
            label = label == null || label.isBlank() ? (key == null ? "" : key) : label;
        }
    }

    public record Result(List<CoexistenceCatalogs.Group> groups, int skippedCovered) {
        public Result {
            groups = List.copyOf(groups);
        }
    }

    /**
     * Groups functions sharing exact primary key and modifier set into clusters of >=2.
     * A cluster already covered by an existing (or already planned) group is skipped, so a
     * second click never duplicates groups or members. Existing groups are never mutated.
     */
    public static Result plan(List<Entry> input, List<CoexistenceCatalogs.Group> existing,
                              String nameTemplate, String description) {
        List<GroupSeed> clusters = new ArrayList<>();
        Map<String, Entry> uniqueByRef = new LinkedHashMap<>();
        if (input != null) {
            for (Entry e : input) {
                if (e == null || e.ref() == null || !e.ref().valid() || CatalogGroupLayout.isUnboundKey(e.key())) continue;
                uniqueByRef.putIfAbsent(e.ref().key(), e);
            }
        }
        List<Entry> items = new ArrayList<>(uniqueByRef.values());
        boolean[] used = new boolean[items.size()];
        for (int i = 0; i < items.size(); i++) {
            if (used[i]) continue;
            used[i] = true;
            List<CoexistenceCatalogs.FunctionRef> refs = new ArrayList<>();
            refs.add(items.get(i).ref());
            Entry rep = items.get(i);
            for (int j = i + 1; j < items.size(); j++) {
                if (used[j]) continue;
                Entry other = items.get(j);
                if (CatalogGroupLayout.isExactSameKey(rep.key(), rep.mods(), other.key(), other.mods())) {
                    used[j] = true;
                    refs.add(other.ref());
                }
            }
            if (refs.size() >= 2) clusters.add(new GroupSeed(items.get(i).label(), refs));
        }

        List<CoexistenceCatalogs.Group> safeExisting = existing == null ? List.of() : existing;
        Set<String> usedIds = new HashSet<>();
        for (CoexistenceCatalogs.Group g : safeExisting) usedIds.add(g.id());
        List<CoexistenceCatalogs.Group> additions = new ArrayList<>();
        int skipped = 0;
        for (GroupSeed seed : clusters) {
            Set<String> refs = new HashSet<>();
            for (CoexistenceCatalogs.FunctionRef r : seed.refs()) refs.add(r.key());
            boolean covered = false;
            for (CoexistenceCatalogs.Group g : safeExisting) {
                if (CoexistenceGroupEdits.memberRefs(g).containsAll(refs)) { covered = true; break; }
            }
            if (!covered) {
                for (CoexistenceCatalogs.Group g : additions) {
                    if (CoexistenceGroupEdits.memberRefs(g).containsAll(refs)) { covered = true; break; }
                }
            }
            if (covered) { skipped++; continue; }
            String baseId = "g-sk-" + Integer.toHexString(seed.refs().get(0).key().hashCode()
                    ^ (seed.label() + refs).hashCode()).replace("-", "");
            String id = baseId;
            int n = 2;
            while (!usedIds.add(id)) id = baseId + "-" + (n++);
            String baseName = formatName(nameTemplate, seed.label());
            if (baseName.length() > 72) baseName = baseName.substring(0, 72);
            String name = uniqueName(baseName, safeExisting, additions);
            additions.add(new CoexistenceCatalogs.Group(id, name, description == null ? "" : description, seed.refs()));
        }
        return new Result(additions, skipped);
    }

    private record GroupSeed(String label, List<CoexistenceCatalogs.FunctionRef> refs) {}

    private static String formatName(String template, String label) {
        String t = CoexistenceCatalogs.cleanGroupName(template);
        if (t.isBlank()) t = "%s";
        if (!t.contains("%")) return t + " " + label;
        try { return CoexistenceCatalogs.cleanGroupName(String.format(Locale.ROOT, t, label)); }
        catch (RuntimeException e) { return t + " " + label; }
    }

    private static String uniqueName(String base, List<CoexistenceCatalogs.Group> a, List<CoexistenceCatalogs.Group> b) {
        String candidate = base;
        for (int n = 2; ; n++) {
            boolean taken = false;
            for (CoexistenceCatalogs.Group g : a) if (g.name().equalsIgnoreCase(candidate)) { taken = true; break; }
            if (!taken) for (CoexistenceCatalogs.Group g : b) if (g.name().equalsIgnoreCase(candidate)) { taken = true; break; }
            if (!taken) return candidate;
            String suffix = " (" + n + ")";
            String stem = base.length() > 72 - suffix.length() ? base.substring(0, 72 - suffix.length()) : base;
            candidate = stem + suffix;
        }
    }
}

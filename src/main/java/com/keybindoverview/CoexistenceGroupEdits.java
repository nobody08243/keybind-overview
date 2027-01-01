package com.keybindoverview;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Pure helpers for editing a chosen catalog's group list (unit-tested, no Minecraft classes). */
public final class CoexistenceGroupEdits {
    private CoexistenceGroupEdits() {}

        public static boolean sameMembers(CoexistenceCatalogs.Group a, CoexistenceCatalogs.Group b) {
        return memberRefs(a).equals(memberRefs(b));
    }

    public static java.util.Set<String> memberRefs(CoexistenceCatalogs.Group g) {
        java.util.Set<String> set = new java.util.HashSet<>();
        for (CoexistenceCatalogs.FunctionRef f : g.functions()) set.add(f.key());
        return set;
    }

    public static CoexistenceCatalogs.Catalog upsertGroup(CoexistenceCatalogs.Catalog catalog,
                                                           CoexistenceCatalogs.Group group) {
        List<CoexistenceCatalogs.Group> groups = new ArrayList<>();
        int matchIndex = -1;
        String targetName = group.name() == null ? "" : group.name().trim();
        for (int i = 0; i < catalog.groups().size(); i++) {
            CoexistenceCatalogs.Group existing = catalog.groups().get(i);
            boolean sameId = existing.id() != null && existing.id().equals(group.id());
            boolean sameName = !targetName.isEmpty() && existing.name() != null
                    && existing.name().trim().equalsIgnoreCase(targetName);
            if (sameId || sameName) { matchIndex = i; break; }
        }
        if (matchIndex >= 0) {
            for (int i = 0; i < catalog.groups().size(); i++) {
                CoexistenceCatalogs.Group e = catalog.groups().get(i);
                if (i == matchIndex) {
                    groups.add(new CoexistenceCatalogs.Group(e.id(), group.name(), group.description(), group.functions()));
                } else {
                    groups.add(e);
                }
            }
        } else {
            groups.addAll(catalog.groups());
            groups.add(group);
        }
        return new CoexistenceCatalogs.Catalog(catalog.id(), catalog.name(), catalog.author(),
                catalog.description(), catalog.enabled(), groups);
    }

    public static String newCatalogId(String existingIds) {
        String base = "catalog-" + Long.toString(System.currentTimeMillis(), 36).toLowerCase(java.util.Locale.ROOT);
        String candidate = base;
        int n = 2;
        while (existingIds != null && existingIds.contains(candidate)) {
            candidate = base + "-" + n++;
        }
        return candidate;
    }

    /** True when another group (different id) in this catalog already uses group.name ignoring case/trim. */
    public static boolean nameTakenByOther(CoexistenceCatalogs.Catalog catalog, CoexistenceCatalogs.Group group) {
        if (catalog == null || group == null || group.name() == null) return false;
        String target = group.name().trim();
        for (CoexistenceCatalogs.Group g : catalog.groups()) {
            if (g.id().equals(group.id())) continue;
            if (g.name() != null && g.name().trim().equalsIgnoreCase(target)) return true;
        }
        return false;
    }

    /** Appends a short id tag when another group in the same list has the same name. */
    public static String distinctGroupName(java.util.List<CoexistenceCatalogs.Group> all, CoexistenceCatalogs.Group g) {
        if (all == null || g == null) return g == null ? "" : g.name();
        String target = g.name() == null ? "" : g.name().trim();
        java.util.List<CoexistenceCatalogs.Group> same = new java.util.ArrayList<>();
        for (CoexistenceCatalogs.Group other : all) {
            String n = other.name() == null ? "" : other.name().trim();
            if (n.equalsIgnoreCase(target)) same.add(other);
        }
        if (same.size() <= 1) return g.name();
        int idx = 0;
        for (int i = 0; i < same.size(); i++) {
            if (java.util.Objects.equals(same.get(i).id(), g.id())) { idx = i; break; }
        }
        String gid = g.id() == null ? "" : g.id();
        String tail = gid.substring(Math.max(0, gid.length() - 4));
        return g.name() + " (#" + tail + (idx > 0 ? "-" + (idx + 1) : "") + ")";
    }
}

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
        for (int i = 0; i < catalog.groups().size(); i++) {
            CoexistenceCatalogs.Group existing = catalog.groups().get(i);
            if (existing.id().equals(group.id()) || sameMembers(existing, group)) { matchIndex = i; break; }
        }
        if (matchIndex >= 0) {
            for (int i = 0; i < catalog.groups().size(); i++) {
                CoexistenceCatalogs.Group e = catalog.groups().get(i);
                if (i == matchIndex) {
                    groups.add(new CoexistenceCatalogs.Group(e.id(), group.name(), group.description(), group.functions()));
                } else if (!sameMembers(e, group)) {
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
}

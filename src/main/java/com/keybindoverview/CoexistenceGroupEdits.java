package com.keybindoverview;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Pure helpers for editing a chosen catalog's group list (unit-tested, no Minecraft classes). */
public final class CoexistenceGroupEdits {
    private CoexistenceGroupEdits() {}

    public static CoexistenceCatalogs.Catalog upsertGroup(CoexistenceCatalogs.Catalog catalog,
                                                           CoexistenceCatalogs.Group group) {
        List<CoexistenceCatalogs.Group> next = new ArrayList<>();
        boolean replaced = false;
        for (CoexistenceCatalogs.Group existing : catalog.groups()) {
            if (existing.id().equals(group.id())) {
                next.add(group);
                replaced = true;
            } else {
                next.add(existing);
            }
        }
        if (!replaced) next.add(group);
        return new CoexistenceCatalogs.Catalog(catalog.id(), catalog.name(), catalog.author(),
                catalog.description(), catalog.enabled(), next);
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

package com.keybindoverview;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Pure protection rules and non-throwing group-edit results for coexistence deletion. */
public final class CoexistenceDeletion {
    /** Stable id of the built-in default coexistence catalog (also when saved as a personal file). */
    public static final String DEFAULT_CATALOG_ID = "local-coexistence";
    /** Two-click confirmation window for one-click delete-all. */
    public static final long CONFIRM_WINDOW_MS = 3000L;

    private CoexistenceDeletion() {}

    public static boolean confirmWindowActive(long armedAtMs, long nowMs) {
        return armedAtMs > 0L && nowMs >= armedAtMs && nowMs - armedAtMs < CONFIRM_WINDOW_MS;
    }

    public record DeleteSummary(int deleted, int skippedProtected) {
        public DeleteSummary {
            deleted = Math.max(0, deleted);
            skippedProtected = Math.max(0, skippedProtected);
        }
    }

    public record RemoveGroupsResult(CoexistenceCatalogs.Catalog catalog, int removed, int skippedProtected) {}

    public static boolean isDefaultCatalogId(String id) {
        return DEFAULT_CATALOG_ID.equals(id);
    }

    public static boolean isProtectedCatalog(CoexistenceCatalogs.Catalog catalog) {
        return catalog != null && isDefaultCatalogId(catalog.id());
    }

    public static boolean isProtectedView(CoexistenceCatalogs.View view) {
        return view != null && view.catalog() != null && isProtectedCatalog(view.catalog());
    }

    /** Removes a single custom group by id; unknown ids leave the catalog unchanged. */
    public static CoexistenceCatalogs.Catalog withoutGroup(CoexistenceCatalogs.Catalog catalog, String groupId) {
        if (catalog == null || groupId == null) return catalog;
        List<CoexistenceCatalogs.Group> next = new ArrayList<>();
        for (CoexistenceCatalogs.Group g : catalog.groups()) {
            if (!Objects.equals(g.id(), groupId)) next.add(g);
        }
        if (next.size() == catalog.groups().size()) return catalog;
        return new CoexistenceCatalogs.Catalog(catalog.id(), catalog.name(), catalog.author(),
                catalog.description(), catalog.enabled(), next);
    }

    /** Removes every non-protected group; protected group ids are skipped and counted. */
    public static RemoveGroupsResult withoutAllGroups(CoexistenceCatalogs.Catalog catalog,
                                                      Set<String> protectedGroupIds) {
        if (catalog == null) return null;
        List<CoexistenceCatalogs.Group> kept = new ArrayList<>();
        int removed = 0;
        int skipped = 0;
        for (CoexistenceCatalogs.Group g : catalog.groups()) {
            if (protectedGroupIds != null && protectedGroupIds.contains(g.id())) {
                kept.add(g);
                skipped++;
            } else {
                removed++;
            }
        }
        CoexistenceCatalogs.Catalog next = new CoexistenceCatalogs.Catalog(catalog.id(), catalog.name(),
                catalog.author(), catalog.description(), catalog.enabled(), kept);
        return new RemoveGroupsResult(next, removed, skipped);
    }
}

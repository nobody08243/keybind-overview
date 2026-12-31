package com.keybindoverview;

import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/** Runtime gateway. All parsing and filesystem behavior lives in the testable repository. */
public final class CoexistenceCatalogStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static CoexistenceCatalogRepository repository;

    private CoexistenceCatalogStore() {}

    public static synchronized void load() {
        // The packaged JSON is documentation only. New installs have no built-in coexistence groups.
        repository = new CoexistenceCatalogRepository(
                FabricLoader.getInstance().getConfigDir().resolve("keybind-overview"), List.of(), ModLanguage.get("gui.keybindoverview.default_catalog_name"));
        repository.load();
        for (CoexistenceCatalogs.View view : repository.views()) {
            if (view.error() != null) LOGGER.warn("Coexistence catalog ignored: {}", view.error());
        }
    }

    private static synchronized CoexistenceCatalogRepository repo() {
        if (repository == null) load();
        return repository;
    }

    public static final String QUICK_CATALOG_ID = "local-coexistence";

    public static boolean catalogEnabled(String id) {
        for (CoexistenceCatalogs.View v : repo().views()) {
            if (v.catalog() != null && v.catalog().id().equals(id)) return v.catalog().enabled();
        }
        return true;
    }

    public static void reload() { repo().load(); }
    public static List<CoexistenceCatalogs.View> views() { return repo().views(); }
    public static CoexistenceCatalogs.View find(String id) { return repo().find(id); }
    public static Path catalogDir() { return repo().catalogDir(); }
    public static Path exportDir() { return repo().exportDir(); }
    public static String lastError() { return repo().lastError(); }
    public static String lastErrorDetail() { return repo().lastErrorDetail(); }
    public static int errorCount() { return repo().errorCount(); }
    public static CoexistenceCatalogs.Catalog migrationTemplate(CoexistenceCatalogs.View view)
            throws CoexistenceCatalogs.SchemaException, java.io.IOException { return repo().migrationTemplate(view); }
    public static boolean saveNew(CoexistenceCatalogs.Catalog value) { return repo().saveNew(value); }
    public static boolean saveExisting(CoexistenceCatalogs.Catalog value) { return repo().saveExisting(value); }
    public static boolean setEnabled(String id, boolean enabled) { return repo().setEnabled(id, enabled); }
    public static boolean archive(String id) { return repo().archive(id); }
    public static Path export(String id) { return repo().export(id); }
    public static boolean importFile(Path source, boolean overwrite) { return repo().importFile(source, overwrite); }

    /**
     * Adds or updates a coexistence group directly inside the enabled personal quick catalog,
     * creating the catalog automatically if it does not exist yet.
     *
     * @return result containing the pre-change snapshot for undo, or null on failure
     */
    public static QuickSaveResult saveQuickGroup(CoexistenceCatalogs.Group group) {
        if (group == null || !group.usable()) return null;
        CoexistenceCatalogs.View existing = repo().find(QUICK_CATALOG_ID);
        CoexistenceCatalogs.Catalog before = existing != null ? existing.catalog() : null;
        boolean hadFile = existing != null && existing.file() != null;
        List<CoexistenceCatalogs.Group> groups = new java.util.ArrayList<>(
                before != null ? before.groups() : List.of());
        int replaced = -1;
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).id().equals(group.id())) {
                groups.set(i, group);
                replaced = i;
                break;
            }
        }
        if (replaced < 0) groups.add(group);
        CoexistenceCatalogs.Catalog updated = before != null
                ? new CoexistenceCatalogs.Catalog(before.id(), before.name(), before.author(),
                        before.description(), before.enabled(), groups)
                : new CoexistenceCatalogs.Catalog(QUICK_CATALOG_ID,
                        ModLanguage.get("gui.keybindoverview.quick_catalog_name"),
                        "", ModLanguage.get("gui.keybindoverview.quick_catalog_desc"),
                        true, groups);
        boolean ok = before == null ? repo().saveNew(updated) : repo().saveExisting(updated);
        if (!ok) return null;
        return new QuickSaveResult(QUICK_CATALOG_ID, before, hadFile);
    }

    public record QuickSaveResult(String catalogId, CoexistenceCatalogs.Catalog before, boolean beforePersonal) {}

    public static Set<CoexistencePair> confirmedPairs(Collection<CoexistenceFilter.Binding> bindings) {
        return CoexistenceCatalogs.mergePairs(CoexistenceStore.confirmedPairs(),
                CoexistenceCatalogs.activePairs(repo().activeCatalogs(), bindings));
    }
}

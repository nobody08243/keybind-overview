package com.keybindoverview;

import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Runtime gateway. All parsing and filesystem behavior lives in the testable repository. */
public final class CoexistenceCatalogStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> WARNED_BROKEN_CATALOGS = new HashSet<>();
    private static CoexistenceCatalogRepository repository;

    private CoexistenceCatalogStore() {}

    public static synchronized void load() {
        repository = new CoexistenceCatalogRepository(
                FabricLoader.getInstance().getConfigDir().resolve("keybind-overview"),
                List.of(DefaultCoexistenceCatalog.catalog()),
                ModLanguage.get("gui.keybindoverview.default_catalog_name"));
        sessionDefaultArchived = KeybindColors.isDefaultCatalogSuppressed();
        repository.setSuppressDefaultCatalog(sessionDefaultArchived);
        repository.load();
        Path configDir = FabricLoader.getInstance().getConfigDir();
        for (CoexistenceCatalogs.View view : repository.views()) {
            if (view.error() != null) {
                String warnKey = view.file() != null
                        ? view.file().toAbsolutePath().normalize().toString() : String.valueOf(view.error());
                if (WARNED_BROKEN_CATALOGS.add(warnKey)) {
                    LOGGER.warn("Coexistence catalog ignored: {} ({})",
                            CatalogErrorText.relativeConfigPath(view.file(), configDir), view.error());
                }
            }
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

    /** Normal restore/reset flow: clear persisted default-catalog suppression and reload. */
    public static void clearDefaultCatalogSuppression() {
        sessionDefaultArchived = false;
        KeybindColors.setDefaultCatalogSuppressed(false);
        repo().setSuppressDefaultCatalog(false);
        repo().load();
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
        public static Path export(String id) { return repo().export(id); }
    public static boolean importFile(Path source, boolean overwrite) { return repo().importFile(source, overwrite); }

    /**
     * Adds or updates a coexistence group directly inside the enabled personal quick catalog,
     * creating the catalog automatically if it does not exist yet.
     *
     * @return result containing the pre-change snapshot for undo, or null on failure
     */
    private static String lastQuickError;
    public static String lastQuickError() { return lastQuickError; }
    public static QuickSaveResult saveQuickGroup(CoexistenceCatalogs.Group group) {
        lastQuickError = null;
        if (group == null || !group.usable()) return null;
        CoexistenceCatalogs.View existing = repo().find(QUICK_CATALOG_ID);
        CoexistenceCatalogs.Catalog before = existing != null ? existing.catalog() : null;
        boolean hadFile = existing != null && existing.file() != null;
        if (before != null && CoexistenceGroupEdits.nameTakenByOther(before, group)) { lastQuickError = "group_name_exists"; return null; }
        List<CoexistenceCatalogs.Group> groups = CoexistenceGroupEdits.upsertGroup(before != null ? before : new CoexistenceCatalogs.Catalog(QUICK_CATALOG_ID, "", "", "", true, List.of()), group).groups();
        CoexistenceCatalogs.Catalog updated = before != null
                ? new CoexistenceCatalogs.Catalog(before.id(), before.name(), before.author(),
                        before.description(), before.enabled(), groups)
                : new CoexistenceCatalogs.Catalog(QUICK_CATALOG_ID,
                        ModLanguage.get("gui.keybindoverview.quick_catalog_name"),
                        "", ModLanguage.get("gui.keybindoverview.quick_catalog_desc"),
                        true, groups);
        boolean ok = before == null ? repo().saveNew(updated) : repo().saveExisting(updated);
        if (!ok) return null;
        if (sessionDefaultArchived || repo().isSuppressDefaultCatalog()) {
            sessionDefaultArchived = false;
            KeybindColors.setDefaultCatalogSuppressed(false);
            repo().setSuppressDefaultCatalog(false);
        }
        return new QuickSaveResult(QUICK_CATALOG_ID, before, hadFile);
    }

    public record QuickSaveResult(String catalogId, CoexistenceCatalogs.Catalog before, boolean beforePersonal) {}

    public static Set<CoexistencePair> confirmedPairs(Collection<CoexistenceFilter.Binding> bindings) {
        return CoexistenceCatalogs.mergePairs(CoexistenceStore.confirmedPairs(),
                CoexistenceCatalogs.activePairs(repo().activeCatalogs(), bindings));
    }

    private static boolean sessionDefaultArchived = false;

    static boolean isDefaultSuppressed() {
        return sessionDefaultArchived || repo().isSuppressDefaultCatalog();
    }

    public static void clearDefaultSuppression() {
        sessionDefaultArchived = false;
        KeybindColors.setDefaultCatalogSuppressed(false);
        repo().setSuppressDefaultCatalog(false);
    }



    public record DefaultRestoreResult(boolean ok, boolean alreadyDefault, String reason) {}

    public static boolean isDefaultBrokenOnDisk() {
        java.nio.file.Path target = repo().catalogDir().resolve(CoexistenceCatalogs.safeFileName(QUICK_CATALOG_ID));
        if (!java.nio.file.Files.isRegularFile(target)) return false;
        try { return !DefaultCatalogRepair.isHealthyCatalogJson(java.nio.file.Files.readString(target, java.nio.charset.StandardCharsets.UTF_8), QUICK_CATALOG_ID); }
        catch (Exception e) { return true; }
    }

    /** Saves the fresh default to disk first; memory suppression flags only change after a successful write. */
    private static DefaultCatalogRepair.RepairResult lastRepair;
    public static DefaultCatalogRepair.RepairResult lastRepair() { return lastRepair; }

    /**
     * Resets the default catalog content back to the built-in 29 groups.
     * Healthy files are backed up then atomically overwritten via saveExisting; broken files go through
     * DefaultCatalogRepair (.corrupt-*.bak rename + atomic rebuild). Never deletes the default catalog.
     */
    public static DefaultRestoreResult restoreDefaultCatalog() {
        lastRepair = null;
        java.nio.file.Path target = repo().catalogDir().resolve(CoexistenceCatalogs.safeFileName(QUICK_CATALOG_ID));
        boolean suppressed = sessionDefaultArchived || repo().isSuppressDefaultCatalog();
        if (isDefaultBrokenOnDisk()) {
            DefaultCatalogRepair.RepairResult rr = DefaultCatalogRepair.repair(target, backupDir(), DefaultCoexistenceCatalog.defaultJson());
            lastRepair = rr;
            if (!rr.ok()) return new DefaultRestoreResult(false, false, rr.error() == null ? "io" : rr.error());
            clearDefaultSuppression();
            reload();
            return new DefaultRestoreResult(true, false, null);
        }
        CoexistenceCatalogs.View cur = repo().find(QUICK_CATALOG_ID);
        if (DefaultCoexistenceCatalog.isHealthyDefault(false, suppressed, cur != null ? cur.catalog() : null)) {
            clearDefaultSuppression();
            reload();
            return new DefaultRestoreResult(true, true, null);
        }
        CoexistenceCatalogs.Catalog def = DefaultCoexistenceCatalog.catalog();
        if (!saveExisting(def)) {
            String reason = repo().lastErrorDetail() != null ? repo().lastErrorDetail() : repo().lastError();
            return new DefaultRestoreResult(false, false, reason == null ? "io" : reason);
        }
        clearDefaultSuppression();
        reload();
        return new DefaultRestoreResult(true, false, null);
    }
    /**
     * Shared default-catalog undo snapshot core (called by KeybindOverviewScreen.CatalogUndo).
     * Restores the exact before snapshot (groups and name) when present; resets to built-in when before is null.
     */
    public static boolean restoreDefaultUndoSnapshot(CoexistenceCatalogs.Catalog before, boolean beforePersonal) {
        clearDefaultSuppression();
        return repo().restoreCatalogSnapshot(before, beforePersonal);
    }

    /** Moves a broken custom catalog file into backups (never deletes content, never touches default). */
    public static java.nio.file.Path archiveBrokenCatalogFile(java.nio.file.Path file) {
        return repo().archiveBrokenFile(file);
    }

    public static void suppressDefaultCatalog() {
        sessionDefaultArchived = true;
        KeybindColors.setDefaultCatalogSuppressed(true);
        repo().setSuppressDefaultCatalog(true);
        repo().load();
    }

    public static boolean isDefaultBrokenView(CoexistenceCatalogs.View v) {
        if (v == null || v.file() == null) return false;
        String expected = CoexistenceCatalogs.safeFileName(QUICK_CATALOG_ID);
        if (!expected.equals(v.file().getFileName().toString())) return false;
        if (v.catalog() == null) return true;
        try { return !DefaultCatalogRepair.isHealthyCatalogJson(java.nio.file.Files.readString(v.file(), java.nio.charset.StandardCharsets.UTF_8), QUICK_CATALOG_ID); }
        catch (Exception e) { return false; }
    }

        public static DefaultCatalogRepair.RepairResult repairDefaultCatalog() {
        java.nio.file.Path target = repo().catalogDir().resolve(CoexistenceCatalogs.safeFileName(QUICK_CATALOG_ID));
        lastRepair = null;
        DefaultCatalogRepair.RepairResult r = DefaultCatalogRepair.repair(target, backupDir(), DefaultCoexistenceCatalog.defaultJson());
        lastRepair = r;
        if (r.ok()) { clearDefaultSuppression(); reload(); }
        return r;
    }

    public static Path archiveBrokenFile(Path sourceFile) { return repo().archiveBrokenFile(sourceFile); }
    public static Path backupDir() { return repo().backupDir(); }

    public static boolean archive(String id) {
        if (CoexistenceDeletion.isDefaultCatalogId(id)) {
            repo().archive(id);
            return false;
        }
        return repo().archive(id);
    }

    public static CoexistenceDeletion.DeleteSummary archiveAllCustom() {
        return repo().archiveAllCustom();
    }

    /** Restores a full catalog snapshot for local undo without duplicating an existing entry. */
    public static boolean restoreCatalogSnapshot(CoexistenceCatalogs.Catalog catalog) {
        if (catalog == null) return false;
        CoexistenceCatalogs.View cur = find(catalog.id());
        return cur == null ? repo().saveNew(catalog) : repo().saveExisting(catalog);
    }
}
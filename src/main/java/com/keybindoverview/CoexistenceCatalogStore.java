package com.keybindoverview;

import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/** Runtime gateway. All parsing and filesystem behavior lives in the testable repository. */
public final class CoexistenceCatalogStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String EXAMPLE = "/assets/keybindoverview/coexistence-catalog-example.json";
    private static CoexistenceCatalogRepository repository;

    private CoexistenceCatalogStore() {}

    public static synchronized void load() {
        List<CoexistenceCatalogs.Catalog> builtIns = List.of();
        try (InputStream in = CoexistenceCatalogStore.class.getResourceAsStream(EXAMPLE)) {
            if (in != null) builtIns = List.of(CoexistenceCatalogs.parse(new String(in.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception e) {
            LOGGER.error("Invalid packaged coexistence catalog example", e);
        }
        repository = new CoexistenceCatalogRepository(
                FabricLoader.getInstance().getConfigDir().resolve("keybind-overview"), builtIns);
        repository.load();
        for (CoexistenceCatalogs.View view : repository.views()) {
            if (view.error() != null) LOGGER.warn("Coexistence catalog ignored: {}", view.error());
        }
    }

    private static synchronized CoexistenceCatalogRepository repo() {
        if (repository == null) load();
        return repository;
    }

    public static void reload() { repo().load(); }
    public static List<CoexistenceCatalogs.View> views() { return repo().views(); }
    public static CoexistenceCatalogs.View find(String id) { return repo().find(id); }
    public static Path catalogDir() { return repo().catalogDir(); }
    public static Path exportDir() { return repo().exportDir(); }
    public static String lastError() { return repo().lastError(); }
    public static String lastErrorDetail() { return repo().lastErrorDetail(); }
    public static int errorCount() { return repo().errorCount(); }
    public static boolean saveNew(CoexistenceCatalogs.Catalog value) { return repo().saveNew(value); }
    public static boolean saveExisting(CoexistenceCatalogs.Catalog value) { return repo().saveExisting(value); }
    public static boolean setEnabled(String id, boolean enabled) { return repo().setEnabled(id, enabled); }
    public static boolean archive(String id) { return repo().archive(id); }
    public static Path export(String id) { return repo().export(id); }
    public static boolean importFile(Path source, boolean overwrite) { return repo().importFile(source, overwrite); }

    public static Set<CoexistencePair> confirmedPairs(Collection<CoexistenceFilter.Binding> bindings) {
        return CoexistenceCatalogs.mergePairs(CoexistenceStore.confirmedPairs(),
                CoexistenceCatalogs.activePairs(repo().activeCatalogs(), bindings));
    }
}

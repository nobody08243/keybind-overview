package com.keybindoverview;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Filesystem implementation, deliberately independent of Minecraft for complete JVM tests. */
public final class CoexistenceCatalogRepository {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Path root;
    private final List<CoexistenceCatalogs.Catalog> builtIns;
    private List<CoexistenceCatalogs.View> views = List.of();
    private String lastError;
    private String lastErrorDetail;

    private final String defaultCatalogName;

    public CoexistenceCatalogRepository(Path root, List<CoexistenceCatalogs.Catalog> builtIns) {
        this(root, builtIns, "Default Coexistence Catalog");
    }

    public CoexistenceCatalogRepository(Path root, List<CoexistenceCatalogs.Catalog> builtIns, String defaultCatalogName) {
        this.root = root;
        this.builtIns = List.copyOf(builtIns);
        this.defaultCatalogName = defaultCatalogName == null || defaultCatalogName.isBlank()
                ? "Default Coexistence Catalog" : defaultCatalogName;
    }

    private boolean suppressDefaultCatalog = false;
    public void setSuppressDefaultCatalog(boolean value) { this.suppressDefaultCatalog = value; }
    public boolean isSuppressDefaultCatalog() { return suppressDefaultCatalog; }

    public Path catalogDir() { return root.resolve("coexistence").resolve("catalogs"); }
    public Path backupDir() { return root.resolve("coexistence").resolve("backups"); }
    public Path exportDir() { return root.resolve("coexistence").resolve("exports"); }
    public List<CoexistenceCatalogs.View> views() { return views; }
    public String lastError() { return lastError; }
    public String lastErrorDetail() { return lastErrorDetail; }

    public synchronized void load() {
        clearError();
        List<CoexistenceCatalogs.View> loaded = new ArrayList<>();
        Map<String, CoexistenceCatalogs.View> byId = new LinkedHashMap<>();
        for (CoexistenceCatalogs.Catalog builtIn : builtIns) {
            CoexistenceCatalogs.View view = new CoexistenceCatalogs.View(builtIn, null, true, false, null);
            byId.put(builtIn.id(), view);
        }
        boolean anyCatalogFile = false;
        try {
            if (Files.isDirectory(catalogDir())) try (var stream = Files.list(catalogDir())) {
                // Count JSON files before parsing so any existing catalog suppresses the default fallback.
            }
        } catch (IOException ignored) { }
        try {
            if (Files.isDirectory(catalogDir())) try (var stream = Files.list(catalogDir())) {
                for (Path f : stream.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().toLowerCase().endsWith(".json")).toList()) {
                    anyCatalogFile = true;
                    break;
                }
            }
        } catch (IOException ignored) { }
        try {
            if (Files.isDirectory(catalogDir())) try (var stream = Files.list(catalogDir())) {
                for (Path file : stream.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".json"))
                        .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList()) {
                    try {
                        if (!CoexistenceCatalogs.isSizeAllowed(Files.size(file))) throw new CoexistenceCatalogs.SchemaException("Catalog file exceeds 8 MB size limit");
            CoexistenceCatalogs.Catalog catalog = CoexistenceCatalogs.parse(
                                JsonFileLimits.readJsonWithLimit(file, JsonFileLimits.DEFAULT_MAX_BYTES));
                        CoexistenceCatalogs.View old = byId.putIfAbsent(catalog.id(),
                                new CoexistenceCatalogs.View(catalog, file, false, false, null));
                        if (old != null && old.builtIn() && old.file() == null) {
                            byId.put(catalog.id(), new CoexistenceCatalogs.View(catalog, file, true, true, null));
                        } else if (old != null) {
                            loaded.add(new CoexistenceCatalogs.View(null, file, false, false,
                                    "Duplicate catalog id '" + catalog.id() + "'"));
                        }
                    } catch (Exception e) {
                        loaded.add(new CoexistenceCatalogs.View(null, file, false, false,
                                CatalogErrorText.cleanDetail(e instanceof CoexistenceCatalogs.SchemaException ? e.getMessage() : null)));
                    }
                }
            }
        } catch (IOException e) {
            error("io", String.valueOf(catalogDir().getFileName()));
        }
        loaded.addAll(byId.values());
        if (loaded.stream().noneMatch(v -> v.catalog() != null || v.legacy()) && !suppressDefaultCatalog) {
            CoexistenceCatalogs.Catalog def = new CoexistenceCatalogs.Catalog(
                    "local-coexistence", defaultCatalogName, "", "", true, List.of());
            loaded.add(new CoexistenceCatalogs.View(def, null, false, false, null));
        }
        loaded.sort(Comparator.comparing(CoexistenceCatalogs.View::displayName, String.CASE_INSENSITIVE_ORDER));
        views = List.copyOf(loaded);
    }

    public synchronized List<CoexistenceCatalogs.Catalog> activeCatalogs() {
        return views.stream().filter(CoexistenceCatalogs.View::valid)
                .map(CoexistenceCatalogs.View::catalog)
                .filter(CoexistenceCatalogs.Catalog::enabled).toList();
    }

    /** Unsaved disabled v2 metadata copy; the legacy file is never modified or removed. */
    public synchronized CoexistenceCatalogs.Catalog migrationTemplate(CoexistenceCatalogs.View view)
            throws CoexistenceCatalogs.SchemaException, IOException {
        if (view == null || !view.legacy() || view.file() == null) {
            throw new CoexistenceCatalogs.SchemaException("Not a legacy catalog file");
        }
        String fallback = view.file().getFileName().toString().replaceFirst("\\.json$", "");
        return CoexistenceCatalogs.legacyTemplate(JsonFileLimits.readJsonWithLimit(view.file(), JsonFileLimits.DEFAULT_MAX_BYTES), fallback);
    }

    public synchronized CoexistenceCatalogs.View find(String id) {
        String normalized = CoexistenceCatalogs.normalizeModId(id);
        return views.stream().filter(v -> v.catalog() != null && v.catalog().id().equals(normalized))
                .findFirst().orElse(null);
    }

    public synchronized boolean saveNew(CoexistenceCatalogs.Catalog catalog) {
        clearError();
        CoexistenceCatalogs.View existing = find(catalog.id());
        if (existing != null && (existing.file() != null || existing.builtIn()))
            return error("exists", "Catalog already exists: " + catalog.id());
        return write(catalog, catalogDir().resolve(CoexistenceCatalogs.safeFileName(catalog.id())), false);
    }
    /** Saving a built-in creates a personal override; its packaged resource is never written. */
    public synchronized boolean saveExisting(CoexistenceCatalogs.Catalog catalog) {
        clearError();
        CoexistenceCatalogs.View current = find(catalog.id());
        if (current == null) return error("missing", "Unknown catalog: " + catalog.id());
        Path target = current.file() != null ? current.file()
                : catalogDir().resolve(CoexistenceCatalogs.safeFileName(catalog.id()));
        return write(catalog, target, true);
    }

    public synchronized boolean setEnabled(String id, boolean enabled) {
        CoexistenceCatalogs.View current = find(id);
        if (current == null || !current.valid()) return error("missing", "Catalog is not valid: " + id);
        return saveExisting(current.catalog().enabled(enabled));
    }

    /** Moves a personal file into backups. Built-in restoration never deletes the backup. */
    public synchronized boolean archive(String id) {
        clearError();
        CoexistenceCatalogs.View current = find(id);
        if (current == null || current.file() == null) return error("missing", "No personal file for: " + id);
        try {
            Files.createDirectories(backupDir());
            Path target = unique(backupDir(), current.file().getFileName().toString());
            Files.move(current.file(), target);
            if ("local-coexistence".equals(id)) suppressDefaultCatalog = true;
            load();
            return true;
        } catch (Exception e) {
            return error("io", String.valueOf(current.file().getFileName()) + ": " + e.getMessage());
        }
    }

    /**
     * File-level archive for broken catalog rows whose catalog() object failed to parse.
     * Moves the .json into the exact same backupDir() as normal archive() (never deletes content).
     */
    public synchronized Path archiveBrokenFile(Path sourceFile) {
        clearError();
        if (sourceFile == null || !Files.isRegularFile(sourceFile)) {
            error("missing", "No personal file for broken catalog row");
            return null;
        }
        try {
            Files.createDirectories(backupDir());
            Path target = unique(backupDir(), sourceFile.getFileName().toString());
            Files.move(sourceFile, target);
            load();
            return target;
        } catch (Exception e) {
            error("io", sourceFile.getFileName() + ": " + e.getMessage());
            return null;
        }
    }
    public synchronized Path export(String id) {
        clearError();
        CoexistenceCatalogs.View current = find(id);
        if (current == null || !current.valid()) {
            error("missing", "Catalog is not valid: " + id);
            return null;
        }
        try {
            Files.createDirectories(exportDir());
            Path out = unique(exportDir(), CoexistenceCatalogs.safeFileName(current.catalog().id()));
            writeAtomic(out, CoexistenceCatalogs.write(current.catalog()), false);
            return out;
        } catch (Exception e) {
            error("io", id + ": " + e.getMessage());
            return null;
        }
    }

    /** Strict parse before any destination write. Conflict requires a second explicit call. */
    public synchronized boolean importFile(Path source, boolean overwrite) {
        clearError();
        try {
            if (source == null || !Files.isRegularFile(source)) return error("missing", source == null ? "" : String.valueOf(source.getFileName()));
            if (!CoexistenceCatalogs.isSizeAllowed(Files.size(source))) { lastError = "parse"; lastErrorDetail = source.getFileName() + ": exceeds size limit"; return false; } CoexistenceCatalogs.Catalog imported = CoexistenceCatalogs.parse(
                    JsonFileLimits.readJsonWithLimit(source, JsonFileLimits.IMPORT_MAX_BYTES));
            CoexistenceCatalogs.View current = find(imported.id());
            if (current != null && !overwrite) {
                Path existing = current.file() != null ? current.file()
                        : catalogDir().resolve(CoexistenceCatalogs.safeFileName(imported.id()));
                if (!source.toAbsolutePath().normalize().equals(existing.toAbsolutePath().normalize())) {
                    return error("exists", "Catalog already exists: " + imported.id());
                }
            }
            Path target = current != null && current.file() != null ? current.file()
                    : catalogDir().resolve(CoexistenceCatalogs.safeFileName(imported.id()));
            if (source.toAbsolutePath().normalize().equals(target.toAbsolutePath().normalize())) {
                load();
                return true;
            }
            return write(imported, target, true);
        } catch (JsonFileLimits.SizeLimitException e) {
            return error("parse", source.getFileName() + ": exceeds size limit");
        } catch (JsonFileLimits.DepthLimitException e) {
            return error("parse", source.getFileName() + ": exceeds depth limit");
        } catch (CoexistenceCatalogs.SchemaException e) {
            String m = e.getMessage();
            if (m != null && (m.contains("Nesting limit") || m.contains("exceeds depth limit"))) {
                return error("parse", source.getFileName() + ": exceeds depth limit");
            }
            return error("parse", source.getFileName() + ": " + m);
        } catch (Exception e) {
            return error("io", String.valueOf(source.getFileName()));
        }
    }

    public int errorCount() {
        return (int) views.stream().filter(v -> v.error() != null).count();
    }

    private boolean write(CoexistenceCatalogs.Catalog catalog, Path target, boolean replace) {
        try {
            Files.createDirectories(catalogDir());
            if (Files.exists(target)) {
                if (!replace) return error("exists", String.valueOf(target.getFileName()));
                backup(target);
            }
            writeAtomic(target, CoexistenceCatalogs.write(catalog), replace);
            load();
            clearError();
            return true;
        } catch (IllegalArgumentException e) {
            return error("type", String.valueOf(target.getFileName()));
        } catch (Exception e) {
            return error("io", String.valueOf(target.getFileName()));
        }
    }

    private void writeAtomic(Path target, String json, boolean replace) throws IOException {
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, json, StandardCharsets.UTF_8);
        try {
            if (replace) {
                try {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                try { Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException e) { Files.move(tmp, target); }
            }
        } finally {
            if (Files.exists(tmp)) Files.deleteIfExists(tmp);
        }
    }

    private void backup(Path source) throws IOException {
        Files.createDirectories(backupDir());
        Files.copy(source, unique(backupDir(), source.getFileName().toString()));
    }

    private Path unique(Path dir, String fileName) {
        return unique(dir, fileName, "-" + STAMP.format(LocalDateTime.now()));
    }

    Path unique(Path dir, String fileName, String suffix) {
        int dot = fileName.lastIndexOf('.');
        String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
        String ext = dot > 0 ? fileName.substring(dot) : ".json";
        Path out = dir.resolve(stem + suffix + ext);
        int n = 1;
        while (Files.exists(out)) {
            out = dir.resolve(stem + suffix + "-" + n++ + ext);
        }
        return out;
    }

    private void clearError() { lastError = null; lastErrorDetail = null; }
    private boolean error(String code, String detail) {
        lastError = code;
        lastErrorDetail = detail;
        return false;
    }
}

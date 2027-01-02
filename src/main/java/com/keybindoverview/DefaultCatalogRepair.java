package com.keybindoverview;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Self-rescue for a corrupt default catalog file: rename-only archive plus atomic rebuild. Never deletes. */
public final class DefaultCatalogRepair {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    public record RepairResult(boolean ok, String error, Path archiveFile, Path originalFile) {}
    private DefaultCatalogRepair() {}

    public static boolean isHealthyCatalogJson(String text) {
        return isHealthyCatalogJson(text, null);
    }

    /** Full v2 schema + optional expected catalog id check; user-added/removed groups stay healthy. */
    public static boolean isHealthyCatalogJson(String text, String expectedId) {
        try {
            var el = JsonParser.parseString(text == null ? "" : text);
            if (!el.isJsonObject()) return false;
            var o = el.getAsJsonObject();
            if (!o.has("schemaVersion") || !o.get("schemaVersion").isJsonPrimitive() || o.get("schemaVersion").getAsInt() != 2) return false;
            if (!o.has("id") || !o.get("id").isJsonPrimitive()) return false;
            String id = o.get("id").getAsString();
            if (!CoexistenceCatalogs.validId(id)) return false;
            if (expectedId != null && !expectedId.equals(id)) return false;
            if (o.has("name") && !o.get("name").isJsonPrimitive()) return false;
            if (o.has("groups") && !o.get("groups").isJsonArray()) return false;
            return true;
        } catch (Throwable t) { return false; }
    }

    public static RepairResult repair(Path originalFile, Path archiveDir, String defaultJson) {
        if (originalFile == null || !Files.isRegularFile(originalFile)) return new RepairResult(false, "missing", null, originalFile);
        String raw;
        try { raw = Files.readString(originalFile, StandardCharsets.UTF_8); }
        catch (IOException e) { return new RepairResult(false, "io", null, originalFile); }
        if (isHealthyCatalogJson(raw)) return new RepairResult(false, "healthy", null, originalFile);
        if (!isHealthyCatalogJson(defaultJson)) return new RepairResult(false, "parse", null, originalFile);
        Path archive = uniqueArchive(originalFile, archiveDir, ".corrupt-");
        try {
            Files.createDirectories(archive.getParent());
            moveNoReplace(originalFile, archive);
            try {
                JsonFileLimits.writeStringAtomically(originalFile, defaultJson, false);
                if (!isHealthyCatalogJson(Files.readString(originalFile, StandardCharsets.UTF_8))) throw new IOException("unreadable");
            } catch (Throwable writeFail) {
                if (!Files.exists(originalFile)) moveNoReplace(archive, originalFile);
                return new RepairResult(false, "io", null, originalFile);
            }
            return new RepairResult(true, null, archive, originalFile);
        } catch (Exception e) {
            return new RepairResult(false, "io", null, originalFile);
        }
    }

    /** Restores the archived corrupt bytes to the original name without overwriting or deleting anything. */
    public static String undoRepair(Path archiveFile, Path originalFile, Path displaceDir) {
        if (archiveFile == null || originalFile == null || !Files.isRegularFile(archiveFile)) return "missing";
        Path displaced = null;
        try {
            if (Files.exists(originalFile)) {
                displaced = uniqueArchive(originalFile, displaceDir, ".pre-undo-");
                Files.createDirectories(displaced.getParent());
                moveNoReplace(originalFile, displaced);
            }
            try { moveNoReplace(archiveFile, originalFile); }
            catch (Exception moveFail) {
                if (displaced != null && !Files.exists(originalFile)) try { moveNoReplace(displaced, originalFile); } catch (Exception ignored) {}
                return "io";
            }
            return null;
        } catch (Exception e) { return "io"; }
    }

    private static Path uniqueArchive(Path originalFile, Path dir, String marker) {
        String base = originalFile.getFileName().toString();
        String stamp = LocalDateTime.now().format(STAMP);
        Path candidate = dir.resolve(base + marker + stamp + ".bak");
        int i = 1;
        while (Files.exists(candidate)) candidate = dir.resolve(base + marker + stamp + "-" + (i++) + ".bak");
        return candidate;
    }

    private static void moveNoReplace(Path from, Path to) throws IOException {
        try { Files.move(from, to, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e) { Files.move(from, to); }
    }
}
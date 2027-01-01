package com.keybindoverview;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Pure read-only statistics and path-safety helpers for coexistence backups.
 * Never deletes, modifies, or follows symlinks.
 */
public final class BackupStats {
    public record Snapshot(int fileCount, long totalBytes, boolean readable) {
        public static Snapshot empty(boolean readable) {
            return new Snapshot(0, 0L, readable);
        }
    }

    private BackupStats() {}

    /** Scans direct regular non-symlink files inside {@code backupDir} without modifying disk state. */
    public static Snapshot scan(Path backupDir) {
        if (backupDir == null || !Files.exists(backupDir, LinkOption.NOFOLLOW_LINKS)) {
            return Snapshot.empty(true);
        }
        if (!Files.isDirectory(backupDir, LinkOption.NOFOLLOW_LINKS)) {
            return Snapshot.empty(false);
        }
        int count = 0;
        long total = 0L;
        try (Stream<Path> stream = Files.list(backupDir)) {
            for (Path entry : stream.toList()) {
                if (Files.isSymbolicLink(entry)) continue;
                if (!Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) continue;
                try {
                    long sz = Files.size(entry);
                    if (sz >= 0) total += sz;
                    count++;
                } catch (IOException ignored) {
                }
            }
            return new Snapshot(count, total, true);
        } catch (IOException e) {
            return Snapshot.empty(false);
        }
    }

    /** Formats a byte count into a compact human-readable label (B / KB / MB / GB). */
    public static String formatBytes(long bytes) {
        long safe = Math.max(0L, bytes);
        if (safe < 1024L) return safe + " B";
        if (safe < 1024L * 1024L) return String.format(Locale.ROOT, "%.1f KB", safe / 1024.0);
        if (safe < 1024L * 1024L * 1024L) return String.format(Locale.ROOT, "%.2f MB", safe / (1024.0 * 1024.0));
        return String.format(Locale.ROOT, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0));
    }

    /**
     * Rejects path traversal ({@code ..}), symlinks, directories, or entries outside
     * the canonical {@code backupDir}. Pure defensive guard; no deletion occurs here.
     */
    public static boolean isSafeDirectBackupFile(Path backupDir, Path candidate) {
        if (backupDir == null || candidate == null) return false;
        String raw = candidate.toString();
        if (raw.contains("..")) return false;
        try {
            if (Files.isSymbolicLink(candidate)) return false;
            if (!Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) return false;
            Path realDir = backupDir.toRealPath(LinkOption.NOFOLLOW_LINKS);
            Path realFile = candidate.toRealPath(LinkOption.NOFOLLOW_LINKS);
            Path parent = realFile.getParent();
            return parent != null && parent.equals(realDir) && realFile.startsWith(realDir);
        } catch (IOException e) {
            return false;
        }
    }
}

package com.keybindoverview;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BackupStatsTest {
    @TempDir Path temp;

    @Test
    void scansRegularFilesOnlyAndReturnsReadableTotals() throws Exception {
        Path backups = temp.resolve("backups");
        Files.createDirectories(backups);
        Files.write(backups.resolve("a.json"), new byte[120]);
        Files.write(backups.resolve("b.json"), new byte[2048]);
        Files.createDirectories(backups.resolve("nested"));
        Files.write(backups.resolve("nested").resolve("ignored.json"), new byte[500]);

        BackupStats.Snapshot snap = BackupStats.scan(backups);
        assertTrue(snap.readable());
        assertEquals(2, snap.fileCount());
        assertEquals(2168L, snap.totalBytes());
    }

    @Test
    void missingDirectoryReturnsEmptyReadableSnapshot() {
        BackupStats.Snapshot snap = BackupStats.scan(temp.resolve("absent"));
        assertTrue(snap.readable());
        assertEquals(0, snap.fileCount());
        assertEquals(0L, snap.totalBytes());
    }

    @Test
    void formatsHumanReadableSizes() {
        assertEquals("0 B", BackupStats.formatBytes(-5));
        assertEquals("512 B", BackupStats.formatBytes(512));
        assertEquals("1.0 KB", BackupStats.formatBytes(1024));
        assertEquals("1.00 MB", BackupStats.formatBytes(1024L * 1024L));
    }

    @Test
    void safeBackupGuardRejectsTraversalAndOutsideFiles() throws Exception {
        Path backups = temp.resolve("backups");
        Files.createDirectories(backups);
        Path inside = backups.resolve("keep.json");
        Path outside = temp.resolve("outside.json");
        Files.writeString(inside, "{}");
        Files.writeString(outside, "{}");

        assertTrue(BackupStats.isSafeDirectBackupFile(backups, inside));
        assertFalse(BackupStats.isSafeDirectBackupFile(backups, outside));
        assertFalse(BackupStats.isSafeDirectBackupFile(backups, backups.resolve("..").resolve("outside.json")));
        assertFalse(BackupStats.isSafeDirectBackupFile(backups, backups));
    }
}

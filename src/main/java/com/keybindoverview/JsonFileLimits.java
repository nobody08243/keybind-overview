package com.keybindoverview;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Bounded UTF-8 JSON reader (1.6.12 #7): never slurps an oversized config/import file into memory.
 * Pure java.nio only, unit-testable without Minecraft.
 */
public final class JsonFileLimits {
    public static final long DEFAULT_MAX_BYTES = 8L * 1024 * 1024;
    public static final long IMPORT_MAX_BYTES = 32L * 1024 * 1024;

    private JsonFileLimits() {}

    public static String readJsonWithLimit(Path path) throws IOException {
        return readJsonWithLimit(path, DEFAULT_MAX_BYTES);
    }

    public static String readJsonWithLimit(Path path, long maxBytes) throws IOException {
        if (path == null) throw new IllegalArgumentException("JSON path is null");
        if (maxBytes <= 0) throw new IllegalArgumentException("maxBytes must be positive: " + maxBytes);
        if (!Files.isRegularFile(path)) throw new java.io.FileNotFoundException(path.getFileName().toString());
        long size = Files.size(path);
        if (size > maxBytes) {
            throw new IllegalArgumentException("JSON file too large: " + size + " > " + maxBytes + " bytes");
        }
        try (InputStream in = Files.newInputStream(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(Math.max(64L, size), 65536L));
            byte[] buf = new byte[8192];
            long total = 0;
            while (total <= maxBytes) {
                int want = (int) Math.min((long) buf.length, maxBytes - total + 1L);
                int n = in.read(buf, 0, Math.max(1, want));
                if (n < 0) break;
                total += n;
                if (total > maxBytes) {
                    throw new IllegalArgumentException("JSON file exceeds limit of " + maxBytes + " bytes");
                }
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
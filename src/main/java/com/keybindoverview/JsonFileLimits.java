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
    public static final long IMPORT_MAX_BYTES = 8L * 1024 * 1024;

    private JsonFileLimits() {}

    public static String readJsonWithLimit(Path path) throws IOException {
        return readJsonWithLimit(path, DEFAULT_MAX_BYTES);
    }

    public static final int MAX_NESTING_DEPTH = 256;

    /** Distinct type so callers can separate file-too-large rejections from malformed JSON. */
    public static class SizeLimitException extends IllegalArgumentException {
        public SizeLimitException(String message) { super(message); }
    }

    /** Distinct type for excessive nesting depth, separate from syntax errors. */
    public static class DepthLimitException extends IllegalArgumentException {
        public DepthLimitException(String message) { super(message); }
    }

    /** Rejects JSON nested deeper than maxDepth before Gson builds an unbounded tree. */
    public static void checkNestingDepth(String raw, int maxDepth) {
        if (raw == null) return;
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
                continue;
            }
            if (c == '"') inString = true;
            else if (c == '{' || c == '[') {
                depth++;
                if (depth > maxDepth) throw new DepthLimitException("exceeds depth limit of " + maxDepth);
            } else if (c == '}' || c == ']') {
                if (depth > 0) depth--;
            }
        }
    }

    /** Atomic UTF-8 write via sibling .tmp + ATOMIC_MOVE (fallback REPLACE_EXISTING). */
    public static void writeStringAtomically(Path target, String content) throws IOException {
        writeStringAtomically(target, content, true);
    }

    /**
     * Serializes via supplier before touching any file, so serialization failures leave both the
     * existing target and directory completely untouched. Cleans .tmp on failure.
     */
    public static void writeStringAtomically(Path target, java.util.function.Supplier<String> serializer) throws IOException {
        writeStringAtomically(target, serializer.get());
    }

    public static Path temporaryPathFor(Path target) {
        return target.resolveSibling(target.getFileName() + "." + java.util.UUID.randomUUID() + ".tmp");
    }

    public static void writeStringAtomically(Path target, String content, boolean replaceExisting) throws IOException {
        if (target == null) throw new IllegalArgumentException("target is null");
        if (content == null) throw new IllegalArgumentException("content is null");
        Path parent = target.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path tmp = temporaryPathFor(target);
        try {
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            if (replaceExisting) {
                try {
                    Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                    Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                try {
                    Files.move(tmp, target, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                    Files.move(tmp, target);
                }
            }
        } finally {
            if (Files.exists(tmp)) {
                try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
            }
        }
    }
    public static String readJsonWithLimit(Path path, long maxBytes) throws IOException {
        if (path == null) throw new IllegalArgumentException("JSON path is null");
        if (maxBytes <= 0) throw new IllegalArgumentException("maxBytes must be positive: " + maxBytes);
        if (!Files.isRegularFile(path)) throw new java.io.FileNotFoundException(path.getFileName().toString());
        long size = Files.size(path);
        if (size > maxBytes) {
            throw new SizeLimitException("exceeds size limit: " + size + " > " + maxBytes + " bytes");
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
                    throw new SizeLimitException("exceeds size limit of " + maxBytes + " bytes");
                }
                out.write(buf, 0, n);
            }
            String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
            checkNestingDepth(text, MAX_NESTING_DEPTH);
            return text;
        }
    }
}
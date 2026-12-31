package com.keybindoverview;

import java.util.Locale;

/** Pure toast formatting helpers so counts never get clipped off by long names (1.6.12 #6). */
public final class ToastFormats {
    private ToastFormats() {}

    public static String shortPresetName(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0 && slash + 1 < s.length()) s = s.substring(slash + 1);
        if (s.toLowerCase(Locale.ROOT).endsWith(".json")) s = s.substring(0, s.length() - 5);
        s = s.trim();
        if (s.length() > 12) s = s.substring(0, 11) + "…";
        return s;
    }

    /** Formats preset_loaded / preset_loaded_here (5 %s args: short name, applied, skipped, missing, failed). */
    public static String formatPreset(String template, String rawName, int applied, int skipped, int missing, int failed) {
        return String.format(Locale.ROOT, template, shortPresetName(rawName), applied, skipped, missing, failed);
    }

    /** Display-only label for catalog archive toasts: never null and never calls methods on a null catalog. */
    public static String safeArchiveLabel(boolean broken, String catalogLabel, java.nio.file.Path file) {
        if (!broken && catalogLabel != null && !catalogLabel.isBlank()) return catalogLabel;
        if (file != null && file.getFileName() != null) return file.getFileName().toString();
        return "catalog.json";
    }
}
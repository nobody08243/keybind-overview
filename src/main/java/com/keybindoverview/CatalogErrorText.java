package com.keybindoverview;

/** Pure helpers to turn raw JSON/parser failures into short, safe user-facing text. */
public final class CatalogErrorText {
    private CatalogErrorText() {}

    public static String cleanDetail(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String s = raw;
        s = s.replaceAll("https?://\\S+", " ");
        s = s.replaceAll("file:/+\\S+", " ");
        s = s.replaceAll("[A-Za-z]:\\\\[^\\s,;]+", " ");
        s = s.replaceAll("(?<![\\w.])/(?:[\\w.-]+/)+[\\w.-]*", " ");
        s = s.replaceAll("(?<![\\w.])/(?:[\\w.-]+){2,}", " ");
        s = s.replaceAll("\\b(?:[a-z_][\\w$]*\\.)+[A-Z][\\w$]*", " ");
        s = s.replaceAll("\\b\\w+(?:Exception|Error)\\b", " ");
        s = s.replaceAll("\\bat\\s+[\\w.$]+\\([^)]*\\)", " ");
        StringBuilder sb = new StringBuilder();
        s.codePoints().forEach(cp -> {
            if (cp == 0xFFFD) return;
            int type = Character.getType(cp);
            if (Character.isISOControl(cp) || type == Character.FORMAT || type == Character.UNASSIGNED
                    || type == Character.PRIVATE_USE || type == Character.SURROGATE) return;
            sb.appendCodePoint(cp);
        });
        s = sb.toString().replaceAll("\\s+", " ").trim();
        s = s.replaceAll("^[\\s:;,\\-]+|[\\s:;,\\-]+$", "");
        if (s.length() > 64) s = s.substring(0, 64).trim();
        return s;
    }

    public static String fileNameOf(String raw) {
        if (raw != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("[A-Za-z0-9._-]+\\.json").matcher(raw);
            String last = null;
            while (m.find()) last = m.group();
            if (last != null) return last;
        }
        return "catalogs";
    }

    /** Localized, parser-detail-free row reason for a broken catalog row. */
    public static String rowReason(boolean legacy, String rawError, String legacyText, String conflictText, String fallbackText) {
        if (legacy) return legacyText;
        if (rawError != null && rawError.startsWith("Duplicate catalog id")) return conflictText;
        return fallbackText;
    }

    /** True when a row label contains no raw parser syntax, Gson path or double colon. */
    public static boolean isCleanRowText(String text) {
        return text != null && !text.isBlank()
                && !text.contains("::") && !text.contains(": :")
                && !text.contains("$.") && !text.contains("Exception");
    }

    /** Readable saved path relative to config/ when inside config dir, else full path. */
    public static String relativeConfigPath(java.nio.file.Path file, java.nio.file.Path configDir) {
        if (file == null) return "";
        if (configDir != null) {
            try {
                java.nio.file.Path af = file.toAbsolutePath().normalize();
                java.nio.file.Path ac = configDir.toAbsolutePath().normalize();
                if (af.startsWith(ac)) return "config/" + ac.relativize(af).toString().replace('\\', '/');
            } catch (RuntimeException ignored) { }
        }
        return file.toString().replace('\\', '/');
    }
}

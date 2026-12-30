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
}
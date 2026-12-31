package com.keybindoverview;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure, per-field lenient parser for keybindoverview.json (no Fabric/Minecraft dependencies). */
public final class KeybindConfigParser {
    public record Parsed(
            JsonObject document,
            boolean parseFailed,
            String detail,
            boolean dpiButtonPresent, boolean dpiButton,
            boolean colorblindPresent, boolean colorblind,
            boolean colorOverridesOk, Map<String, Integer> colorOverrides,
            boolean groupOverridesOk, Map<String, String> groupOverrides,
            List<String> badFields) {
        public Parsed {
            colorOverrides = Map.copyOf(colorOverrides);
            groupOverrides = Map.copyOf(groupOverrides);
            badFields = List.copyOf(badFields);
        }
    }

    private KeybindConfigParser() {}

    public static Parsed parse(String raw) {
        JsonObject root;
        try {
            root = JsonParser.parseString(raw).getAsJsonObject();
        } catch (Throwable t) {
            JsonObject salvCo = salvageObjectField(raw, "colorOverrides");
            JsonObject salvGo = salvageObjectField(raw, "groupOverrides");
            List<String> bad = new ArrayList<>();
            Map<String, Integer> colors = salvCo != null ? readColors(salvCo, bad) : Map.of();
            Map<String, String> groups = salvGo != null ? readGroups(salvGo, bad) : Map.of();
            Boolean cb = salvageBoolean(raw, "colorblind");
            Boolean dpi = salvageBoolean(raw, "dpiButton");
            JsonObject recovered = new JsonObject();
            if (salvCo != null) recovered.add("colorOverrides", salvCo);
            if (salvGo != null) recovered.add("groupOverrides", salvGo);
            if (cb != null) recovered.addProperty("colorblind", cb);
            if (dpi != null) recovered.addProperty("dpiButton", dpi);
            if (!bad.isEmpty()) bad.add("json"); else bad.add("json");
            return new Parsed(recovered, true, t.getClass().getSimpleName(),
                    dpi != null, dpi != null && dpi, cb != null, cb != null && cb,
                    salvCo != null, colors, salvGo != null, groups, List.copyOf(bad));
        }
        List<String> bad = new ArrayList<>();

        boolean dpiPresent = false, dpi = false;
        if (root.has("dpiButton")) {
            try {
                JsonElement el = root.get("dpiButton");
                if (el != null && el.isJsonPrimitive() && (el.getAsJsonPrimitive().isBoolean()
                        || el.getAsString().equalsIgnoreCase("true") || el.getAsString().equalsIgnoreCase("false"))) {
                    dpi = el.getAsBoolean(); dpiPresent = true;
                } else bad.add("dpiButton");
            } catch (Throwable t) { bad.add("dpiButton"); }
        }

        boolean cbPresent = false, cb = false;
        if (root.has("colorblind")) {
            try {
                JsonElement el = root.get("colorblind");
                if (el != null && el.isJsonPrimitive() && (el.getAsJsonPrimitive().isBoolean()
                        || el.getAsString().equalsIgnoreCase("true") || el.getAsString().equalsIgnoreCase("false"))) {
                    cb = el.getAsBoolean(); cbPresent = true;
                } else bad.add("colorblind");
            } catch (Throwable t) { bad.add("colorblind"); }
        }

        boolean coOk = false;
        Map<String, Integer> colors = new LinkedHashMap<>();
        if (root.has("colorOverrides")) {
            JsonElement el = root.get("colorOverrides");
            if (el != null && el.isJsonObject()) {
                coOk = true;
                for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                    try {
                        Integer c = e.getValue() != null && e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isString()
                                ? parseHexColor(e.getValue().getAsString()) : null;
                        if (c != null) colors.put(e.getKey(), c);
                        else bad.add("colorOverrides." + e.getKey());
                    } catch (Throwable t) { bad.add("colorOverrides." + e.getKey()); }
                }
            } else bad.add("colorOverrides");
        }

        boolean goOk = false;
        Map<String, String> groups = new LinkedHashMap<>();
        if (root.has("groupOverrides")) {
            JsonElement el = root.get("groupOverrides");
            if (el != null && el.isJsonObject()) {
                goOk = true;
                for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                    try {
                        if (e.getValue() != null && e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isString()) {
                            String mod = e.getValue().getAsString().trim();
                            if (!mod.isEmpty()) groups.put(e.getKey(), mod);
                            else bad.add("groupOverrides." + e.getKey());
                        } else bad.add("groupOverrides." + e.getKey());
                    } catch (Throwable t) { bad.add("groupOverrides." + e.getKey()); }
                }
            } else bad.add("groupOverrides");
        }

        return new Parsed(root, false, null, dpiPresent, dpi, cbPresent, cb, coOk, colors, goOk, groups, bad);
    }

    /** Accepts #rrggbb / 0xrrggbb / rrggbb / rgb; returns null when unparseable. */
    public static Integer parseHexColor(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.startsWith("#")) s = s.substring(1);
        else if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2);
        if (!s.matches("(?i)[0-9a-f]{6}") && !s.matches("(?i)[0-9a-f]{3}")) return null;
        if (s.length() == 3) {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 3; i++) sb.append(s.charAt(i)).append(s.charAt(i));
            s = sb.toString();
        }
        try {
            return Integer.parseUnsignedInt(s, 16) & 0x00FFFFFF;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String findFieldValueBlock(String raw, String fieldName) {
        if (raw == null || fieldName == null) return null;
        int i = 0;
        while (i < raw.length()) {
            if (raw.charAt(i) != '"') { i++; continue; }
            int end = stringLiteralEnd(raw, i);
            if (end < 0) return null;
            String token = raw.substring(i, end + 1);
            i = end + 1;
            String value = null;
            try { value = JsonParser.parseString(token).getAsString(); } catch (Exception ignored) { }
            if (!fieldName.equals(value)) continue;
            int j = skipSpaces(raw, i);
            if (j >= raw.length() || raw.charAt(j) != ':') continue;
            j = skipSpaces(raw, j + 1);
            if (j >= raw.length() || (raw.charAt(j) != '{' && raw.charAt(j) != '[')) continue;
            int close = matchingBracket(raw, j);
            if (close > j) return raw.substring(j, close + 1);
        }
        return null;
    }

    public static JsonObject salvageObjectField(String raw, String fieldName) {
        String block = findFieldValueBlock(raw, fieldName);
        if (block == null) return null;
        try {
            JsonElement el = JsonParser.parseString(block);
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static void preserveNonEmptyOverridesOnSave(JsonObject outgoing, String diskRaw) {
        if (outgoing == null || diskRaw == null) return;
        preserveColorsIfMissing(outgoing, diskRaw);
        preserveGroupsIfMissing(outgoing, diskRaw);
    }

    private static void preserveColorsIfMissing(JsonObject outgoing, String diskRaw) {
        JsonElement cur = outgoing.get("colorOverrides");
        if (cur != null && cur.isJsonObject() && cur.getAsJsonObject().size() > 0) return;
        JsonObject salv = salvageObjectField(diskRaw, "colorOverrides");
        if (salv == null || salv.isEmpty()) return;
        Map<String, Integer> map = readColors(salv, new ArrayList<>());
        if (map.isEmpty()) return;
        JsonObject clean = new JsonObject();
        for (Map.Entry<String, Integer> e : map.entrySet()) clean.addProperty(e.getKey(), String.format("%06x", e.getValue()));
        outgoing.add("colorOverrides", clean);
    }

    private static void preserveGroupsIfMissing(JsonObject outgoing, String diskRaw) {
        JsonElement cur = outgoing.get("groupOverrides");
        if (cur != null && cur.isJsonObject() && cur.getAsJsonObject().size() > 0) return;
        JsonObject salv = salvageObjectField(diskRaw, "groupOverrides");
        if (salv == null || salv.isEmpty()) return;
        Map<String, String> map = readGroups(salv, new ArrayList<>());
        if (map.isEmpty()) return;
        JsonObject clean = new JsonObject();
        for (Map.Entry<String, String> e : map.entrySet()) clean.addProperty(e.getKey(), e.getValue());
        outgoing.add("groupOverrides", clean);
    }

    private static Boolean salvageBoolean(String raw, String field) {
        if (raw == null) return null;
        var m = java.util.regex.Pattern.compile("\"" + field + "\"\\s*:\\s*(true|false)\\b").matcher(raw);
        return m.find() ? Boolean.valueOf(m.group(1)) : null;
    }

    private static int skipSpaces(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    private static int stringLiteralEnd(String s, int start) {
        for (int i = start + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') { i++; continue; }
            if (c == '"') return i;
        }
        return -1;
    }

    private static int matchingBracket(String s, int open) {
        java.util.ArrayDeque<Character> stack = new java.util.ArrayDeque<>();
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') {
                int end = stringLiteralEnd(s, i);
                if (end < 0) return -1;
                i = end;
                continue;
            }
            if (c == '{') stack.push('}');
            else if (c == '[') stack.push(']');
            else if (c == '}' || c == ']') {
                if (stack.isEmpty() || stack.peek() != c) return -1;
                stack.pop();
                if (stack.isEmpty()) return i;
            }
        }
        return -1;
    }

    private static Map<String, Integer> readColors(JsonObject obj, List<String> bad) {
        Map<String, Integer> colors = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            try {
                Integer c = e.getValue() != null && e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isString()
                        ? parseHexColor(e.getValue().getAsString()) : null;
                if (c != null) colors.put(e.getKey(), c);
                else bad.add("colorOverrides." + e.getKey());
            } catch (Throwable t) { bad.add("colorOverrides." + e.getKey()); }
        }
        return Map.copyOf(colors);
    }

    private static Map<String, String> readGroups(JsonObject obj, List<String> bad) {
        Map<String, String> groups = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            try {
                if (e.getValue() != null && e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isString()) {
                    String mod = e.getValue().getAsString().trim();
                    if (!mod.isEmpty()) groups.put(e.getKey(), mod);
                    else bad.add("groupOverrides." + e.getKey());
                } else bad.add("groupOverrides." + e.getKey());
            } catch (Throwable t) { bad.add("groupOverrides." + e.getKey()); }
        }
        return Map.copyOf(groups);
    }
}
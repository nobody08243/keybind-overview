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
            JsonFileLimits.checkNestingDepth(raw, JsonFileLimits.MAX_NESTING_DEPTH);
            root = JsonParser.parseString(raw).getAsJsonObject();
        } catch (Throwable t) {
            JsonObject salvCo = salvageObjectField(raw, "colorOverrides");
            JsonObject salvGo = salvageObjectField(raw, "groupOverrides");
            List<String> bad = new ArrayList<>();
            Map<String, Integer> colors = salvCo != null ? readColors(salvCo, bad) : Map.of();
            Map<String, String> groups = salvGo != null ? readGroups(salvGo, bad) : Map.of();
            JsonObject topScalars = salvageTopLevelScalars(raw);
        Boolean cb = topBool(topScalars, "colorblind");
            Boolean dpi = topBool(topScalars, "dpiButton");
            JsonObject recovered = new JsonObject();
            if (salvCo != null) recovered.add("colorOverrides", salvCo);
            if (salvGo != null) recovered.add("groupOverrides", salvGo);
            if (cb != null) recovered.addProperty("colorblind", cb);
            if (dpi != null) recovered.addProperty("dpiButton", dpi);
            if (!bad.isEmpty()) bad.add("json"); else bad.add("json");
            Boolean sd = topBool(topScalars, "suppressedDefaultCatalog");
            if (sd != null) recovered.addProperty("suppressedDefaultCatalog", sd);
            String failDetail = t instanceof JsonFileLimits.DepthLimitException
                    ? "exceeds depth limit"
                    : ("malformed JSON (" + t.getClass().getSimpleName() + ")");
            return new Parsed(recovered, true, failDetail,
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

    /** Streaming byte comparison so large backups never load whole files into memory. */
    private static boolean sameFileBytes(java.nio.file.Path a, java.nio.file.Path b) {
        try {
            if (java.nio.file.Files.size(a) != java.nio.file.Files.size(b)) return false;
            try (java.io.InputStream ia = java.nio.file.Files.newInputStream(a);
                 java.io.InputStream ib = java.nio.file.Files.newInputStream(b)) {
                byte[] ba = new byte[16384];
                byte[] bb = new byte[16384];
                int ra;
                while ((ra = ia.read(ba)) != -1) {
                    int off = 0;
                    while (off < ra) {
                        int rb = ib.read(bb, off, ra - off);
                        if (rb < 0) return false;
                        off += rb;
                    }
                    for (int i = 0; i < ra; i++) if (ba[i] != bb[i]) return false;
                }
                return ib.read() == -1;
            }
        } catch (Throwable t) { return false; }
    }

    /**
     * Copies original config bytes via stream to a deduplicated .bad-yyyyMMdd-HHmmss file
     * before any overwrite. Never reads whole file into memory (safe for oversized files).
     */
    public static java.nio.file.Path backupConfigBytes(java.nio.file.Path f) {
        try {
            if (f == null || !java.nio.file.Files.isRegularFile(f)) return null;
            java.nio.file.Path dir = f.getParent();
            String base = f.getFileName().toString() + ".bad";
            if (dir != null && java.nio.file.Files.isDirectory(dir)) {
                try (var stream = java.nio.file.Files.list(dir)) {
                    java.util.List<java.nio.file.Path> existing = stream
                            .filter(p -> java.nio.file.Files.isRegularFile(p))
                            .filter(p -> p.getFileName().toString().startsWith(base))
                            .sorted().toList();
                    for (java.nio.file.Path cand : existing) {
                        if (sameFileBytes(cand, f)) return null;
                    }
                }
            }
            String stamp = java.time.LocalDateTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            java.nio.file.Path parentDir = dir != null ? dir : java.nio.file.Path.of("");
            java.nio.file.Path target = parentDir.resolve(base + "-" + stamp);
            int n = 1;
            while (java.nio.file.Files.exists(target)) {
                target = target.resolveSibling(base + "-" + stamp + "-" + (n++));
            }
            java.nio.file.Files.copy(f, target);
            return target;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isAsciiWs(byte b) {
        return b == ' ' || b == '\t' || b == '\n' || b == '\r';
    }

    /** Scans file as a bounded stream for a named top-level field's JSON block (max 4 MB block). */
    public static String extractFieldBlock(java.nio.file.Path file, String fieldName) {
        if (file == null || fieldName == null || !java.nio.file.Files.isRegularFile(file)) return null;
        byte[] tok = ("\"" + fieldName + "\"").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] carry = new byte[256];
        int carryLen = 0;
        try (java.io.InputStream in = new java.io.BufferedInputStream(java.nio.file.Files.newInputStream(file))) {
            long scanned = 0;
            byte[] buf = new byte[65536];
            int read;
            while ((read = in.read(buf)) != -1) {
                scanned += read;
                if (scanned > 128L * 1024 * 1024) return null;
                byte[] data = new byte[carryLen + read];
                System.arraycopy(carry, 0, data, 0, carryLen);
                System.arraycopy(buf, 0, data, carryLen, read);
                for (int i = 0; i + tok.length <= data.length; i++) {
                    boolean match = true;
                    for (int j = 0; j < tok.length; j++) {
                        if (data[i + j] != tok[j]) { match = false; break; }
                    }
                    if (!match) continue;
                    int p = i + tok.length;
                    while (p < data.length && isAsciiWs(data[p])) p++;
                    if (p >= data.length || data[p] != ':') continue;
                    p++;
                    while (p < data.length && isAsciiWs(data[p])) p++;
                    if (p < data.length && (data[p] == '{' || data[p] == '[')) {
                        return readBalancedBlock(in, data, p);
                    }
                }
                int keep = Math.min(data.length, carry.length);
                System.arraycopy(data, data.length - keep, carry, 0, keep);
                carryLen = keep;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static String readBalancedBlock(java.io.InputStream in, byte[] data, int startIdx) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int depth = 0;
        boolean inStr = false;
        boolean esc = false;
        byte[] chunk = new byte[8192];
        int cur = startIdx;
        int curLen = data.length;
        boolean usingCarry = true;
        while (true) {
            int lim = usingCarry ? curLen : chunk.length;
            byte[] src = usingCarry ? data : chunk;
            if (!usingCarry) {
                int n = in.read(chunk);
                if (n < 0) return null;
                lim = n;
            }
            int begin = usingCarry ? cur : 0;
            for (int i = begin; i < lim; i++) {
                byte b = src[i];
                out.write(b);
                if (out.size() > 4 * 1024 * 1024) return null;
                if (inStr) {
                    if (esc) esc = false;
                    else if (b == '\\') esc = true;
                    else if (b == '"') inStr = false;
                } else {
                    if (b == '"') inStr = true;
                    else if (b == '{' || b == '[') depth++;
                    else if (b == '}' || b == ']') {
                        depth--;
                        if (depth == 0) return out.toString(java.nio.charset.StandardCharsets.UTF_8);
                    }
                }
            }
            usingCarry = false;
        }
    }

    /** Bounded stream search for a simple top-level boolean literal, safe on oversized files. */
    public static Boolean salvageBooleanFromFile(java.nio.file.Path file, String fieldName) {
        try {
            java.util.regex.Pattern pat = java.util.regex.Pattern.compile(
                    "\"" + java.util.regex.Pattern.quote(fieldName) + "\"\\s*:\\s*(true|false)");
            byte[] carry = new byte[64];
            int carryLen = 0;
            try (java.io.InputStream in = new java.io.BufferedInputStream(java.nio.file.Files.newInputStream(file))) {
                byte[] buf = new byte[65536];
                int read;
                long scanned = 0;
                while ((read = in.read(buf)) != -1 && scanned < 32L * 1024 * 1024) {
                    scanned += read;
                    byte[] data = new byte[carryLen + read];
                    System.arraycopy(carry, 0, data, 0, carryLen);
                    System.arraycopy(buf, 0, data, carryLen, read);
                    var m = pat.matcher(new String(data, 0, data.length, java.nio.charset.StandardCharsets.ISO_8859_1));
                    if (m.find()) return Boolean.valueOf(m.group(1));
                    int keep = Math.min(data.length, carry.length);
                    System.arraycopy(data, data.length - keep, carry, 0, keep);
                    carryLen = keep;
                }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    public static java.util.Map<String, Integer> salvageColorsFromFile(java.nio.file.Path file) {
        try {
            String block = extractFieldBlock(file, "colorOverrides");
            if (block == null) return java.util.Map.of();
            com.google.gson.JsonElement el = com.google.gson.JsonParser.parseString(block);
            if (!el.isJsonObject()) return java.util.Map.of();
            return readColors(el.getAsJsonObject(), new ArrayList<>());
        } catch (Throwable t) { return java.util.Map.of(); }
    }

    public static java.util.Map<String, String> salvageGroupsFromFile(java.nio.file.Path file) {
        try {
            String block = extractFieldBlock(file, "groupOverrides");
            if (block == null) return java.util.Map.of();
            com.google.gson.JsonElement el = com.google.gson.JsonParser.parseString(block);
            if (!el.isJsonObject()) return java.util.Map.of();
            return readGroups(el.getAsJsonObject(), new ArrayList<>());
        } catch (Throwable t) { return java.util.Map.of(); }
    }

    public static Boolean topBool(JsonObject obj, String key) {
        try {
            if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return null;
            String s = obj.get(key).getAsString().trim();
            if ("true".equalsIgnoreCase(s)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s)) return Boolean.FALSE;
        } catch (Throwable ignored) { }
        return null;
    }

    /** Extract only top-level (depth 1) primitive fields; nested objects/arrays are skipped intact. */
    public static JsonObject salvageTopLevelScalars(String raw) {
        JsonObject out = new JsonObject();
        if (raw == null) return out;
        int n = raw.length(), i = 0;
        while (i < n && Character.isWhitespace(raw.charAt(i))) i++;
        if (i >= n || raw.charAt(i) != '{') return out;
        i++;
        while (i < n) {
            while (i < n && (Character.isWhitespace(raw.charAt(i)) || raw.charAt(i) == ',')) i++;
            if (i >= n || raw.charAt(i) == '}' || raw.charAt(i) != '"') break;
            int keyEnd = skipQuotedString(raw, i);
            if (keyEnd <= i + 1) break;
            String key;
            try { key = JsonParser.parseString(raw.substring(i, keyEnd)).getAsString(); } catch (Throwable t) { break; }
            i = keyEnd;
            while (i < n && Character.isWhitespace(raw.charAt(i))) i++;
            if (i >= n || raw.charAt(i) != ':') break;
            i++;
            while (i < n && Character.isWhitespace(raw.charAt(i))) i++;
            if (i >= n) break;
            char vc = raw.charAt(i);
            if (vc == '"') {
                int vEnd = skipQuotedString(raw, i);
                if (vEnd <= i + 1) break;
                try { out.addProperty(key, JsonParser.parseString(raw.substring(i, vEnd)).getAsString()); } catch (Throwable ignored) { }
                i = vEnd;
            } else if (vc == '{' || vc == '[') {
                i = skipCompositeValue(raw, i);
            } else {
                int vEnd = i;
                while (vEnd < n && raw.charAt(vEnd) != ',' && raw.charAt(vEnd) != '}' && !Character.isWhitespace(raw.charAt(vEnd))) vEnd++;
                String tok = raw.substring(i, vEnd).trim();
                if ("true".equals(tok) || "false".equals(tok)) out.addProperty(key, Boolean.parseBoolean(tok));
                else { try { out.addProperty(key, Long.parseLong(tok)); } catch (Throwable ignored) { } }
                i = vEnd;
            }
        }
        return out;
    }

    public static JsonObject salvageTopLevelScalarsFromFile(java.nio.file.Path file) {
        if (file == null) return new JsonObject();
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(file)) {
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] tmp = new byte[8192];
            int total = 0, r;
            while (total < 32 * 1024 * 1024 && (r = in.read(tmp, 0, Math.min(tmp.length, 32 * 1024 * 1024 - total))) > 0) { buf.write(tmp, 0, r); total += r; }
            return salvageTopLevelScalars(buf.toString(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Throwable ignored) { return new JsonObject(); }
    }

    private static int skipQuotedString(String raw, int start) {
        int n = raw.length(); boolean esc = false;
        for (int i = start + 1; i < n; i++) {
            char c = raw.charAt(i);
            if (esc) { esc = false; continue; }
            if (c == '\\') { esc = true; continue; }
            if (c == '"') return i + 1;
        }
        return -1;
    }

    private static int skipCompositeValue(String raw, int start) {
        int n = raw.length(), depth = 0;
        for (int i = start; i < n; i++) {
            char c = raw.charAt(i);
            if (c == '"') { int end = skipQuotedString(raw, i); if (end < 0) return n; i = end - 1; continue; }
            if (c == '{' || c == '[') depth++;
            else if (c == '}' || c == ']') { depth--; if (depth == 0) return i + 1; }
        }
        return n;
    }

    private static boolean rawBlockHasContent(java.nio.file.Path file, String fieldName) {
        String block = extractFieldBlock(file, fieldName);
        if (block == null || block.length() < 2) return false;
        String inner = block.substring(1, block.length() - 1).trim();
        return !inner.isEmpty();
    }

    /**
     * Builds config JSON for writing. Always writes colorOverrides/groupOverrides objects
     * (empty {} included) so deliberate deletions stick. When salvageFailedLoad is true,
     * pulls non-empty override blocks from the unparsed original file instead of wiping them,
     * and returns null (refuse to overwrite) if non-empty raw blocks cannot be recovered.
     */
    /**
     * Serializes ONLY the known config schema from current in-memory state.
     * Normal mode keeps in-memory unknown fields except oversized "pad"; failed-load salvage drops unknowns. Never reads disk.
     * Hydration from an unreadable file happens once at load(); memory is the sole source here.
     */
    /**
     * Serializes ONLY the known config schema from current in-memory state.
     * Normal mode keeps in-memory unknown fields except oversized "pad"; failed-load salvage drops unknowns. Never reads disk.
     * Hydration from an unreadable file happens once at load(); memory is the sole source here.
     */
    public static boolean isExternalReset(boolean existedOnLoad, boolean existsNow) {
        return existedOnLoad && !existsNow;
    }

    private static void stripOversizedPad(JsonObject root) {
        if (root != null && root.has("pad") && root.get("pad").toString().length() > 65536) root.remove("pad");
    }

    public static String buildConfigJson(JsonObject baseDoc, boolean dpiButton, boolean colorblind,
                                         boolean suppressedDefaultCatalog,
                                         java.util.Map<String, Integer> colorMap,
                                         java.util.Map<String, String> groupMap,
                                         boolean salvageFailedLoad,
                                         java.nio.file.Path diskFile) {
        JsonObject root = !salvageFailedLoad && baseDoc != null ? baseDoc.deepCopy() : new JsonObject();
        stripOversizedPad(root);
        root.addProperty("schemaVersion", 2);
        root.addProperty("dpiButton", dpiButton);
        root.addProperty("colorblind", colorblind);
        root.addProperty("suppressedDefaultCatalog", suppressedDefaultCatalog);
        JsonObject colors = new JsonObject();
        if (colorMap != null) {
            for (java.util.Map.Entry<String, Integer> e : colorMap.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    colors.addProperty(e.getKey(), String.format(java.util.Locale.ROOT, "%06x", e.getValue()));
                }
            }
        }
        JsonObject groups = new JsonObject();
        if (groupMap != null) {
            for (java.util.Map.Entry<String, String> e : groupMap.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) groups.addProperty(e.getKey(), e.getValue());
            }
        }
        root.add("colorOverrides", colors);
        root.add("groupOverrides", groups);
        return root.toString() + "\n";
    }
}
package com.keybindoverview;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.BufferedReader;
import java.text.Normalizer;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Search matching for the overview.
 *
 * <p>Rules:
 * <ul>
 *   <li>the query is split on whitespace, {@code -} and {@code _}; every token must match (AND);</li>
 *   <li><b>name</b> haystacks (bind names, translation keys, mod names/ids) match as plain
 *       substrings, so {@code inv} finds "Inventory" and {@code lamb} finds "LambDynamicLights";</li>
 *   <li><b>key</b> haystacks (key labels, save keys) match on whole segments, so {@code f1}
 *       does not match {@code F10}, and key aliases ({@code lctrl}, {@code mouse5}, {@code m5},
 *       {@code pgup} ...) apply only here - which keeps {@code left}/{@code win} from matching
 *       every bind whose name merely contains those words;</li>
 *   <li>Chinese text is additionally matched by full pinyin and by pinyin initials, using a
 *       table shipped as a resource (no runtime dependency).</li>
 * </ul>
 */
public final class SearchUtil {

    /** Free-text haystack: plain substring matching, pinyin aware. */
    public static final int NAME = 0;
    /** Key haystack: segment-boundary matching plus key aliases. */
    public static final int KEY = 1;
    /** Generic marker (e.g. "macro"): only surfaces when nothing stronger matched. */
    public static final int WEAK = 2;
    /** Description/comment haystack: substring & pinyin matching for tokens of length >= 2. */
    public static final int DESC = 3;

    public record Hay(String text, int kind) {
        public static Hay name(String t) {
            return new Hay(t, NAME);
        }

        public static Hay key(String t) {
            return new Hay(t, KEY);
        }

        public static Hay weak(String t) {
            return new Hay(t, WEAK);
        }

        public static Hay desc(String t) {
            return new Hay(t, DESC);
        }
    }

    /** token -> extra separator-aware variants, applied to KEY haystacks only. */
    private static final Map<String, List<String>> ALIASES = new HashMap<>();
    private static final Map<String, List<String>> TOKEN_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, PyVariant[]> PINYIN_CACHE = new ConcurrentHashMap<>();
    private static final int PINYIN_CACHE_LIMIT = 4096;
    private static volatile Map<Character, String[]> pinyinTable;
    /** namespace -> translation key -> zh_cn text, so search does not depend on the UI language. */
    private static volatile Map<String, Map<String, String>> zhIndex;
    private static final Map<String, String> ZH_LOOKUP = new ConcurrentHashMap<>();

    /** Drops every cache; call when the screen opens so a resource pack change is picked up. */
    public static void invalidateCaches() {
        zhIndex = null;
        ZH_LOOKUP.clear();
        PINYIN_CACHE.clear();
    }

    private static Map<String, Map<String, String>> zhIndex() {
        Map<String, Map<String, String>> local = zhIndex;
        if (local != null) return local;
        synchronized (SearchUtil.class) {
            if (zhIndex != null) return zhIndex;
            Map<String, Map<String, String>> out = new HashMap<>();
            try {
                ResourceManager rm = Minecraft.getInstance().getResourceManager();
                for (String ns : rm.getNamespaces()) {
                    try {
                        List<Resource> stack =
                                rm.getResourceStack(Identifier.fromNamespaceAndPath(ns, "lang/zh_cn.json"));
                        if (stack == null || stack.isEmpty()) continue;
                        Map<String, String> map = new HashMap<>();
                        // Resource stacks run base -> override, so reading all layers preserves pack overrides.
                        for (Resource res : stack) {
                            try (BufferedReader r = res.openAsReader()) {
                                JsonElement el = JsonParser.parseReader(r);
                                if (el != null && el.isJsonObject()) {
                                    for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                                        if (e.getValue().isJsonPrimitive()) {
                                            map.put(e.getKey(), e.getValue().getAsString());
                                        }
                                    }
                                }
                            }
                        }
                        if (!map.isEmpty()) out.put(ns, map);
                    } catch (Throwable ignored) {
                        // this namespace simply has no Chinese language file
                    }
                }
            } catch (Throwable ignored) {
                // no resource access: search still works, just without the cross-language index
            }
            zhIndex = out;
            return out;
        }
    }

    /**
     * Chinese text for a translation key, regardless of the language the game is running in.
     * This is what makes pinyin search behave the same in every UI language.
     */
    private static String zhText(String key) {
        if (key == null || key.isEmpty()) return null;
        String cached = ZH_LOOKUP.get(key);
        if (cached != null) return cached.isEmpty() ? null : cached;

        Map<String, Map<String, String>> idx = zhIndex();
        String found = null;
        String ns = null;
        if (key.startsWith("key.")) {
            String[] parts = key.split("\\.");
            if (parts.length >= 3) ns = parts[1];
        }
        if (ns != null) {
            Map<String, String> m = idx.get(ns);
            if (m != null) found = m.get(key);
        }
        if (found == null) {
            Map<String, String> mc = idx.get("minecraft");
            if (mc != null) found = mc.get(key);
        }
        if (found == null) {
            for (Map<String, String> m : idx.values()) {
                found = m.get(key);
                if (found != null) break;
            }
        }
        ZH_LOOKUP.put(key, found == null ? "" : found);
        return found;
    }

    private static void alias(String token, String... variants) {
        ALIASES.put(token, List.of(variants));
    }

    static {
        alias("ctrl", "ctrl", "control", "left.control", "right.control", "left ctrl", "right ctrl");
        alias("control", "control", "ctrl", "left.control", "right.control");
        alias("lctrl", "left.control", "left ctrl", "leftcontrol", "leftctrl", "ctrl");
        alias("rctrl", "right.control", "right ctrl", "rightcontrol", "rightctrl", "ctrl");
        alias("shift", "shift", "left.shift", "right.shift");
        alias("lshift", "left.shift", "left shift", "shift");
        alias("rshift", "right.shift", "right shift", "shift");
        alias("alt", "alt", "left.alt", "right.alt");
        alias("lalt", "left.alt", "left alt", "alt");
        alias("ralt", "right.alt", "right alt", "alt");
        alias("win", "left.win", "right.win", "win", "super", "meta");
        alias("lwin", "left.win", "left win");
        alias("rwin", "right.win", "right win");
        alias("esc", "escape", "esc");
        alias("escape", "escape", "esc");
        alias("enter", "enter", "return", "keypad.enter");
        alias("return", "enter", "return");
        alias("backspace", "backspace", "bksp");
        alias("bksp", "backspace");
        alias("del", "delete", "del");
        alias("delete", "delete", "del");
        alias("ins", "insert", "ins");
        alias("insert", "insert", "ins");
        alias("pgup", "page.up", "page up", "pageup");
        alias("pageup", "page.up", "page up", "pgup");
        alias("pgdn", "page.down", "page down", "pagedown");
        alias("pagedown", "page.down", "page down", "pgdn");
        alias("prtsc", "print.screen", "print screen", "printscreen");
        alias("printscreen", "print.screen", "print screen", "prtsc");
        alias("caps", "caps.lock", "caps lock", "capslock");
        alias("capslock", "caps.lock", "caps lock", "caps");
        alias("num", "num.lock", "num lock", "numlock");
        alias("numlock", "num.lock", "num lock", "num");
        alias("scroll", "scroll.lock", "scroll lock", "scrolllock");
        alias("scrolllock", "scroll.lock", "scroll lock", "scroll");
        alias("space", "space", "spacebar");
        alias("spacebar", "space", "spacebar");
        alias("up", "up", "arrow up", "arrowup");
        alias("down", "down", "arrow down", "arrowdown");
        alias("arrowup", "arrow up", "up");
        alias("arrowdown", "arrow down", "down");
        for (int i = 1; i <= 8; i++) {
            String n = String.valueOf(i);
            alias("mouse" + n, "mouse." + n, "mouse " + n, "mousebutton" + n, "mouse button " + n, "m" + n);
            alias("m" + n, "mouse." + n, "mouse " + n, "mousebutton" + n, "m" + n);
            alias("mousebutton" + n, "mouse." + n, "mouse button " + n, "mousebutton" + n);
        }
        alias("lmb", "mouse.left", "mouse left", "mouse.1", "m1");
        alias("rmb", "mouse.right", "mouse right", "mouse.2", "m2");
        alias("mmb", "mouse.middle", "mouse middle", "mouse.3", "m3");
        alias("leftclick", "mouse.left", "mouse left");
        alias("rightclick", "mouse.right", "mouse right");
        alias("middleclick", "mouse.middle", "mouse middle");
    }

    private SearchUtil() {}

    private static boolean isAlnum(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
    }

    /** Lowercase, and turn '+', '-' and '_' into spaces so they split into tokens. */
    public static String prepare(String query) {
        if (query == null) return "";
        StringBuilder sb = new StringBuilder(query.length());
        for (char c : query.toLowerCase(Locale.ROOT).toCharArray()) {
            sb.append(c == '+' || c == '-' || c == '_' ? ' ' : c);
        }
        return sb.toString().trim();
    }

    public static List<String> tokens(String query) {
        String prepared = prepare(query);
        if (prepared.isEmpty()) return List.of();
        return TOKEN_CACHE.computeIfAbsent(prepared, k -> {
            List<String> out = new ArrayList<>();
            for (String t : k.split("\\s+")) {
                if (!t.isBlank()) out.add(t);
            }
            return List.copyOf(out);
        });
    }

    /** Substring match that refuses to match inside a longer alphanumeric run. */
    static boolean containsBounded(String haystack, String needle) {
        if (haystack == null || needle == null || needle.isEmpty()) return false;
        int idx = haystack.indexOf(needle);
        while (idx >= 0) {
            boolean okBefore = idx == 0 || !isAlnum(haystack.charAt(idx - 1));
            int end = idx + needle.length();
            boolean okAfter = end >= haystack.length() || !isAlnum(haystack.charAt(end));
            if (okBefore && okAfter) return true;
            idx = haystack.indexOf(needle, idx + 1);
        }
        return false;
    }

    // ------------------------------------------------------------------ pinyin

    private static Map<Character, String[]> pinyinTable() {
        Map<Character, String[]> local = pinyinTable;
        if (local != null) return local;
        synchronized (SearchUtil.class) {
            if (pinyinTable != null) return pinyinTable;
            Map<Character, String[]> table = new HashMap<>(24000);
            try (InputStream in = SearchUtil.class.getResourceAsStream("/assets/keybindoverview/pinyin.txt")) {
                if (in != null) {
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) {
                            if (line.length() < 3) continue;
                            char c = line.charAt(0);
                            String[] readings = line.substring(2).trim().split("\\s+");
                            if (readings.length > 0 && !readings[0].isEmpty()) table.put(c, readings);
                        }
                    }
                }
            } catch (Throwable ignored) {
                // search still works, just without pinyin
            }
            pinyinTable = table;
            return table;
        }
    }

    /** A pinyin rendering plus the offsets where a syllable starts. */
    private record PyVariant(String text, boolean[] boundary) {}

    /**
     * Pinyin renderings for a string containing CJK: the primary full reading, the initials,
     * and alternates for polyphonic characters (both full and initials).
     *
     * @return null when the string has no CJK at all
     */
    private static PyVariant[] pinyinVariants(String s) {
        if (s == null || s.isEmpty()) return null;
        boolean hasCjk = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FA5) {
                hasCjk = true;
                break;
            }
        }
        if (!hasCjk) return null;
        PyVariant[] cached = PINYIN_CACHE.get(s);
        if (cached != null) return cached;

        Map<Character, String[]> table = pinyinTable();
        List<PyVariant> out = new ArrayList<>();
        out.add(build(table, s, -1, 0, false));
        out.add(build(table, s, -1, 0, true));
        for (int i = 0; i < s.length() && out.size() < 24; i++) {
            String[] py = table.get(s.charAt(i));
            if (py == null || py.length < 2) continue;
            for (int r = 1; r < py.length && out.size() < 24; r++) {
                out.add(build(table, s, i, r, false));
                out.add(build(table, s, i, r, true));
            }
        }

        PyVariant[] arr = out.toArray(new PyVariant[0]);
        if (PINYIN_CACHE.size() > PINYIN_CACHE_LIMIT) PINYIN_CACHE.clear();
        PINYIN_CACHE.put(s, arr);
        return arr;
    }

    private static PyVariant build(Map<Character, String[]> table, String s,
                                   int altIndex, int altReading, boolean initials) {
        StringBuilder sb = new StringBuilder();
        List<Integer> bounds = new ArrayList<>();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            String[] py = table.get(c);
            bounds.add(sb.length());
            if (py != null && py.length > 0) {
                String reading = (i == altIndex && altReading < py.length) ? py[altReading] : py[0];
                sb.append(initials ? reading.charAt(0) : reading);
            } else {
                char lower = Character.toLowerCase(c);
                if (initials) {
                    if (Character.isLetterOrDigit(lower)) sb.append(lower);
                } else {
                    sb.append(lower);
                }
            }
        }
        String text = sb.toString();
        boolean[] boundary = new boolean[text.length() + 1];
        for (int b : bounds) {
            if (b < boundary.length) boundary[b] = true;
        }
        boundary[text.length()] = true;
        return new PyVariant(text, boundary);
    }

    /** Token must start and end on a syllable boundary. */
    private static boolean pinyinMatch(PyVariant v, String token) {
        String text = v.text();
        boolean[] b = v.boundary();
        int idx = text.indexOf(token);
        while (idx >= 0) {
            int endIdx = idx + token.length();
            boolean startOk = idx < b.length && b[idx];
            boolean endOk = endIdx >= b.length || b[endIdx];
            if (startOk && endOk) return true;
            idx = text.indexOf(token, idx + 1);
        }
        return false;
    }

    // ------------------------------------------------------------------ matching

    /** @return 2 = strong match, 1 = only a weak marker matched, 0 = no match. */
    private static int tokenQuality(String token, List<Hay> hays) {
        List<String> keyVariants = ALIASES.get(token);
        // A one or two character token must not match inside a word ("k" must not hit
        // "Pick up"), otherwise "ctrl k" happily returns every plain-Ctrl binding.
        boolean shortToken = token.length() <= 2;
        boolean singleChar = token.length() == 1;
        int best = 0;
        for (Hay h : hays) {
            if (h == null || h.text() == null || h.text().isEmpty()) continue;
            String clean = MalilibCompat.stripFormatting(h.text());
            if (clean.isEmpty()) continue;
            String lower = clean.toLowerCase(Locale.ROOT);
            int kind = h.kind();
            if (kind == KEY) {
                if (containsBounded(lower, token)) return 2;
                if (keyVariants != null) {
                    for (String v : keyVariants) {
                        if (containsBounded(lower, v)) return 2;
                    }
                }
            } else if (kind == WEAK) {
                // The generic marker only answers to the whole word: "m" or "ac" must not
                // drag in every macro in the pack.
                if (lower.equals(token) && best < 1) best = 1;
            } else if (kind == DESC) {
                // Skip single-character tokens on descriptions to avoid flooding results.
                if (singleChar) continue;
                boolean hit = shortToken ? containsBounded(lower, token) : lower.contains(token);
                if (hit && best < 2) return 2;
                PyVariant[] py = pinyinVariants(clean);
                if (py != null) {
                    for (PyVariant v : py) {
                        if (pinyinMatch(v, token)) return 2;
                    }
                }
            } else {
                boolean hit = shortToken ? containsBounded(lower, token) : lower.contains(token);
                if (hit) return 2;
                PyVariant[] py = pinyinVariants(clean);
                if (py != null) {
                    for (PyVariant v : py) {
                        boolean ok = singleChar ? v.text().equals(token) : pinyinMatch(v, token);
                        if (ok) return 2;
                    }
                }
            }
        }
        return best;
    }

    /**
     * @return 0 = no match, 1 = matched only through a weak marker, 2 = real match
     */
    public static int matchQuality(String query, List<Hay> haystacks) {
        List<String> tokens = tokens(query);
        if (tokens.isEmpty()) return 2;
        if (haystacks == null || haystacks.isEmpty()) return 0;
        int worst = 2;
        for (String t : tokens) {
            int q = tokenQuality(t, haystacks);
            if (q == 0) return 0;
            if (q < worst) worst = q;
        }
        return worst;
    }

    /** True when every token of the query matches at least one haystack. */
    public static boolean matchesAny(String query, List<Hay> haystacks) {
        return matchQuality(query, haystacks) > 0;
    }

    public static List<Hay> entryHaystacks(KeybindGroups.BindEntry e, KeybindGroups.Group g) {
        List<Hay> h = new ArrayList<>(12);
        h.add(Hay.name(e.display()));
        h.add(Hay.name(e.rawName()));
        h.add(Hay.name(e.id()));
        // the Chinese name is indexed no matter which language the UI is in
        String cleanDisplay = MalilibCompat.stripFormatting(e.display());
        String zh = zhText(e.rawName());
        if (zh == null && e.functionModId() != null && !e.functionModId().isEmpty()
                && e.rawName() != null && e.rawName().indexOf('.') < 0) {
            zh = zhText(e.functionModId() + ".config." + e.rawName());
            if (zh == null) zh = zhText(e.functionModId() + ".hotkey." + e.rawName());
            if (zh == null) zh = zhText(e.functionModId() + ".config.name." + e.rawName());
            if (zh == null) zh = zhText(e.functionModId() + ".config." + e.rawName() + ".name");
        }
        if (zh != null && !zh.isEmpty() && !MalilibCompat.stripFormatting(zh).equals(cleanDisplay)) {
            h.add(Hay.name(zh));
        }
        if (e.description() != null && !e.description().isEmpty()) {
            h.add(Hay.desc(e.description()));
        }
        if (e.weakName() != null && !e.weakName().isEmpty()) h.add(Hay.weak(e.weakName()));
        h.add(Hay.key(e.keyText()));
        h.add(Hay.key(e.saveKey()));
        if (e.extraKeys() != null) {
            for (String k : e.extraKeys()) h.add(Hay.key(k));
        }
        if (g != null) {
            h.add(Hay.name(g.displayName()));
            h.add(Hay.name(g.groupKey()));
        }
        return h;
    }

    public static List<Hay> groupHaystacks(KeybindGroups.Group g) {
        return List.of(Hay.name(g.displayName()), Hay.name(g.groupKey()));
    }

    /** True when every token of the query matches the entry (or the group it belongs to). */
    public static boolean matchesEntry(String query, KeybindGroups.BindEntry e, KeybindGroups.Group g) {
        if (tokens(query).isEmpty()) return true;
        return matchQuality(query, entryHaystacks(e, g)) > 0;
    }

    /** 0 = no match, 1 = weak-only, 2 = real match. */
    public static int entryQuality(String query, KeybindGroups.BindEntry e, KeybindGroups.Group g) {
        if (tokens(query).isEmpty()) return 2;
        return matchQuality(query, entryHaystacks(e, g));
    }

    /**
     * Mod-Menu-style identity search: case-insensitive substrings on the complete display name
     * and mod id, with spaces/hyphens/underscores normalized. The token fallback also permits
     * terms to match different fields and retains the existing pinyin support.
     */
    public static boolean matchesGroup(String query, KeybindGroups.Group g) {
        if (g == null || tokens(query).isEmpty()) return false;
        String compactQuery = normalizeModName(query);
        if (compactQuery.isEmpty()) return false;
        for (Hay hay : groupHaystacks(g)) {
            if (normalizeModName(hay.text()).contains(compactQuery)) return true;
        }
        return matchesAny(query, groupHaystacks(g));
    }

    /** Unicode-case and separator-insensitive mod identity, e.g. "Item-Scroller" = "item scroller". */
    private static final Map<String, String> NORMALIZED_MOD_CACHE = new ConcurrentHashMap<>();

    static String normalizeModName(String value) {
        if (value == null) return "";
        String cached = NORMALIZED_MOD_CACHE.get(value);
        if (cached != null) return cached;
        String result = computeNormalizedModName(value);
        if (NORMALIZED_MOD_CACHE.size() >= 4096) NORMALIZED_MOD_CACHE.clear();
        NORMALIZED_MOD_CACHE.put(value, result);
        return result;
    }

    private static String computeNormalizedModName(String value) {
        String normalized = Normalizer.normalize(MalilibCompat.stripFormatting(value), Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(normalized.length());
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (Character.isLetterOrDigit(c)) out.append(c);
        }
        return out.toString();
    }

    /** Stable ordering of match positions from strongest (name/pinyin) to weakest (comment-only). */
    public static List<Integer> qualityOrder(List<Integer> qualities) {
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < qualities.size(); i++) idx.add(i);
        idx.sort((a, b) -> Integer.compare(qualities.get(b), qualities.get(a)));
        return idx;
    }}

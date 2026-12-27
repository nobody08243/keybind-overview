package com.keybindoverview;

import java.io.BufferedReader;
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
    }

    /** token -> extra separator-aware variants, applied to KEY haystacks only. */
    private static final Map<String, List<String>> ALIASES = new HashMap<>();
    private static final Map<String, List<String>> TOKEN_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, String[]> PINYIN_CACHE = new ConcurrentHashMap<>();
    private static final int PINYIN_CACHE_LIMIT = 4096;
    private static volatile Map<Character, String[]> pinyinTable;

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

    /**
     * Pinyin variants for a string containing CJK.
     *
     * @return {primary full pinyin, initials, then alternates for polyphonic characters},
     *         or null when the string has no CJK at all
     */
    private static String[] pinyinVariants(String s) {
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
        String[] cached = PINYIN_CACHE.get(s);
        if (cached != null) return cached;

        Map<Character, String[]> table = pinyinTable();
        StringBuilder full = new StringBuilder();
        StringBuilder initials = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            String[] py = table.get(c);
            if (py != null && py.length > 0) {
                full.append(py[0]);
                initials.append(py[0].charAt(0));
            } else {
                char lower = Character.toLowerCase(c);
                full.append(lower);
                if (Character.isLetterOrDigit(lower)) initials.append(lower);
            }
        }

        List<String> out = new ArrayList<>();
        out.add(full.toString());
        out.add(initials.toString());
        // one alternate reading per position keeps the variant count bounded
        for (int i = 0; i < s.length() && out.size() < 8; i++) {
            String[] py = table.get(s.charAt(i));
            if (py == null || py.length < 2) continue;
            for (int r = 1; r < py.length && out.size() < 8; r++) {
                StringBuilder alt = new StringBuilder();
                for (int j = 0; j < s.length(); j++) {
                    char c = s.charAt(j);
                    String[] pj = table.get(c);
                    if (pj != null && pj.length > 0) {
                        alt.append(j == i ? py[r] : pj[0]);
                    } else {
                        alt.append(Character.toLowerCase(c));
                    }
                }
                out.add(alt.toString());
            }
        }

        String[] arr = out.toArray(new String[0]);
        if (PINYIN_CACHE.size() > PINYIN_CACHE_LIMIT) PINYIN_CACHE.clear();
        PINYIN_CACHE.put(s, arr);
        return arr;
    }

    // ------------------------------------------------------------------ matching

    /** @return 2 = strong match, 1 = only a weak marker matched, 0 = no match. */
    private static int tokenQuality(String token, List<Hay> hays) {
        List<String> keyVariants = ALIASES.get(token);
        // A one or two character token must not match inside a word ("k" must not hit
        // "Pick up"), otherwise "ctrl k" happily returns every plain-Ctrl binding.
        boolean shortToken = token.length() <= 2;
        int best = 0;
        for (Hay h : hays) {
            if (h == null || h.text() == null || h.text().isEmpty()) continue;
            String lower = h.text().toLowerCase(Locale.ROOT);
            int kind = h.kind();
            if (kind == KEY) {
                if (containsBounded(lower, token)) return 2;
                if (keyVariants != null) {
                    for (String v : keyVariants) {
                        if (containsBounded(lower, v)) return 2;
                    }
                }
            } else if (kind == WEAK) {
                if (lower.contains(token) && best < 1) best = 1;
            } else {
                boolean hit = shortToken ? containsBounded(lower, token) : lower.contains(token);
                if (hit) return 2;
                String[] py = pinyinVariants(h.text());
                if (py != null) {
                    for (String variant : py) {
                        // Pinyin has no separators, so a short token may only match from the
                        // start - otherwise "k" would hit the middle of "diuqi".
                        boolean ok = shortToken
                                ? (variant.equals(token) || variant.startsWith(token))
                                : variant.contains(token);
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
        List<Hay> h = new ArrayList<>(8);
        h.add(Hay.name(e.display()));
        h.add(Hay.name(e.rawName()));
        h.add(Hay.name(e.id()));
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
        return matchQuality(query, entryHaystacks(e, g)) > 0;
    }

    /** 0 = no match, 1 = weak-only, 2 = real match. */
    public static int entryQuality(String query, KeybindGroups.BindEntry e, KeybindGroups.Group g) {
        return matchQuality(query, entryHaystacks(e, g));
    }

    /** True when every token of the query matches the group name / id. */
    public static boolean matchesGroup(String query, KeybindGroups.Group g) {
        if (tokens(query).isEmpty()) return false;
        return matchesAny(query, groupHaystacks(g));
    }
}

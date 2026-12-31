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
            return new Parsed(null, true, t.getClass().getSimpleName(), false, false, false, false,
                    false, Map.of(), false, Map.of(), List.of("json"));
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
}
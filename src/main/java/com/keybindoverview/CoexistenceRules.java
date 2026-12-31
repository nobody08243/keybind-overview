package com.keybindoverview;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/** Versioned JSON schema and mutable user state, kept independent of Minecraft for testing. */
public final class CoexistenceRules {
    public static final int SCHEMA_VERSION = 1;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private CoexistenceRules() {}

    public record UserRule(CoexistencePair pair, boolean enabled) {}
    public record ParseResult(State state, List<String> warnings) {}
    public static final class SchemaException extends Exception {
        private final String code;

        public SchemaException(String code, String message) {
            super(message);
            this.code = code;
        }

        public SchemaException(String code, String message, Throwable cause) {
            super(message, cause);
            this.code = code;
        }

        public String code() { return code; }
    }

    public enum Origin { BUILT_IN, USER }

    public record RuleView(CoexistencePair pair, Origin origin, boolean enabled,
                           CoexistenceRule builtIn) {
        public boolean active() { return enabled; }
        public boolean deletable() { return origin == Origin.USER; }
        public String id() {
            return origin == Origin.BUILT_IN && builtIn != null ? builtIn.id() : "user:" + pair.key();
        }
    }

    public static final class State {
        private boolean smartFilterEnabled;
        private final Map<String, CoexistenceRule> builtInsById;
        private final Map<String, CoexistenceRule> builtInsByPair;
        private final Map<String, UserRule> users = new LinkedHashMap<>();
        private final Set<String> disabledBuiltIns = new LinkedHashSet<>();

        public State(boolean enabled, List<CoexistenceRule> builtIns) {
            this.smartFilterEnabled = enabled;
            Map<String, CoexistenceRule> ids = new LinkedHashMap<>();
            Map<String, CoexistenceRule> pairs = new LinkedHashMap<>();
            for (CoexistenceRule rule : builtIns) {
                ids.put(rule.id(), rule);
                pairs.put(rule.pair().key(), rule);
            }
            this.builtInsById = Map.copyOf(ids);
            this.builtInsByPair = Map.copyOf(pairs);
        }

        public State copy() {
            State copy = new State(smartFilterEnabled, List.copyOf(builtInsById.values()));
            copy.users.putAll(users);
            copy.disabledBuiltIns.addAll(disabledBuiltIns);
            return copy;
        }

        public boolean smartFilterEnabled() { return smartFilterEnabled; }
        public void smartFilterEnabled(boolean enabled) { smartFilterEnabled = enabled; }
        public List<CoexistenceRule> builtIns() { return List.copyOf(builtInsById.values()); }
        public Map<String, UserRule> userRules() { return Map.copyOf(users); }
        public Set<String> disabledBuiltIns() { return Set.copyOf(disabledBuiltIns); }

        public Optional<RuleView> find(CoexistencePair pair) {
            if (pair == null) return Optional.empty();
            CoexistenceRule builtIn = builtInsByPair.get(pair.key());
            if (builtIn != null) {
                return Optional.of(new RuleView(pair, Origin.BUILT_IN,
                        !disabledBuiltIns.contains(builtIn.id()), builtIn));
            }
            UserRule user = users.get(pair.key());
            return user == null ? Optional.empty()
                    : Optional.of(new RuleView(pair, Origin.USER, user.enabled(), null));
        }

        public boolean isConfirmed(CoexistencePair pair) {
            return find(pair).map(RuleView::active).orElse(false);
        }

        public Set<CoexistencePair> confirmedPairs() {
            Set<CoexistencePair> out = new LinkedHashSet<>();
            for (RuleView view : allRules()) if (view.active()) out.add(view.pair());
            return out;
        }

        public List<RuleView> allRules() {
            List<RuleView> out = new ArrayList<>();
            for (CoexistenceRule rule : builtInsById.values()) {
                out.add(new RuleView(rule.pair(), Origin.BUILT_IN,
                        !disabledBuiltIns.contains(rule.id()), rule));
            }
            for (UserRule user : users.values()) {
                if (!builtInsByPair.containsKey(user.pair().key())) {
                    out.add(new RuleView(user.pair(), Origin.USER, user.enabled(), null));
                }
            }
            out.sort(Comparator.comparing(RuleView::pair));
            return out;
        }

        /** Marking a known built-in pair also restores a previous built-in disable. */
        public void mark(String firstId, String secondId) {
            CoexistencePair pair = CoexistencePair.of(firstId, secondId);
            CoexistenceRule builtIn = builtInsByPair.get(pair.key());
            if (builtIn != null) {
                disabledBuiltIns.remove(builtIn.id());
                users.remove(pair.key());
            } else {
                users.put(pair.key(), new UserRule(pair, true));
            }
        }

        public void setRuleEnabled(CoexistencePair pair, boolean enabled) {
            if (enabled) {
                if (builtInsByPair.containsKey(pair.key()) || users.containsKey(pair.key())) restore(pair);
                else mark(pair.firstId(), pair.secondId());
            } else {
                disable(pair);
            }
        }

        public void disable(CoexistencePair pair) {
            CoexistenceRule builtIn = builtInsByPair.get(pair.key());
            if (builtIn != null) disabledBuiltIns.add(builtIn.id());
            else if (users.containsKey(pair.key())) users.put(pair.key(), new UserRule(pair, false));
        }

        public void restore(CoexistencePair pair) {
            CoexistenceRule builtIn = builtInsByPair.get(pair.key());
            if (builtIn != null) disabledBuiltIns.remove(builtIn.id());
            else if (users.containsKey(pair.key())) users.put(pair.key(), new UserRule(pair, true));
        }

        public boolean deleteUser(CoexistencePair pair) {
            return !builtInsByPair.containsKey(pair.key()) && users.remove(pair.key()) != null;
        }

        /** Delete a user rule, or persist a removable disabled override for a built-in. */
        public boolean deleteRule(CoexistencePair pair) {
            if (pair == null) return false;
            CoexistenceRule builtIn = builtInsByPair.get(pair.key());
            if (builtIn != null) return disabledBuiltIns.add(builtIn.id());
            return users.remove(pair.key()) != null;
        }

        public void resetRules() {
            users.clear();
            disabledBuiltIns.clear();
        }
    }

    public static List<CoexistenceRule> readBuiltIns(InputStream input) throws IOException, SchemaException {
        if (input == null) throw new SchemaException("missing", "Built-in coexistence resource is missing");
        final JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) throw new SchemaException("type", "Built-in root is not an object");
            root = parsed.getAsJsonObject();
        } catch (SchemaException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new SchemaException("parse", "Built-in JSON is malformed", e);
        }
        requireSchema(root);
        if (!root.has("rules") || !root.get("rules").isJsonArray()) {
            throw new SchemaException("type", "Built-in rules must be an array");
        }
        List<CoexistenceRule> out = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        Set<String> pairs = new LinkedHashSet<>();
        int index = 0;
        for (JsonElement element : root.getAsJsonArray("rules")) {
            try {
                CoexistenceRule rule = readBuiltIn(element, index);
                if (!ids.add(rule.id()) || !pairs.add(rule.pair().key())) {
                    throw new IllegalArgumentException("Duplicate built-in rule ID or pair");
                }
                out.add(rule);
            } catch (RuntimeException e) {
                throw new SchemaException("type", "Invalid built-in rule at index " + index, e);
            }
            index++;
        }
        return List.copyOf(out);
    }

    private static CoexistenceRule readBuiltIn(JsonElement element, int index) {
        JsonObject obj = element.getAsJsonObject();
        CoexistencePair pair = CoexistencePair.of(requiredString(obj, "firstId"), requiredString(obj, "secondId"));
        List<CoexistenceRule.Evidence> evidence = new ArrayList<>();
        if (!obj.has("evidence") || !obj.get("evidence").isJsonArray()) {
            throw new IllegalArgumentException("Evidence is required");
        }
        for (JsonElement item : obj.getAsJsonArray("evidence")) {
            JsonObject source = item.getAsJsonObject();
            evidence.add(new CoexistenceRule.Evidence(
                    requiredString(source, "repository"), requiredString(source, "commit"),
                    requiredString(source, "file"), requiredString(source, "method"),
                    source.get("line").getAsInt()));
        }
        if (evidence.isEmpty()) throw new IllegalArgumentException("Evidence cannot be empty at " + index);
        return new CoexistenceRule(requiredString(obj, "id"), pair,
                optionalString(obj, "category", "uncategorized"), requiredString(obj, "reasonKey"),
                optionalString(obj, "contextKey", ""), optionalString(obj, "sourceVersion", ""), evidence);
    }

    /** Tolerant for local config loading; strict for import (any warning rejects the import). */
    public static ParseResult readUser(String json, List<CoexistenceRule> builtIns, boolean strict)
            throws SchemaException {
        final JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) throw new SchemaException("type", "Config root is not an object");
            root = parsed.getAsJsonObject();
        } catch (SchemaException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new SchemaException("parse", "Config JSON is malformed", e);
        }
        requireSchema(root);
        State state = new State(false, builtIns);
        List<String> warnings = new ArrayList<>();
        if (strict) {
            Set<String> knownFields = Set.of(
                    "schemaVersion", "smartFilterEnabled", "userRules", "disabledBuiltInRules");
            for (String field : root.keySet()) {
                if (!knownFields.contains(field)) {
                    throw new SchemaException("type", "Unknown config field: " + field);
                }
            }
        }
        if (root.has("smartFilterEnabled")) {
            if (isBoolean(root.get("smartFilterEnabled"))) {
                state.smartFilterEnabled(root.get("smartFilterEnabled").getAsBoolean());
            } else warnings.add("smartFilterEnabled");
        }
        if (root.has("userRules")) {
            if (!root.get("userRules").isJsonArray()) {
                warnings.add("userRules");
            } else {
                int index = 0;
                for (JsonElement element : root.getAsJsonArray("userRules")) {
                    try {
                        JsonObject obj = element.getAsJsonObject();
                        CoexistencePair pair = CoexistencePair.of(
                                requiredString(obj, "firstId"), requiredString(obj, "secondId"));
                        boolean enabled = !obj.has("enabled") || obj.get("enabled").getAsBoolean();
                        state.users.put(pair.key(), new UserRule(pair, enabled));
                    } catch (RuntimeException e) {
                        warnings.add("userRules[" + index + "]");
                    }
                    index++;
                }
            }
        }
        if (root.has("disabledBuiltInRules")) {
            if (!root.get("disabledBuiltInRules").isJsonArray()) {
                warnings.add("disabledBuiltInRules");
            } else {
                int index = 0;
                for (JsonElement element : root.getAsJsonArray("disabledBuiltInRules")) {
                    try {
                        String id = element.getAsString();
                        if (id.isBlank() || id.length() > 256) throw new IllegalArgumentException("Bad ID");
                        state.disabledBuiltIns.add(id);
                    } catch (RuntimeException e) {
                        warnings.add("disabledBuiltInRules[" + index + "]");
                    }
                    index++;
                }
            }
        }
        if (strict && !warnings.isEmpty()) throw new SchemaException("type", "Invalid fields: " + warnings);
        return new ParseResult(state, List.copyOf(warnings));
    }

    public static String writeUser(State state) {
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", SCHEMA_VERSION);
        root.addProperty("smartFilterEnabled", state.smartFilterEnabled());
        JsonArray users = new JsonArray();
        for (UserRule user : state.userRules().values().stream()
                .sorted(Comparator.comparing(UserRule::pair)).toList()) {
            JsonObject item = new JsonObject();
            item.addProperty("firstId", user.pair().firstId());
            item.addProperty("secondId", user.pair().secondId());
            item.addProperty("enabled", user.enabled());
            users.add(item);
        }
        root.add("userRules", users);
        JsonArray disabled = new JsonArray();
        for (String id : new TreeSet<>(state.disabledBuiltIns())) disabled.add(id);
        root.add("disabledBuiltInRules", disabled);
        return GSON.toJson(root) + "\n";
    }

    private static void requireSchema(JsonObject root) throws SchemaException {
        int version = SCHEMA_VERSION;
        if (root.has("schemaVersion")) {
            try {
                version = root.get("schemaVersion").getAsInt();
            } catch (RuntimeException e) {
                throw new SchemaException("version", "Invalid schema version", e);
            }
        }
        if (version < 1 || version > SCHEMA_VERSION) {
            throw new SchemaException("version", "Unsupported schema version " + version);
        }
    }

    private static String requiredString(JsonObject obj, String name) {
        String value = optionalString(obj, name, "");
        if (value.isBlank()) throw new IllegalArgumentException("Missing " + name);
        return value;
    }

    private static String optionalString(JsonObject obj, String name, String fallback) {
        return obj.has(name) && obj.get(name).isJsonPrimitive() ? obj.get(name).getAsString() : fallback;
    }

    private static boolean isBoolean(JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean();
    }

    /** Language key for a relationship level tag (HARD/SOFT/POTENTIAL). */
    public static String levelLabelKey(String level) {
        String s = level == null ? "" : level.toLowerCase(java.util.Locale.ROOT);
        return "gui.keybindoverview.coexistence_level_" + (List.of("hard", "soft", "potential").contains(s) ? s : "soft");
    }
}

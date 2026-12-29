package com.keybindoverview;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Versioned, local-only, shareable mod-group coexistence catalogs. */
public final class CoexistenceCatalogs {
    public static final int SCHEMA_VERSION = 1;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9_.-]{0,127}");
    private static final Set<String> ROOT_FIELDS = Set.of(
            "schemaVersion", "id", "name", "author", "description", "enabled", "groups");
    private static final Set<String> GROUP_FIELDS = Set.of("id", "name", "description", "mods");

    private CoexistenceCatalogs() {}

    public record Group(String id, String name, String description, List<String> mods) {
        public Group {
            id = id == null ? "" : id.trim();
            name = name == null ? "" : name.trim();
            description = description == null ? "" : description.trim();
            LinkedHashSet<String> normalized = new LinkedHashSet<>();
            if (mods != null) for (String mod : mods) {
                String value = normalizeModId(mod);
                if (!value.isEmpty()) normalized.add(value);
            }
            mods = List.copyOf(normalized);
        }

        public boolean usable() { return mods.size() >= 2; }
    }

    public record Catalog(String id, String name, String author, String description,
                          boolean enabled, List<Group> groups) {
        public Catalog {
            id = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
            name = name == null ? "" : name.trim();
            author = author == null ? "" : author.trim();
            description = description == null ? "" : description.trim();
            groups = groups == null ? List.of() : List.copyOf(groups);
        }

        public Catalog enabled(boolean value) {
            return new Catalog(id, name, author, description, value, groups);
        }
    }

    /** A valid catalog, or an invalid file whose error remains visible in the manager. */
    public record View(Catalog catalog, java.nio.file.Path file, boolean builtIn,
                       boolean personalOverride, String error) {
        public boolean valid() { return catalog != null && error == null; }
        public String displayName() {
            return catalog != null ? catalog.name() : file == null ? "?" : file.getFileName().toString();
        }
    }

    public static final class SchemaException extends Exception {
        public SchemaException(String message) { super(message); }
        public SchemaException(String message, Throwable cause) { super(message, cause); }
    }

    public static String normalizeModId(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean validId(String value) {
        String id = normalizeModId(value);
        return ID.matcher(id).matches();
    }

    public static String safeFileName(String id) {
        if (!validId(id)) throw new IllegalArgumentException("Invalid catalog ID");
        return normalizeModId(id) + ".json";
    }

    public static Catalog parse(String json) throws SchemaException {
        final JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) throw new SchemaException("Root must be a JSON object");
            root = parsed.getAsJsonObject();
        } catch (SchemaException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new SchemaException("Malformed JSON: " + e.getMessage(), e);
        }
        unknownFields(root, ROOT_FIELDS, "catalog");
        int version = requiredInt(root, "schemaVersion");
        if (version != SCHEMA_VERSION) throw new SchemaException("Unsupported schemaVersion " + version
                + "; supported version is " + SCHEMA_VERSION);
        String id = normalizeModId(requiredString(root, "id"));
        if (!validId(id)) throw new SchemaException("id must be lowercase and match " + ID.pattern());
        String name = requiredString(root, "name");
        if (!root.has("enabled") || !isBoolean(root.get("enabled"))) {
            throw new SchemaException("enabled must be a boolean");
        }
        if (!root.has("groups") || !root.get("groups").isJsonArray()) {
            throw new SchemaException("groups must be an array");
        }
        List<Group> groups = new ArrayList<>();
        Set<String> groupIds = new LinkedHashSet<>();
        int index = 0;
        for (JsonElement element : root.getAsJsonArray("groups")) {
            String at = "groups[" + index + "]";
            if (!element.isJsonObject()) throw new SchemaException(at + " must be an object");
            JsonObject obj = element.getAsJsonObject();
            unknownFields(obj, GROUP_FIELDS, at);
            String groupId = obj.has("id") ? optionalString(obj, "id", "") : "group-" + (index + 1);
            groupId = normalizeModId(groupId);
            if (!validId(groupId)) throw new SchemaException(at + ".id is invalid");
            if (!groupIds.add(groupId)) throw new SchemaException("Duplicate group id: " + groupId);
            String groupName = optionalString(obj, "name", groupId);
            if (!obj.has("mods") || !obj.get("mods").isJsonArray()) {
                throw new SchemaException(at + ".mods must be an array");
            }
            List<String> mods = new ArrayList<>();
            int modIndex = 0;
            for (JsonElement mod : obj.getAsJsonArray("mods")) {
                if (!mod.isJsonPrimitive() || !mod.getAsJsonPrimitive().isString()) {
                    throw new SchemaException(at + ".mods[" + modIndex + "] must be a string");
                }
                String value = normalizeModId(mod.getAsString());
                if (!value.isEmpty() && !validId(value)) {
                    throw new SchemaException(at + ".mods[" + modIndex + "] has invalid mod ID: " + value);
                }
                if (!value.isEmpty() && !mods.contains(value)) mods.add(value);
                modIndex++;
            }
            groups.add(new Group(groupId, groupName, optionalString(obj, "description", ""), mods));
            index++;
        }
        return new Catalog(id, name, optionalString(root, "author", ""),
                optionalString(root, "description", ""), root.get("enabled").getAsBoolean(), groups);
    }

    public static String write(Catalog catalog) {
        if (!validId(catalog.id()) || catalog.name().isBlank()) {
            throw new IllegalArgumentException("Catalog requires a valid ID and name");
        }
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", SCHEMA_VERSION);
        root.addProperty("id", catalog.id());
        root.addProperty("name", catalog.name());
        root.addProperty("author", catalog.author());
        root.addProperty("description", catalog.description());
        root.addProperty("enabled", catalog.enabled());
        JsonArray groups = new JsonArray();
        for (Group group : catalog.groups()) {
            JsonObject obj = new JsonObject();
            obj.addProperty("id", group.id());
            obj.addProperty("name", group.name());
            obj.addProperty("description", group.description());
            JsonArray mods = new JsonArray();
            group.mods().forEach(mods::add);
            obj.add("mods", mods);
            groups.add(obj);
        }
        root.add("groups", groups);
        return GSON.toJson(root) + "\n";
    }

    /** Expands enabled mod groups to binding pairs. Same-mod and one-mod groups never hide a pair. */
    public static Set<CoexistencePair> activePairs(Collection<Catalog> catalogs,
                                                    Collection<CoexistenceFilter.Binding> bindings) {
        Set<CoexistencePair> out = new LinkedHashSet<>();
        List<CoexistenceFilter.Binding> ordered = bindings.stream()
                .sorted(Comparator.comparing(CoexistenceFilter.Binding::id)).toList();
        for (Catalog catalog : catalogs) {
            if (catalog == null || !catalog.enabled()) continue;
            for (Group group : catalog.groups()) {
                if (!group.usable()) continue;
                Set<String> mods = new LinkedHashSet<>(group.mods());
                for (int i = 0; i < ordered.size(); i++) {
                    CoexistenceFilter.Binding a = ordered.get(i);
                    if (!mods.contains(normalizeModId(a.groupKey()))) continue;
                    for (int j = i + 1; j < ordered.size(); j++) {
                        CoexistenceFilter.Binding b = ordered.get(j);
                        if (a.groupKey().equalsIgnoreCase(b.groupKey())) continue;
                        if (!mods.contains(normalizeModId(b.groupKey()))) continue;
                        CoexistencePair pair = CoexistencePair.safe(a.id(), b.id());
                        if (pair != null) out.add(pair);
                    }
                }
            }
        }
        return out;
    }

    public static Set<CoexistencePair> mergePairs(Collection<CoexistencePair> legacy,
                                                   Collection<CoexistencePair> catalogs) {
        Set<CoexistencePair> out = new LinkedHashSet<>();
        if (legacy != null) out.addAll(legacy);
        if (catalogs != null) out.addAll(catalogs);
        return out;
    }

    private static void unknownFields(JsonObject obj, Set<String> known, String at) throws SchemaException {
        for (String field : obj.keySet()) if (!known.contains(field)) {
            throw new SchemaException(at + " has unknown field: " + field);
        }
    }

    private static int requiredInt(JsonObject obj, String field) throws SchemaException {
        if (!obj.has(field) || !obj.get(field).isJsonPrimitive()
                || !obj.get(field).getAsJsonPrimitive().isNumber()) {
            throw new SchemaException(field + " must be an integer");
        }
        try { return obj.get(field).getAsBigDecimal().intValueExact(); }
        catch (RuntimeException e) { throw new SchemaException(field + " must be an integer", e); }
    }

    private static String requiredString(JsonObject obj, String field) throws SchemaException {
        if (!obj.has(field) || !obj.get(field).isJsonPrimitive()
                || !obj.get(field).getAsJsonPrimitive().isString()) {
            throw new SchemaException(field + " must be a string");
        }
        String value = obj.get(field).getAsString().trim();
        if (value.isEmpty()) throw new SchemaException(field + " cannot be blank");
        return value;
    }

    private static String optionalString(JsonObject obj, String field, String fallback) throws SchemaException {
        if (!obj.has(field)) return fallback;
        if (!obj.get(field).isJsonPrimitive() || !obj.get(field).getAsJsonPrimitive().isString()) {
            throw new SchemaException(field + " must be a string");
        }
        return obj.get(field).getAsString();
    }

    private static boolean isBoolean(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean();
    }
}

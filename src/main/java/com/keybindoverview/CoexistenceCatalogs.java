package com.keybindoverview;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Versioned, local-only catalogs of specific functions that are allowed to share a key. */
public final class CoexistenceCatalogs {
    public static final int SCHEMA_VERSION = 2;
    private static final String LEGACY_PREFIX = "legacy-v1: ";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9_.-]{0,127}");
    private static final Set<String> ROOT_FIELDS = Set.of(
            "schemaVersion", "id", "name", "author", "description", "enabled", "groups");
    private static final Set<String> GROUP_FIELDS = Set.of("id", "name", "description", "functions");
    private static final Set<String> FUNCTION_FIELDS = Set.of("modId", "keybindingId");

    private CoexistenceCatalogs() {}

    /** Stable function identity. It deliberately contains no key, key signature or display text. */
        public static final long MAX_CATALOG_BYTES = 8L * 1024L * 1024L;
    public static boolean isSizeAllowed(long bytes) { return bytes >= 0L && bytes <= MAX_CATALOG_BYTES; }

    public static boolean isDefaultCatalogLabel(String id, String name, String localizedDefault) {
        return "local-coexistence".equals(id) && name != null
                && ("Default Coexistence Catalog".equals(name)
                    || (localizedDefault != null && !localizedDefault.isBlank() && localizedDefault.equals(name)));
    }

    public static String displayLabel(Catalog c, String fallback, String localizedDefault) {
        if (c != null && isDefaultCatalogLabel(c.id(), c.name(), localizedDefault)) return localizedDefault;
        return c != null && c.name() != null ? c.name() : fallback;
    }

    public record FunctionRef(String modId, String keybindingId) {
        public FunctionRef {
            modId = normalizeModId(modId);
            keybindingId = keybindingId == null ? "" : keybindingId.trim();
        }
        public boolean valid() {
            return validId(modId) && !keybindingId.isBlank() && keybindingId.length() <= 512;
        }
        public String key() { return modId + "\n" + keybindingId; }
        public boolean matches(CoexistenceFilter.Binding binding) {
            return valid() && modId.equals(normalizeModId(binding.modId()))
                    && keybindingId.equals(binding.id());
        }
    }

    public record Group(String id, String name, String description, List<FunctionRef> functions) {
        public Group {
            id = id == null ? "" : id.trim();
            name = name == null ? "" : name.trim();
            description = description == null ? "" : description.trim();
            java.util.LinkedHashMap<String, FunctionRef> normalized = new java.util.LinkedHashMap<>();
            if (functions != null) for (FunctionRef function : functions) {
                if (function != null) normalized.putIfAbsent(function.key(), function);
            }
            functions = List.copyOf(normalized.values());
        }
        public boolean usable() { return functions.size() >= 2; }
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

    /** A valid catalog, or an invalid/legacy file whose error remains visible in the manager. */
    public record View(Catalog catalog, java.nio.file.Path file, boolean builtIn,
                       boolean personalOverride, String error) {
        public boolean valid() { return catalog != null && error == null; }
        public boolean legacy() { return error != null && error.contains(LEGACY_PREFIX); }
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

    /** First broken custom catalog file that is not the protected default catalog (or null). */
    public static java.nio.file.Path firstBrokenCustomFile(java.util.List<View> views) {
        if (views == null) return null;
        for (View v : views) {
            if (v == null || v.error() == null || v.file() == null) continue;
            if (v.builtIn() || "local-coexistence.json".equals(v.file().getFileName().toString())) continue;
            return v.file();
        }
        return null;
    }

    public static String safeFileName(String id) {
        if (!validId(id)) throw new IllegalArgumentException("Invalid catalog ID");
        return normalizeModId(id) + ".json";
    }

    /** Strips the vanilla I18n error prefix from legacy group names produced by zero-arg template lookup. */
    public static String cleanGroupName(String raw) {
        String s = raw == null ? "" : raw;
        while (s.startsWith("Format error: ")) s = s.substring("Format error: ".length()).trim();
        return s;
    }

    public static Catalog parse(String json) throws SchemaException {
        JsonObject root = root(json);
        unknownFields(root, ROOT_FIELDS, "catalog");
        int version = requiredInt(root, "schemaVersion");
        if (version == 1) throw new SchemaException(LEGACY_PREFIX
                + "Schema v1 mod-only groups are not applied. Use Migrate to create a disabled v2 copy "
                + "and select specific functions. The original file is left unchanged.");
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
            String groupName = cleanGroupName(optionalString(obj, "name", groupId));
            if (!obj.has("functions") || !obj.get("functions").isJsonArray()) {
                throw new SchemaException(at + ".functions must be an array");
            }
            List<FunctionRef> functions = new ArrayList<>();
            int functionIndex = 0;
            for (JsonElement function : obj.getAsJsonArray("functions")) {
                String fat = at + ".functions[" + functionIndex + "]";
                if (!function.isJsonObject()) throw new SchemaException(fat + " must be an object");
                JsonObject ref = function.getAsJsonObject();
                unknownFields(ref, FUNCTION_FIELDS, fat);
                FunctionRef value = new FunctionRef(requiredString(ref, "modId"),
                        requiredString(ref, "keybindingId"));
                if (!value.valid()) throw new SchemaException(fat + " has an invalid function identity");
                functions.add(value);
                functionIndex++;
            }
            groups.add(new Group(groupId, groupName, optionalString(obj, "description", ""), functions));
            index++;
        }
        return new Catalog(id, name, optionalString(root, "author", ""),
                optionalString(root, "description", ""), root.get("enabled").getAsBoolean(), groups);
    }

    /** Creates an unsaved, disabled v2 metadata copy. Mod-only rules cannot be converted safely. */
    public static Catalog legacyTemplate(String json, String fallbackId) throws SchemaException {
        JsonObject root = root(json);
        if (requiredInt(root, "schemaVersion") != 1) {
            throw new SchemaException("Only schema v1 catalogs need migration");
        }
        String base = normalizeModId(optionalString(root, "id", fallbackId));
        if (!validId(base)) base = "legacy-catalog";
        if (base.length() > 123) base = base.substring(0, 123);
        String id = base.endsWith("-v2") ? base : base + "-v2";
        String name = optionalString(root, "name", base);
        return new Catalog(id, name.isBlank() ? id : name, optionalString(root, "author", ""),
                optionalString(root, "description", ""), false, List.of());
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
            if (!validId(group.id()) || group.name().isBlank()) {
                throw new IllegalArgumentException("Every group requires a valid ID and name");
            }
            JsonObject obj = new JsonObject();
            obj.addProperty("id", group.id());
            obj.addProperty("name", group.name());
            obj.addProperty("description", group.description());
            JsonArray functions = new JsonArray();
            for (FunctionRef function : group.functions()) {
                if (!function.valid()) throw new IllegalArgumentException("Invalid function identity");
                JsonObject ref = new JsonObject();
                ref.addProperty("modId", function.modId());
                ref.addProperty("keybindingId", function.keybindingId());
                functions.add(ref);
            }
            obj.add("functions", functions);
            groups.add(obj);
        }
        root.add("groups", groups);
        return GSON.toJson(root) + "\n";
    }

    /**
     * Expands function groups to exact binding pairs, regardless of the currently bound keys.
     * Indexes bindings once by normalized (modId, id) so lookup is O(B + G * F^2) instead of
     * scanning all bindings for every pair of functions in every group.
     */
    public static Set<CoexistencePair> activePairs(Collection<Catalog> catalogs,
                                                    Collection<CoexistenceFilter.Binding> bindings) {
        if (catalogs == null || catalogs.isEmpty() || bindings == null || bindings.isEmpty()) {
            return Set.of();
        }
        java.util.Map<String, List<CoexistenceFilter.Binding>> byRef = new java.util.HashMap<>();
        for (CoexistenceFilter.Binding binding : bindings) {
            if (binding == null) continue;
            String key = normalizeModId(binding.modId()) + "\n" + binding.id();
            byRef.computeIfAbsent(key, k -> new ArrayList<>(1)).add(binding);
        }
        Set<CoexistencePair> out = new LinkedHashSet<>();
        for (Catalog catalog : catalogs) {
            if (catalog == null || !catalog.enabled()) continue;
            for (Group group : catalog.groups()) {
                if (!group.usable()) continue;
                List<FunctionRef> functions = group.functions();
                for (int i = 0; i < functions.size(); i++) {
                    FunctionRef refA = functions.get(i);
                    if (!refA.valid()) continue;
                    List<CoexistenceFilter.Binding> matchesA = byRef.get(refA.key());
                    if (matchesA == null) continue;
                    for (int j = i + 1; j < functions.size(); j++) {
                        FunctionRef refB = functions.get(j);
                        if (!refB.valid()) continue;
                        List<CoexistenceFilter.Binding> matchesB = byRef.get(refB.key());
                        if (matchesB == null) continue;
                        for (CoexistenceFilter.Binding a : matchesA) {
                            for (CoexistenceFilter.Binding b : matchesB) {
                                if (a == b) continue;
                                CoexistencePair pair = CoexistencePair.safe(a.id(), b.id());
                                if (pair != null) out.add(pair);
                            }
                        }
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

    private static JsonObject root(String json) throws SchemaException {
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) throw new SchemaException("Root must be a JSON object");
            return parsed.getAsJsonObject();
        } catch (SchemaException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new SchemaException("Malformed JSON: " + e.getMessage(), e);
        }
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

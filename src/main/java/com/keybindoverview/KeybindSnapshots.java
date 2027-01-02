package com.keybindoverview;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Snapshot export / import and named profiles.
 *
 * <p>One JSON schema is used for both exported snapshots and saved profiles, so "load a
 * profile" and "import a snapshot" are the same code path. Every binding carries a stable
 * {@code id} (translation key for vanilla bindings, mod+name for malilib hotkeys) plus, for
 * malilib, the raw storage string so an import restores the exact combo format that mod uses.
 */
public final class KeybindSnapshots {

    public static final int SCHEMA_VERSION = 1;

    /**
     * Callback used to record undo entries. {@link #begin()} / {@link #end()} bracket a whole
     * import so hundreds of changes can be rolled back with a single Undo.
     */
    public interface UndoSink {
        default void begin() {}

        void record(KeybindGroups.BindEntry entry);

        default void end() {}
    }

    /**
     * @param errorCode null when the file was usable, otherwise a stable code for the UI
     * @param source    file the changes came from (name only)
     * @param backup    snapshot written before applying, or null
     */
    public record ApplyResult(int applied, int skipped, int missing, int failed,
                              String errorCode, String source, String backup) {
        public boolean ok() {
            return errorCode == null;
        }
    }

    private KeybindSnapshots() {}

    private static Path baseDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("keybindoverview");
    }

    public static Path exportDir() {
        return baseDir().resolve("exports");
    }

    public static Path profileDir() {
        return baseDir().resolve("profiles");
    }

    public static Path backupDir() {
        return baseDir().resolve("backups");
    }

    // ------------------------------------------------------------------ writing

    public static JsonObject toJson(Minecraft mc, List<KeybindGroups.Group> groups) {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.systemDefault());
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", SCHEMA_VERSION);
        root.addProperty("generator", "Keybind Overview");
        root.addProperty("exportedAt", now.toOffsetDateTime().toString());
        root.addProperty("minecraft", mc.getLaunchedVersion());

        JsonArray arr = new JsonArray();
        for (KeybindGroups.Group g : groups) {
            JsonObject go = new JsonObject();
            go.addProperty("mod", g.displayName());
            go.addProperty("modId", g.groupKey());
            JsonArray binds = new JsonArray();
            if (isExternalReadOnlyGroup(g.groupKey(), g.entries())) continue;
            for (KeybindGroups.BindEntry e : g.entries()) {
                binds.add(exportBindJson(e));
            }
            if (binds.isEmpty()) continue;
            go.add("binds", binds);
            arr.add(go);
        }
        root.add("groups", arr);
        return root;
    }

    /** Single exported binding JSON: keeps "id" unchanged and also writes "ruleId" for rule matching. */
    public static JsonObject exportBindJson(KeybindGroups.BindEntry e) {
        JsonObject bo = new JsonObject();
        bo.addProperty("id", e.id());
        bo.addProperty("ruleId", e.ruleId());
        bo.addProperty("name", e.display());
        bo.addProperty("rawName", e.rawName());
        bo.addProperty("keys", e.unbound() ? "" : e.keyText());
        bo.addProperty("primary", e.unbound() ? "" : e.saveKey());
        bo.addProperty("unbound", e.unbound());
        if (!e.extraKeys().isEmpty()) {
            JsonArray ex = new JsonArray();
            e.extraKeys().forEach(ex::add);
            bo.add("combo", ex);
        }
        if (e.isDefault() != null) bo.addProperty("default", e.isDefault());
        bo.addProperty("conflict", e.conflict().name());
        if (e.liveHotkey() != null) {
            bo.addProperty("raw", MalilibCompat.getHotkeyStringValue(e.liveHotkey()));
        }
        return bo;
    }

    /** Counts groups and binding entries skipped from export because they are external read-only groups. */
    public static int[] exportSkippedCounts(List<KeybindGroups.Group> groups) {
        int skippedGroups = 0, skippedEntries = 0;
        if (groups == null) return new int[]{0, 0};
        for (KeybindGroups.Group g : groups) {
            if (g != null && isExternalReadOnlyGroup(g.groupKey(), g.entries())) {
                skippedGroups++;
                skippedEntries += g.entries() == null ? 0 : g.entries().size();
            }
        }
        return new int[]{skippedGroups, skippedEntries};
    }

    private static void write(Path file, JsonObject root) throws IOException {
        JsonFileLimits.writeStringAtomically(file, new GsonBuilder().setPrettyPrinting().create().toJson(root));

    }

    /** Writes a timestamped snapshot into {@code config/keybindoverview/exports}. */
    public static Path exportSnapshot(Minecraft mc, List<KeybindGroups.Group> groups) throws IOException {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.systemDefault());
        String ts = now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
        Path f = exportDir().resolve("keybinds-" + ts + ".json");
        write(f, toJson(mc, groups));
        return f;
    }

    /** @return the sanitized file name actually used. */
    public static String saveProfile(Minecraft mc, List<KeybindGroups.Group> groups, String name)
            throws IOException {
        String safe = sanitize(name);
        if (safe == null) throw new IOException("invalid profile name");
        write(profileDir().resolve(safe + ".json"), toJson(mc, groups));
        return safe;
    }

    /**
     * Deletes a preset by the exact name shown in the list.
     *
     * @return true only when the file existed and is gone afterwards
     */
    public static boolean deleteProfile(String name) {
        Path f = resolveProfile(name);
        if (f == null) return false;
        boolean existed = Files.isRegularFile(f);
        try {
            Files.deleteIfExists(f);
        } catch (IOException ignored) {
            // fall through to the verification below
        }
        return existed && !Files.exists(f);
    }

    /** Resolves a preset file safely, refusing anything that could escape the folder. */
    public static Path resolveProfile(String name) {
        if (name == null || name.isBlank()) return null;
        if (name.contains("/") || name.contains("\\") || name.contains("..")) return null;
        return profileDir().resolve(name + ".json");
    }

    public static List<String> listProfiles() {
        return listNames(profileDir());
    }


    /**
     * Import candidates, best first: a hand-placed {@code config/keybindoverview/import.json},
     * then exported snapshots newest-first (by modification time, not by file name).
     */
    public static List<Path> importCandidates() {
        List<Path> out = new ArrayList<>();
        Path manual = baseDir().resolve("import.json");
        if (Files.isRegularFile(manual)) out.add(manual);
        try (Stream<Path> s = Files.list(exportDir())) {
            List<Path> snaps = s.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .filter(p -> !p.getFileName().toString().endsWith(".tmp"))
                    .toList();
            snaps = new ArrayList<>(snaps);
            snaps.sort(Comparator.comparingLong(KeybindSnapshots::mtime).reversed());
            out.addAll(snaps);
        } catch (IOException ignored) {
            // no exports yet
        }
        return out;
    }

    private static long mtime(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    private static List<String> listNames(Path dir) {
        try (Stream<Path> s = Files.list(dir)) {
            List<String> out = new ArrayList<>();
            s.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .forEach(p -> out.add(p.getFileName().toString().replaceFirst("\\.json$", "")));
            out.sort(String::compareToIgnoreCase);
            return out;
        } catch (IOException e) {
            return List.of();
        }
    }

    private static final Set<String> RESERVED_NAMES = Set.of(
            "con", "prn", "aux", "nul",
            "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
            "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9");

    /**
     * Turns a user-typed profile name into a safe file name.
     *
     * @return null when the name cannot be used (empty, or a Windows reserved device name)
     */
    public static String sanitize(String name) {
        if (name == null) return null;
        String out = name.trim();
        if (out.isEmpty()) return null;
        // Reject instead of silently rewriting: "a/b" must not quietly become "a_b".
        for (char c : out.toCharArray()) {
            if (!(Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == ' ' || c == '.')) return null;
        }
        while (out.endsWith(".")) out = out.substring(0, out.length() - 1);
        if (out.isEmpty()) return null;
        String base = out;
        int dot = base.indexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        if (RESERVED_NAMES.contains(base.toLowerCase(Locale.ROOT))) return null;
        return out;
    }

    public static boolean profileExists(String name) {
        String safe = sanitize(name);
        return safe != null && Files.isRegularFile(profileDir().resolve(safe + ".json"));
    }

    // ------------------------------------------------------------------ applying

    record Op(String id, boolean unbound, String primary, String raw, String modId, String ruleId) {
        Op(String id, boolean unbound, String primary, String raw, String modId) {
            this(id, unbound, primary, raw, modId, "");
        }
        Op {
            ruleId = ruleId == null ? "" : ruleId;
        }
    }

    /** True when a stored malilib storage value represents an unbound key. */
    public static boolean isUnboundRaw(String raw) {
        return raw == null || raw.isBlank() || "key.keyboard.none".equalsIgnoreCase(raw)
                || "unknown".equalsIgnoreCase(raw) || "none".equalsIgnoreCase(raw);
    }

    /**
     * Pure Undo decision (1.6.12 #3): restoring a snapshot taken while unbound must run UNBIND
     * (never SKIP just because raw is empty). Uses the same restoreAction() rules as presets.
     */
    public static RestoreAction undoMalilibAction(String oldRaw, String currentRaw) {
        boolean targetUnbound = isUnboundRaw(oldRaw);
        return restoreAction(targetUnbound, null, oldRaw, false, true);
    }

    /** Only successful non-SKIP restore/unbind operations count towards Undid N. */
    public static int countUndoRestored(boolean applied, RestoreAction action) {
        return applied && action != null && action != RestoreAction.SKIP ? 1 : 0;
    }
    private static JsonObject parse(Path file) throws IOException {
        JsonElement el = JsonParser.parseString(JsonFileLimits.readJsonWithLimit(file, JsonFileLimits.DEFAULT_MAX_BYTES));
        if (!el.isJsonObject()) throw new IOException("root is not an object");
        return el.getAsJsonObject();
    }

    /**
     * Validates the whole document and turns it into operations.
     *
     * @throws IOException with a short reason when the file cannot be trusted
     */
    static List<Op> readOps(JsonObject root) throws IOException {
        JsonElement verEl = root.get("schemaVersion");
        if (verEl == null || !verEl.isJsonPrimitive()) throw new IOException("no schemaVersion");
        int ver;
        try {
            ver = verEl.getAsInt();
        } catch (Throwable t) {
            throw new IOException("schemaVersion is not a number");
        }
        if (ver < 1 || ver > SCHEMA_VERSION) throw new IOException("unsupported schemaVersion " + ver);

        JsonElement groupsEl = root.get("groups");
        if (groupsEl == null || !groupsEl.isJsonArray()) throw new IOException("groups is not an array");

        List<Op> ops = new ArrayList<>();
        for (JsonElement g : groupsEl.getAsJsonArray()) {
            if (!g.isJsonObject()) continue;
            JsonElement bindsEl = g.getAsJsonObject().get("binds");
            if (bindsEl == null || !bindsEl.isJsonArray()) continue;
            for (JsonElement b : bindsEl.getAsJsonArray()) {
                if (!b.isJsonObject()) continue;
                JsonObject bo = b.getAsJsonObject();
                // Keep entries with a missing id so they are counted, not silently dropped -
                // otherwise applied+skipped+missing+failed never added up to the file total.
                String id = optString(bo, "id", null);
                String ruleId = optString(bo, "ruleId", "");
                boolean unbound = bo.has("unbound") && bo.get("unbound").isJsonPrimitive()
                        && bo.get("unbound").getAsBoolean();
                ops.add(new Op(id, unbound, optString(bo, "primary", ""), optString(bo, "raw", null),
                        optString(g.getAsJsonObject(), "modId", ""), ruleId));
            }
        }
        return ops;
    }

    /** @return null when the file is a usable snapshot, otherwise a stable error code. */
    public static String errorCodeForFailure(Throwable t) {
        if (t == null) return "unreadable";
        String m = String.valueOf(t.getMessage()).toLowerCase(java.util.Locale.ROOT);
        if (t instanceof JsonFileLimits.SizeLimitException || m.contains("exceeds size limit") || m.contains("size limit")) return "too_large";
        if (t instanceof JsonFileLimits.DepthLimitException || m.contains("exceeds depth limit") || m.contains("depth limit") || t instanceof StackOverflowError) return "too_deep";
        return "unreadable";
    }

    public static String validate(Path file) {
        if (file == null || !Files.isRegularFile(file)) return "missing";
        try {
            readOps(parse(file));
            return null;
        } catch (Throwable t) {
            return "unreadable";
        }
    }

    private static String writeBackup(Minecraft mc, List<KeybindGroups.Group> groups) {
        try {
            ZonedDateTime now = ZonedDateTime.now(ZoneId.systemDefault());
            String ts = now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
            Path f = backupDir().resolve("backup-" + ts + ".json");
            write(f, toJson(mc, groups));
            return displayName(f);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Applies a snapshot. The document is fully validated before anything is written, a backup
     * of the current state is taken first, and a single bad binding can no longer abort the
     * whole import or leave earlier changes unsaved.
     */
    public static ApplyResult apply(Minecraft mc, List<KeybindGroups.Group> groups, Path file, UndoSink undo) {
        if (file == null || !Files.isRegularFile(file)) {
            return new ApplyResult(0, 0, 0, 0, "missing", displayName(file), null);
        }
        List<Op> ops;
        try {
            ops = readOps(parse(file));
        } catch (Throwable t) {
            return new ApplyResult(0, 0, 0, 0, errorCodeForFailure(t), displayName(file), null);
        }

        Map<String, KeybindGroups.BindEntry> live = new HashMap<>();
        Map<String, KeybindGroups.BindEntry> liveByRuleId = new HashMap<>();
        Map<KeybindGroups.BindEntry, String> entryGroupKey = new java.util.IdentityHashMap<>();
        for (KeybindGroups.Group g : groups) {
            for (KeybindGroups.BindEntry e : g.entries()) {
                live.put(e.id(), e);
                if (e.ruleId() != null && !e.ruleId().isBlank()) {
                    liveByRuleId.putIfAbsent(e.ruleId(), e);
                }
                entryGroupKey.put(e, g.groupKey());
            }
        }

        String backup = writeBackup(mc, groups);

        int applied = 0;
        int skipped = 0;
        int missing = 0;
        int failed = 0;
        int externalSkipped = 0;
        boolean vanillaTouched = false;

        if (undo != null) undo.begin();
        try {
            for (Op op : ops) {
                KeybindGroups.BindEntry entry = resolveLiveEntry(op.id(), op.ruleId(), live, liveByRuleId);
                if (entry == null) {
                    if (op.id() == null || op.id().isBlank()) {
                        skipped++;
                    } else if (isExternalReadOnlyGroupId(op.modId())) {
                        skipped++;
                        externalSkipped++;
                    } else {
                        missing++;
                    }
                    continue;
                }
                if (isReadOnlySkipTarget(op.modId(), entryGroupKey.get(entry), entry)) {
                    skipped++;
                    externalSkipped++;
                    continue;
                }
                try {
                    if (entry.source() != null) {
                        InputConstants.Key key = op.unbound() || op.primary().isBlank()
                                ? InputConstants.UNKNOWN
                                : InputConstants.getKey(op.primary());
                        if (!op.unbound() && key.equals(InputConstants.UNKNOWN)) {
                            skipped++; // unknown key name in the snapshot
                            continue;
                        }
                        if (undo != null) undo.record(entry);
                        entry.source().setKey(key);
                        vanillaTouched = true;
                        applied++;
                    } else if (entry.liveHotkey() != null) {
                        RestoreAction action = restoreAction(op.unbound(), op.primary(), op.raw(), false, true);
                        if (action == RestoreAction.SKIP) {
                            skipped++; // blank raw on a non-unbound snapshot means "could not read it"
                            continue;
                        }
                        if (undo != null) undo.record(entry);
                        if (action == RestoreAction.UNBIND) {
                            if (MalilibCompat.unbindLive(entry.liveHotkey())) applied++;
                            else failed++;
                        } else if (MalilibCompat.setHotkeyStringValue(entry.liveHotkey(), op.raw())) applied++;
                        else failed++;
                    } else {
                        skipped++; externalSkipped++; // read-only external entry (IPN / Command Keys)
                    }
                } catch (Throwable t) {
                    failed++; // one bad binding must not abort the import
                }
            }
        } finally {
            if (vanillaTouched) {
                try {
                    KeyMapping.resetMapping();
                    mc.options.save();
                } catch (Throwable t) {
            new ApplyResult(0, 0, 0, 0, errorCodeForFailure(t), displayName(file), null);
                    // best effort - memory state still matches what the UI shows
                }
            }
            if (undo != null) undo.end();
        }
        return new ApplyResult(applied, skipped, missing, failed, null, displayName(file), backup);
    }

    /** Applies the first candidate that validates; reports "none" when every one is unusable. */
    public static ApplyResult applyBest(Minecraft mc, List<KeybindGroups.Group> groups,
                                        List<Path> candidates, UndoSink undo) {
        if (candidates == null || candidates.isEmpty()) {
            return new ApplyResult(0, 0, 0, 0, "none", null, null);
        }
        // A hand-placed import.json is an explicit choice: if it is broken, say so instead of
        // silently importing some other snapshot.
        Path manual = baseDir().resolve("import.json");
        if (Files.isRegularFile(manual)) {
            return apply(mc, groups, manual, undo);
        }
        for (Path p : candidates) {
            if (validate(p) == null) {
                return apply(mc, groups, p, undo);
            }
        }
String firstCode = validate(candidates.get(0));
        return new ApplyResult(0, 0, 0, 0, (firstCode != null && !"missing".equals(firstCode)) ? firstCode : "unreadable", displayName(candidates.get(0)), null);
    }

    private static String optString(JsonObject obj, String member, String def) {
        try {
            JsonElement el = obj.get(member);
            if (el != null && el.isJsonPrimitive()) return el.getAsString();
        } catch (Throwable ignored) {
        }
        return def;
    }

    /** File name only - never the full path, which leaks the OS user name. */
    public static String displayName(Path file) {
        return file == null ? null : file.getFileName().toString();
    }

    public enum RestoreAction { UNBIND, REBIND, SKIP }

    /** Pure decision: explicit unbound snapshots always unbind (never skip on blank raw). */
    public static RestoreAction restoreAction(boolean unbound, String primary, String raw,
                                              boolean hasVanillaSource, boolean hasLiveHotkey) {
        if (!hasVanillaSource && !hasLiveHotkey) return RestoreAction.SKIP;
        if (unbound) return RestoreAction.UNBIND;
        if (hasVanillaSource) return (primary == null || primary.isBlank()) ? RestoreAction.SKIP : RestoreAction.REBIND;
        return (raw == null || raw.isBlank()) ? RestoreAction.SKIP : RestoreAction.REBIND;
    }

    public static boolean isExternalReadOnlyGroup(String groupKey, List<KeybindGroups.BindEntry> entries) {
        if (isExternalReadOnlyGroupId(groupKey)) return true;
        if (entries == null || entries.isEmpty()) return false;
        for (KeybindGroups.BindEntry e : entries) if (e.source() != null || e.liveHotkey() != null) return false;
        return true;
    }

    /** Matches a snapshot op by exact id first, then falls back to non-blank ruleId. */
    static <T> T resolveLiveEntry(String id, String ruleId, Map<String, T> byId, Map<String, T> byRuleId) {
        if (id != null && !id.isBlank() && byId != null) {
            T byExactId = byId.get(id);
            if (byExactId != null) return byExactId;
        }
        if (ruleId != null && !ruleId.isBlank() && byRuleId != null) {
            return byRuleId.get(ruleId);
        }
        return null;
    }

    /** External read-only entries must remain skipped even when matched via ruleId fallback. */
    static boolean isReadOnlySkipTarget(String opModId, String liveGroupKey, KeybindGroups.BindEntry entry) {
        return isExternalReadOnlyGroupId(opModId)
                || isExternalReadOnlyGroupId(liveGroupKey)
                || (entry != null && entry.source() == null && entry.liveHotkey() == null);
    }

    public static boolean isExternalReadOnlyGroupId(String groupKey) {
        String k = groupKey == null ? "" : groupKey.toLowerCase(java.util.Locale.ROOT);
        return k.equals(IpnAdapter.GROUP_KEY.toLowerCase(java.util.Locale.ROOT))
            || java.util.Set.of("inventoryprofiles", "command_keys", "commandkeys", "command-keys").contains(k);
    }}

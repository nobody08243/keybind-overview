package com.keybindoverview;

import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Local-only rule store. Built-ins come from the jar; user changes live under the config dir. */
public final class CoexistenceStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String RESOURCE = "/assets/keybindoverview/coexistence-rules.json";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private static CoexistenceRules.State state = new CoexistenceRules.State(false, List.of());
    private static Path file;
    private static String lastError;
    private static String lastErrorReason;
    public static synchronized String lastErrorReason() { return lastErrorReason; }
    private static String fallbackNotice;
    public static synchronized String consumeFallbackNotice() { String s = fallbackNotice; fallbackNotice = null; return s; }
    private static boolean readOnly;

    private CoexistenceStore() {}

    public static synchronized void load() {
        fallbackNotice = null;
        lastError = null;
        readOnly = false;
        List<CoexistenceRule> builtIns = List.of();
        try (InputStream in = CoexistenceStore.class.getResourceAsStream(RESOURCE)) {
            builtIns = CoexistenceRules.readBuiltIns(in);
        } catch (Exception e) {
            lastError = e instanceof CoexistenceRules.SchemaException se ? se.code() : "io";
            LOGGER.warn("Unable to load built-in coexistence rules; using no built-ins");
        }
        state = new CoexistenceRules.State(false, builtIns);
        file = baseDir().resolve("coexistence-rules.json");
        if (!Files.isRegularFile(file)) return;
        try {
            CoexistenceRules.ParseResult parsed = CoexistenceRules.readUser(
                    JsonFileLimits.readJsonWithLimit(file, JsonFileLimits.DEFAULT_MAX_BYTES), builtIns, false);
            state = parsed.state();
            if (!parsed.warnings().isEmpty()) {
                lastError = "type";
                backupBroken(file);
                LOGGER.warn("Ignored invalid coexistence fields: {}", parsed.warnings());
            }
        } catch (CoexistenceRules.SchemaException e) {
            lastError = e.code();
            // A newer schema must stay untouched; an older build cannot safely rewrite it.
            readOnly = "version".equals(e.code());
            if (!readOnly) backupBroken(file);
            fallbackNotice = e.code();
            LOGGER.warn("Unable to load coexistence config; using safe defaults");
        } catch (Exception e) {
            lastError = "io";
            LOGGER.warn("Unable to read coexistence config; using safe defaults");
            fallbackNotice = "io";
        }
    }

    private static Path baseDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("keybindoverview");
    }

    private static void backupBroken(Path source) {
        try {
            Path target = source.resolveSibling("coexistence-rules.bad-" + STAMP.format(LocalDateTime.now()) + ".json");
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception backupError) {
            LOGGER.warn("Unable to back up unreadable coexistence config");
        }
    }

    private static boolean save() {
        if (readOnly || file == null) return false;
        try {
            String json = CoexistenceRules.writeUser(state);
            if (Files.isRegularFile(file)) {
                Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"),
                        StandardCopyOption.REPLACE_EXISTING);
            }
            JsonFileLimits.writeStringAtomically(file, json);
            lastError = null;
            return true;
        } catch (Exception e) {
            lastError = "io";
            LOGGER.warn("Unable to save coexistence rules");
            return false;
        }
    }

    /** Session-safe snapshot of coexistence rules for undo. */
    public static synchronized CoexistenceRules.State snapshotState() {
        return state.copy();
    }

    /** Restores a previous coexistence rule state (used by the shared undo stack). */
    public static synchronized boolean restoreState(CoexistenceRules.State snapshot) {
        if (snapshot == null || readOnly) return false;
        CoexistenceRules.State before = state;
        state = snapshot.copy();
        if (save()) return true;
        state = before;
        return false;
    }

    private static boolean change(Consumer<CoexistenceRules.State> action) {
        if (readOnly) {
            lastError = "version";
            return false;
        }
        CoexistenceRules.State before = state.copy();
        try {
            action.accept(state);
            if (save()) return true;
        } catch (RuntimeException e) {
            lastError = "type";
        }
        state = before;
        return false;
    }

    public static synchronized boolean isEnabled() { return state.smartFilterEnabled(); }
    public static synchronized boolean setEnabled(boolean enabled) {
        return change(s -> s.smartFilterEnabled(enabled));
    }
    public static synchronized Set<CoexistencePair> confirmedPairs() { return state.confirmedPairs(); }
    public static synchronized List<CoexistenceRules.RuleView> allRules() { return state.allRules(); }
    public static synchronized CoexistenceRules.RuleView find(CoexistencePair pair) {
        return state.find(pair).orElse(null);
    }
    public static synchronized boolean mark(String firstId, String secondId) {
        return change(s -> s.mark(firstId, secondId));
    }
    public static synchronized boolean setRuleEnabled(CoexistencePair pair, boolean enabled) {
        return change(s -> s.setRuleEnabled(pair, enabled));
    }

    public static synchronized boolean disable(CoexistencePair pair) {
        return change(s -> s.disable(pair));
    }
    public static synchronized boolean restore(CoexistencePair pair) {
        return change(s -> s.restore(pair));
    }
    public static synchronized boolean deleteUser(CoexistencePair pair) {
        return change(s -> s.deleteUser(pair));
    }
    public static synchronized boolean deleteRule(CoexistencePair pair) {
        return change(s -> s.deleteRule(pair));
    }
    public static synchronized boolean resetRules() {
        return change(CoexistenceRules.State::resetRules);
    }

    public static synchronized Path exportFile() {
        if (readOnly) {
            lastError = "version";
            return null;
        }
        try {
            Path dir = baseDir().resolve("coexistence-exports");
            Files.createDirectories(dir);
            Path out = dir.resolve("coexistence-" + STAMP.format(LocalDateTime.now()) + ".json");
            int suffix = 1;
            while (Files.exists(out)) out = dir.resolve("coexistence-" + STAMP.format(LocalDateTime.now())
                    + "-" + suffix++ + ".json");
            JsonFileLimits.writeStringAtomically(out, CoexistenceRules.writeUser(state));
            lastError = null;
            return out;
        } catch (Exception e) {
            lastError = "io";
            LOGGER.warn("Unable to export coexistence rules");
            return null;
        }
    }

    /** Import replaces user rules and built-in overrides only after the whole file validates. */
    public static synchronized boolean importFile(Path source) {
        if (readOnly || source == null) {
            lastError = source == null ? "missing" : "version";
            return false;
        }
        try {
            if (Files.isDirectory(source)) { lastError = "is_directory"; return false; }
            if (!Files.isRegularFile(source)) { lastError = "missing"; return false; }
            if (Files.size(source) > JsonFileLimits.IMPORT_MAX_BYTES) { lastError = "too_large"; return false; }
            CoexistenceRules.ParseResult parsed = CoexistenceRules.readUser(
                    JsonFileLimits.readJsonWithLimit(source, JsonFileLimits.IMPORT_MAX_BYTES), state.builtIns(), true);
            CoexistenceRules.State before = state;
            state = parsed.state();
            if (save()) return true;
            state = before;
            return false;
        } catch (JsonFileLimits.SizeLimitException e) {
            lastError = "too_large";
        } catch (JsonFileLimits.DepthLimitException e) {
            lastError = "too_deep";
        } catch (CoexistenceRules.SchemaException e) {
            lastError = e.code();
        } catch (Exception e) {
            lastErrorReason = shortReason(e);
            String m = String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);
            if (m.contains("exceeds size limit") || m.contains("size limit")) lastError = "too_large";
            else if (m.contains("exceeds depth limit") || m.contains("depth limit")) lastError = "too_deep";
            if (lastErrorReason == null) lastErrorReason = "io"; else lastError = Files.isRegularFile(source) ? "io" : "missing";
        }
        return false;
    }

    public static synchronized List<Path> importCandidates() {
        List<Path> out = new ArrayList<>();
        Path direct = baseDir().resolve("coexistence-import.json");
        if (Files.exists(direct)) out.add(direct);
        Path exports = baseDir().resolve("coexistence-exports");
        if (Files.isDirectory(exports)) {
            try (var stream = Files.list(exports)) {
                stream.filter(p -> (Files.isRegularFile(p) || Files.isDirectory(p)) && p.getFileName().toString().endsWith(".json"))
                        .sorted(Comparator.comparing(CoexistenceStore::modified).reversed())
                        .forEach(out::add);
            } catch (IOException e) {
                LOGGER.debug("Unable to list coexistence imports ({})", e.getClass().getSimpleName());
            }
        }
        return out;
    }

    private static long modified(Path path) {
        try { return Files.getLastModifiedTime(path).toMillis(); }
        catch (IOException e) { return 0; }
    }

    public static synchronized String lastError() { return lastError; }
    public static synchronized Path configFile() { return file; }
    private static String shortReason(Throwable t) { String s = t == null ? "" : String.valueOf(t.getMessage()); if (s.isBlank() && t != null) s = t.getClass().getSimpleName(); s = s.replaceAll("[\\r\\n]+", " "); return s.length() > 80 ? s.substring(0, 80) : s; }
    public static String importFailureMessage(java.nio.file.Path source) {
        String base = source != null && source.getFileName() != null ? source.getFileName().toString() : "";
        String code = lastError == null ? "io" : lastError;
        if ("too_large".equals(code)) {
            long sz = 0; try { sz = java.nio.file.Files.size(source); } catch (Exception ignored) {}
            return ModLanguage.get("gui.keybindoverview.coexistence_error.too_large") + ": " + base
                    + " (" + sz + " / " + (8L * 1024 * 1024) + " bytes)";
        }
        if ("too_deep".equals(code)) return ModLanguage.get("gui.keybindoverview.coexistence_error.too_deep") + ": " + base;
        if ("missing".equals(code)) return ModLanguage.get("gui.keybindoverview.coexistence_error.missing") + ": " + base;
        if ("parse".equals(code) || "type".equals(code) || "version".equals(code)) {
            String d = lastErrorReason != null && !lastErrorReason.isBlank() ? lastErrorReason : code;
            return ModLanguage.get("gui.keybindoverview.coexistence_error." + code) + ": " + base + " (" + d + ")";
        }
        String why = lastErrorReason != null && !lastErrorReason.isBlank() ? lastErrorReason : code;
        return ModLanguage.get("gui.keybindoverview.coexistence_error.io") + ": " + base + " (" + why + ")";
    }}

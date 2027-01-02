package com.keybindoverview;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Optional soft-dependency compatibility adapter for LPCTools (mod id {@code lpctools}).
 *
 * <p>LPCTools registers its {@code lpctools.lpcfymasaapi.InputHandler} via
 * {@code IKeybindManager.registerKeybindProvider(this)} and populates {@code hotkeyMap}
 * directly inside {@code addKeysToMap(IKeybindManager)} without calling
 * {@code addHotkeysForCategory(...)}. As a result, {@code getKeybindCategories()} misses
 * LPCTools hotkeys entirely.
 *
 * <p>Discovery order (strictly deduplicated against {@code alreadySeenKeybinds}):
 * <ol>
 *   <li>LPCTools provider {@code keysToAdd} sets from {@code InputEventHandler.keybindProviders}
 *       (captures both bound and unbound hotkeys);</li>
 *   <li>Fallback scan of {@code InputEventHandler.hotkeyMap.values()} for unseen
 *       {@code IKeybind}s owned by {@code lpctools.*}.</li>
 * </ol>
 *
 * <p>Rebinds mutate the live {@code IKeybind} immediately, notify any reachable LPCTools
 * config owner / MaLiLib {@code ConfigManager}, and atomically patch the matched
 * {@code "keys"} field in {@code config/lpctools-LPCConfig.json} if disk state differs.
 */
public final class LpctoolsCompat {

    public static final String MOD_ID = "lpctools";
    public static final String GROUP_KEY = "lpctools";
    public static final String CONFIG_FILE_NAME = "lpctools-LPCConfig.json";
    public static final long MAX_BYTES = 4L * 1024 * 1024;
    private static final int MAX_JSON_DEPTH = 32;

    private static final Logger LOGGER = LoggerFactory.getLogger("KeybindOverview");
    private static final FileChangeThrottle REFRESH_THROTTLE =
            new FileChangeThrottle(FileChangeThrottle.DEFAULT_INTERVAL_MS);
    private static final Set<String> WARNED_UNMATCHED_PERSIST = ConcurrentHashMap.newKeySet();
    private static final Set<String> WARNED_DISK_WRITE_FAIL = ConcurrentHashMap.newKeySet();

    /** Handle stored in {@link KeybindGroups.BindEntry#liveHotkey()} for LPCTools entries. */
    public record LiveHandle(Object keybind, Object ownerConfig, String jsonKeyPath, String configName) {}

    public record LpcHotkey(String stableKey, String configName, String displayName, String description,
                            String primarySaveKey, List<String> extraSaveKeys,
                            boolean unbound, Boolean isDefault, LiveHandle handle) {
        public LpcHotkey {
            extraSaveKeys = extraSaveKeys == null ? List.of() : List.copyOf(extraSaveKeys);
            description = description == null ? "" : description;
            primarySaveKey = primarySaveKey == null ? "" : primarySaveKey;
        }
    }

    /** Pure representation of a hotkey object discovered in {@code lpctools-LPCConfig.json}. */
    record JsonHotkeyNode(String dotPath, String leafName, String keysValue) {}

    /** Live config-tree entry linked by IKeybind identity (exact name, owner and JSON path). */
    private record TreeEntry(Object config, String nameKey, String translatedName,
                             String comment, String keysPath) {}

    private static final class Discovered {
        final Object keybind;
        final Object ownerConfig;
        final String configName;
        final String rawKeys;
        final String fallbackKey;

        Discovered(Object keybind, Object ownerConfig, String configName, String rawKeys, String fallbackKey) {
            this.keybind = keybind;
            this.ownerConfig = ownerConfig;
            this.configName = configName;
            this.rawKeys = rawKeys == null ? "" : rawKeys;
            this.fallbackKey = fallbackKey;
        }
    }

    private LpctoolsCompat() {}

    /** Clears per-session throttle/warning caches (e.g. when mod is absent). */
    public static void invalidateCache() {
        REFRESH_THROTTLE.sync(false, Long.MIN_VALUE, -1L, System.currentTimeMillis());
        WARNED_UNMATCHED_PERSIST.clear();
        WARNED_DISK_WRITE_FAIL.clear();
    }

    /** Throttled check for external edits to {@code config/lpctools-LPCConfig.json}. */
    public static boolean pollIfChanged() {
        long now = System.currentTimeMillis();
        if (!REFRESH_THROTTLE.shouldCheck(now)) return false;
        try {
            if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
                return REFRESH_THROTTLE.updateSignature(false, Long.MIN_VALUE, -1L);
            }
            Path file = configFile();
            boolean exists = file != null && Files.isRegularFile(file);
            long mtime = exists ? Files.getLastModifiedTime(file).toMillis() : Long.MIN_VALUE;
            long size = exists ? Files.size(file) : -1L;
            return REFRESH_THROTTLE.updateSignature(exists, mtime, size);
        } catch (Throwable t) {
            return false;
        }
    }

    private static Path configFile() {
        Path cfgDir = FabricLoader.getInstance().getConfigDir();
        return cfgDir == null ? null : cfgDir.resolve(CONFIG_FILE_NAME);
    }

    /**
     * Collects LPCTools hotkeys missing from standard MaLiLib {@code KeybindCategory} lists.
     *
     * @param alreadySeenKeybinds identity set of {@code IKeybind} objects already collected via
     *                            {@code getKeybindCategories()} to prevent duplicate rows.
     */
    public static List<LpcHotkey> collect(Set<Object> alreadySeenKeybinds) {
        if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
            invalidateCache();
            return List.of();
        }
        List<LpcHotkey> out = new ArrayList<>();
        try {
            Class<?> handlerClass = Class.forName("fi.dy.masa.malilib.event.InputEventHandler");
            Object manager = invokeStaticNoArg(handlerClass, "getKeybindManager");
            Object instance = invokeStaticNoArg(handlerClass, "getInstance");

            Set<Object> excluded = Collections.newSetFromMap(new IdentityHashMap<>());
            if (alreadySeenKeybinds != null) excluded.addAll(alreadySeenKeybinds);
            Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            seen.addAll(excluded);

            List<Object> rawKeybinds = new ArrayList<>();
            collectFromProviders(manager, instance, seen, rawKeybinds);
            collectFromHotkeyMapFallback(manager, instance, seen, rawKeybinds);

            // Walk the live LPCConfigPage tree (registered in MaLiLib ConfigManager) and pair each
            // config's IKeybind by object identity. This links ownerConfig, untranslated nameKey,
            // translated display name and the exact JSON path (including .hotkey for boolean hotkeys),
            // even for unbound hotkeys or chords shared by several hotkeys.
            Map<Object, TreeEntry> treeByKeybind = new IdentityHashMap<>();
            List<Object> treeKeybinds = new ArrayList<>();
            collectFromConfigTree(treeByKeybind, treeKeybinds);

            List<Object> orderedKeybinds = new ArrayList<>();
            Set<Object> mergedSeen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Object kb : treeKeybinds) {
                if (kb != null && !excluded.contains(kb) && mergedSeen.add(kb)) orderedKeybinds.add(kb);
            }
            for (Object kb : rawKeybinds) {
                if (kb != null && !excluded.contains(kb) && mergedSeen.add(kb)) orderedKeybinds.add(kb);
            }
            if (orderedKeybinds.isEmpty()) return out;

            List<JsonHotkeyNode> jsonNodes = readConfigNodes();
            Map<String, Integer> fallbackCounts = new HashMap<>();
            List<Discovered> discovered = new ArrayList<>(orderedKeybinds.size());
            List<Discovered> nonTreeDiscovered = new ArrayList<>();
            for (Object kb : orderedKeybinds) {
                TreeEntry te = treeByKeybind.get(kb);
                Object owner = te != null ? te.config() : findOwnerConfig(kb);
                String configName = te != null ? te.nameKey() : readConfigName(owner, kb);
                String rawKeys = safeKeybindString(kb);
                String fallbackBase = deriveFallbackKey(owner, kb, configName);
                int n = fallbackCounts.merge(fallbackBase, 1, Integer::sum);
                String fallbackKey = n == 1 ? fallbackBase : fallbackBase + "#" + n;
                Discovered d = new Discovered(kb, owner, configName, rawKeys, fallbackKey);
                discovered.add(d);
                if (te == null) nonTreeDiscovered.add(d);
            }

            Map<Discovered, JsonHotkeyNode> matched = correlateWithJson(nonTreeDiscovered, jsonNodes);
            Set<String> usedStableKeys = new HashSet<>();
            for (Discovered d : discovered) {
                try {
                    TreeEntry te = treeByKeybind.get(d.keybind);
                    String jsonPath;
                    String leafName;
                    String displayName;
                    String description;
                    String baseStable;
                    if (te != null) {
                        jsonPath = te.keysPath();
                        baseStable = !jsonPath.isBlank() ? jsonPath : te.nameKey();
                        leafName = te.nameKey();
                        displayName = te.translatedName() != null && !te.translatedName().isBlank()
                                ? te.translatedName() : prettyConfigName(leafName);
                        description = te.comment() != null ? te.comment() : "";
                    } else {
                        JsonHotkeyNode node = matched.get(d);
                        jsonPath = node != null ? node.dotPath() : "";
                        baseStable = !jsonPath.isBlank() ? jsonPath
                                : (d.configName != null && !d.configName.isBlank() ? d.configName : d.fallbackKey);
                        leafName = node != null && !"hotkey".equals(node.leafName()) ? node.leafName()
                                : (d.configName != null && !d.configName.isBlank() ? d.configName : baseStable);
                        displayName = resolveDisplayName(d.ownerConfig, d.keybind, leafName, baseStable);
                        description = resolveDescription(d.ownerConfig, d.keybind, leafName);
                    }
                    String stableKey = uniqueStableKey(usedStableKeys, baseStable);
                    String[] parsed = readBoundKeys(d.keybind);
                    String primary = parsed[0];
                    List<String> extras = new ArrayList<>();
                    for (int i = 1; i < parsed.length; i++) extras.add(parsed[i]);
                    boolean unbound = primary.isEmpty();
                    Boolean isDefault = MalilibCompat.readIsDefaultFromKeybind(d.keybind);

                    LiveHandle handle = new LiveHandle(d.keybind, d.ownerConfig, jsonPath, leafName);
                    out.add(new LpcHotkey(stableKey, leafName, displayName, description,
                            primary, List.copyOf(extras), unbound, isDefault, handle));
                } catch (Throwable t) {
                    LogSanitizer.debug(LOGGER, "Failed to read LPCTools hotkey {}", t, d.fallbackKey);
                }
            }
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "LPCTools compat failed; LPCTools hotkeys will not be listed", t);
        }
        return out;
    }

    // ------------------------------------------------------------------ live operations

    static String getStringValue(LiveHandle handle) {
        return handle == null ? null : MalilibCompat.readKeybindString(handle.keybind());
    }

    static boolean setStringValue(LiveHandle handle, String value) {
        if (handle == null || value == null) return false;
        boolean ok = MalilibCompat.setKeybindString(handle.keybind(), value);
        if (!ok) return false;
        return persistAfterMutation(handle, value);
    }

    static boolean unbind(LiveHandle handle) {
        if (handle == null) return false;
        boolean ok = MalilibCompat.unbindKeybind(handle.keybind());
        if (!ok) return false;
        return persistAfterMutation(handle, "");
    }

    static boolean rebindCombo(LiveHandle handle, int[] glfwCodes) {
        if (handle == null || glfwCodes == null || glfwCodes.length == 0) return false;
        boolean ok = MalilibCompat.rebindKeybindCombo(handle.keybind(), glfwCodes);
        if (!ok) return false;
        String newRaw = safeKeybindString(handle.keybind());
        return persistAfterMutation(handle, newRaw);
    }

    static boolean restoreDefault(LiveHandle handle) {
        if (handle == null) return false;
        boolean ok = MalilibCompat.restoreKeybindDefault(handle.keybind(), handle.ownerConfig());
        if (!ok) return false;
        String newRaw = safeKeybindString(handle.keybind());
        return persistAfterMutation(handle, newRaw);
    }

    private static boolean persistAfterMutation(LiveHandle handle, String newRaw) {
        notifyOwnerConfigChanged(handle.ownerConfig());
        MalilibCompat.saveMalilibConfigs();
        return persistKeysToDisk(handle, newRaw == null ? "" : newRaw);
    }

    private static void notifyOwnerConfigChanged(Object ownerConfig) {
        if (ownerConfig == null) return;
        for (String name : new String[]{"onValueChanged", "save", "saveConfig", "writeToFile"}) {
            try {
                Method m = ownerConfig.getClass().getMethod(name);
                if (m.getParameterCount() == 0) {
                    m.invoke(ownerConfig);
                    if (!"onValueChanged".equals(name)) return;
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean persistKeysToDisk(LiveHandle handle, String newRaw) {
        String dotPath = handle.jsonKeyPath();
        if (dotPath == null || dotPath.isBlank()) {
            // saveMalilibConfigs() above already ran ConfigManager.saveAllConfigs(), which saves
            // registered LPCConfigPage handlers; direct path patching simply is not applicable.
            LOGGER.debug("No direct JSON patch path for LPCTools hotkey '{}'; saved via config manager",
                    handle.configName());
            return true;
        }
        Path file = configFile();
        if (file == null || !Files.isRegularFile(file)) return true;
        try {
            String json = JsonFileLimits.readJsonWithLimit(file, MAX_BYTES);
            String current = readKeysAtPath(json, dotPath);
            if (newRaw.equals(current)) {
                syncThrottle(file);
                return true;
            }
            String updated = updateKeysInJson(json, dotPath, newRaw);
            if (updated == null) {
                if (WARNED_UNMATCHED_PERSIST.add(dotPath)) {
                    LOGGER.warn("Could not patch JSON path '{}' in {} after live update",
                            dotPath, CONFIG_FILE_NAME);
                }
                return true;
            }
            JsonFileLimits.writeStringAtomically(file, updated);
            syncThrottle(file);
            WARNED_DISK_WRITE_FAIL.remove(dotPath);
            return true;
        } catch (Throwable t) {
            if (WARNED_DISK_WRITE_FAIL.add(dotPath)) {
                LogSanitizer.warn(LOGGER, "Failed to persist LPCTools hotkey '{}' to {}",
                        t, dotPath, CONFIG_FILE_NAME);
            }
            return false;
        }
    }

    private static void syncThrottle(Path file) {
        try {
            long mtime = Files.getLastModifiedTime(file).toMillis();
            long size = Files.size(file);
            REFRESH_THROTTLE.sync(true, mtime, size, System.currentTimeMillis());
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ reflection discovery

    private static void collectFromProviders(Object manager, Object instance,
                                             Set<Object> seen, List<Object> out) {
        Set<Object> providers = Collections.newSetFromMap(new IdentityHashMap<>());
        addProvidersFromTarget(manager, providers);
        if (instance != manager) addProvidersFromTarget(instance, providers);
        for (Object provider : providers) {
            if (provider == null) continue;
            if (!isLpctoolsClass(provider.getClass())) continue;
            Object keysToAdd = readFieldValue(provider, "keysToAdd");
            if (keysToAdd instanceof Collection<?> col) {
                for (Object item : col) {
                    if (isKeybindObject(item) && seen.add(item)) out.add(item);
                }
                continue;
            }
            // Fallback: scan collection fields on lpctools provider if keysToAdd is renamed.
            for (Field f : allInstanceFields(provider.getClass())) {
                if (!Collection.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(provider);
                    if (v instanceof Collection<?> col) {
                        for (Object item : col) {
                            if (isKeybindObject(item) && seen.add(item)) out.add(item);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void addProvidersFromTarget(Object target, Set<Object> out) {
        if (target == null) return;
        Object raw = readFieldValue(target, "keybindProviders");
        if (raw instanceof Collection<?> col) {
            out.addAll(col);
            return;
        }
        for (Field f : allInstanceFields(target.getClass())) {
            if (!Collection.class.isAssignableFrom(f.getType())) continue;
            try {
                f.setAccessible(true);
                Object v = f.get(target);
                if (v instanceof Collection<?> col) {
                    for (Object item : col) {
                        if (item != null && isLpctoolsClass(item.getClass())
                                && hasMethod(item.getClass(), "addKeysToMap")) {
                            out.add(item);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void collectFromHotkeyMapFallback(Object manager, Object instance,
                                                     Set<Object> seen, List<Object> out) {
        Set<Object> candidates = Collections.newSetFromMap(new IdentityHashMap<>());
        addHotkeyMapValues(manager, candidates);
        if (instance != manager) addHotkeyMapValues(instance, candidates);
        for (Object kb : candidates) {
            if (!isKeybindObject(kb)) continue;
            if (!belongsToLpctools(kb)) continue;
            if (seen.add(kb)) out.add(kb);
        }
    }

    private static void addHotkeyMapValues(Object target, Set<Object> out) {
        if (target == null) return;
        Object map = readFieldValue(target, "hotkeyMap");
        if (map == null) {
            for (Field f : allInstanceFields(target.getClass())) {
                if (!f.getType().getName().endsWith("Multimap")) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(target);
                    if (v != null) { map = v; break; }
                } catch (Throwable ignored) {
                }
            }
        }
        if (map == null) return;
        try {
            Object vals = map.getClass().getMethod("values").invoke(map);
            if (vals instanceof Collection<?> col) out.addAll(col);
        } catch (Throwable ignored) {
        }
    }

    private static boolean belongsToLpctools(Object keybind) {
        if (keybind == null) return false;
        if (isLpctoolsClass(keybind.getClass())) return true;
        for (String field : new String[]{"callback", "hotkey", "owner", "parent", "config", "this$0"}) {
            Object ref = readFieldValue(keybind, field);
            if (ref == null) continue;
            if (isLpctoolsClass(ref.getClass())) return true;
            Object outer = readFieldValue(ref, "this$0");
            if (outer != null && isLpctoolsClass(outer.getClass())) return true;
        }
        return false;
    }

    private static boolean isLpctoolsClass(Class<?> cls) {
        return cls != null && cls.getName().startsWith("lpctools.");
    }

    private static boolean isKeybindObject(Object obj) {
        if (obj == null) return false;
        Class<?> c = obj.getClass();
        return hasMethod(c, "getKeys") && hasMethod(c, "getStringValue");
    }

    private static boolean hasMethod(Class<?> cls, String name) {
        for (Method m : cls.getMethods()) {
            if (m.getName().equals(name)) return true;
        }
        return false;
    }

    private static void collectFromConfigTree(Map<Object, TreeEntry> outByKb, List<Object> outKeys) {
        try {
            Class<?> cmClass = Class.forName("fi.dy.masa.malilib.config.ConfigManager");
            Object cm = cmClass.getMethod("getInstance").invoke(null);
            Object handlersObj = readFieldValue(cm, "configHandlers");
            Collection<?> handlers = null;
            if (handlersObj instanceof Map<?, ?> map) handlers = new ArrayList<>(map.values());
            else if (handlersObj instanceof Collection<?> col) handlers = col;
            if (handlers == null) return;

            Set<Object> seenPages = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Object page : handlers) {
                if (page == null || !seenPages.add(page)) continue;
                if (!"lpctools.lpcfymasaapi.LPCConfigPage".equals(page.getClass().getName())) continue;
                // page.getList()/getConfigs() only returns the selected tab; read all lists.
                Object listsObj = readFieldValue(page, "lists");
                if (listsObj instanceof Collection<?> lists) {
                    for (Object list : lists) walkLpcList(list, "", outByKb, outKeys, 0);
                }
            }
        } catch (Throwable t) {
            LogSanitizer.debug(LOGGER, "Could not walk LPCTools config tree for identity correlation", t);
        }
    }

    private static void walkLpcList(Object list, String prefix, Map<Object, TreeEntry> outByKb,
                                    List<Object> outKeys, int depth) {
        if (list == null || depth > MAX_JSON_DEPTH) return;
        Object configs = invokeNoArg(list, "getConfigs");
        if (!(configs instanceof Collection<?> col)) return;
        for (Object item : col) {
            if (item == null) continue;
            String nameKey = invokeOptionalString(item, "getNameKey");
            if (nameKey == null) nameKey = invokeOptionalString(item, "getName");
            if (nameKey == null || nameKey.isBlank()) continue;
            nameKey = nameKey.trim();

            Object sub = invokeNoArg(item, "getConfigs");
            if (sub instanceof Collection<?>) {
                String nextPrefix = prefix.isEmpty() ? nameKey : prefix + "." + nameKey;
                walkLpcList(item, nextPrefix, outByKb, outKeys, depth + 1);
                continue;
            }

            Object kb = extractLpcKeybind(item);
            if (kb == null || outByKb.containsKey(kb)) continue;
            String base = prefix.isEmpty() ? nameKey : prefix + "." + nameKey;
            String keysPath = base;
            try {
                Object json = item.getClass().getMethod("getAsJsonElement").invoke(item);
                if (json instanceof JsonObject jo) {
                    if (jo.get("hotkey") instanceof JsonObject hot && hot.has("keys")) {
                        keysPath = base + ".hotkey";
                    }
                }
            } catch (Throwable ignored) {
            }

            String translated = MalilibCompat.readDisplayText(item, "getTranslatedName");
            if (translated == null) translated = MalilibCompat.readDisplayText(item, "getPrettyName");
            String comment = MalilibCompat.normalizeComment(MalilibCompat.readComment(item), nameKey);
            outByKb.put(kb, new TreeEntry(item, nameKey, translated, comment, keysPath));
            outKeys.add(kb);
        }
    }

    private static Object extractLpcKeybind(Object item) {
        for (String method : new String[]{"getKeybind", "getHotkey"}) {
            Object r = invokeNoArg(item, method);
            if (isKeybindObject(r)) return r;
            Object inner = r != null ? invokeNoArg(r, "getKeybind") : null;
            if (isKeybindObject(inner)) return inner;
        }
        Object field = readFieldValue(item, "keybind");
        if (isKeybindObject(field)) return field;
        Object inner = field != null ? invokeNoArg(field, "getKeybind") : null;
        return isKeybindObject(inner) ? inner : null;
    }

    private static Object invokeNoArg(Object target, String name) {
        if (target == null) return null;
        try {
            return target.getClass().getMethod(name).invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object findOwnerConfig(Object keybind) {
        if (looksLikeConfigOwner(keybind)) return keybind;
        for (String field : new String[]{"hotkey", "config", "owner", "parent", "this$0", "callback"}) {
            Object ref = readFieldValue(keybind, field);
            if (ref == null) continue;
            if (looksLikeConfigOwner(ref)) return ref;
            for (String nested : new String[]{"this$0", "config", "hotkey", "owner", "parent"}) {
                Object inner = readFieldValue(ref, nested);
                if (inner != null && looksLikeConfigOwner(inner)) return inner;
            }
        }
        return null;
    }

    private static boolean looksLikeConfigOwner(Object obj) {
        if (obj == null) return false;
        Class<?> c = obj.getClass();
        if (!hasMethod(c, "getName")) return false;
        return hasMethod(c, "getKeybind") || hasMethod(c, "getConfigGuiDisplayName")
                || hasMethod(c, "getTranslatedName") || hasMethod(c, "getComment")
                || isLpctoolsClass(c);
    }

    private static String readConfigName(Object owner, Object keybind) {
        String name = invokeOptionalString(owner, "getName");
        if (name == null) name = invokeOptionalString(keybind, "getName");
        return name == null ? "" : name.trim();
    }

    private static String deriveFallbackKey(Object owner, Object keybind, String configName) {
        if (configName != null && !configName.isBlank()) return configName;
        if (owner != null) return owner.getClass().getSimpleName();
        Object cb = readFieldValue(keybind, "callback");
        if (cb != null) return cb.getClass().getSimpleName();
        return keybind.getClass().getSimpleName();
    }

    private static String resolveDisplayName(Object owner, Object keybind, String leafName, String stableKey) {
        Object[] targets = owner != null ? new Object[]{owner, keybind} : new Object[]{keybind};
        for (Object target : targets) {
            if (target == null) continue;
            String gui = MalilibCompat.readDisplayText(target, "getConfigGuiDisplayName");
            String tr = MalilibCompat.readDisplayText(target, "getTranslatedName");
            String pretty = MalilibCompat.readDisplayText(target, "getPrettyName");
            if (gui != null || tr != null || pretty != null) {
                return MalilibCompat.preferredDisplayName(gui, tr, pretty, leafName);
            }
        }
        for (String candidate : new String[]{
                "lpctools.config.name." + leafName,
                "lpctools.config." + leafName + ".name",
                "lpctools.configs." + leafName,
                "lpctools.hotkey." + leafName
        }) {
            String value = ModLanguage.optional(candidate);
            if (!value.isEmpty()) return value;
        }
        return prettyConfigName(leafName != null && !leafName.isBlank() ? leafName : stableKey);
    }

    private static String resolveDescription(Object owner, Object keybind, String leafName) {
        if (owner != null) {
            String c = MalilibCompat.normalizeComment(MalilibCompat.readComment(owner), leafName);
            if (!c.isEmpty()) return c;
        }
        if (keybind != null) {
            String c = MalilibCompat.normalizeComment(MalilibCompat.readComment(keybind), leafName);
            if (!c.isEmpty()) return c;
        }
        if (leafName != null && !leafName.isBlank()) {
            for (String candidate : new String[]{
                    "lpctools.config.comment." + leafName,
                    "lpctools.config." + leafName + ".comment",
                    "lpctools.configs.comment." + leafName
            }) {
                String value = ModLanguage.optional(candidate);
                if (!value.isEmpty()) {
                    String normalized = MalilibCompat.normalizeComment(value, leafName);
                    if (!normalized.isEmpty()) return normalized;
                }
            }
        }
        return "";
    }

    private static String[] readBoundKeys(Object keybind) {
        try {
            List<?> keys = (List<?>) keybind.getClass().getMethod("getKeys").invoke(keybind);
            if (keys == null || keys.isEmpty()) return new String[]{""};
            List<String> mapped = new ArrayList<>(keys.size());
            for (Object k : keys) {
                int code = ((Number) k).intValue();
                String name = MalilibCompat.keyCodeToSaveKey(code);
                if (name == null || name.equals("key.keyboard.unknown")) continue;
                mapped.add(name);
            }
            return mapped.isEmpty() ? new String[]{""} : mapped.toArray(new String[0]);
        } catch (Throwable t) {
            return new String[]{""};
        }
    }

    private static String safeKeybindString(Object keybind) {
        String s = MalilibCompat.readKeybindString(keybind);
        return s == null ? "" : s;
    }

    // ------------------------------------------------------------------ JSON correlation & patching (pure)

    private static List<JsonHotkeyNode> readConfigNodes() {
        Path file = configFile();
        if (file == null || !Files.isRegularFile(file)) return List.of();
        try {
            String json = JsonFileLimits.readJsonWithLimit(file, MAX_BYTES);
            syncThrottle(file);
            return extractHotkeyNodes(json);
        } catch (Throwable t) {
            LogSanitizer.debug(LOGGER, "Could not read {} for LPCTools metadata", t, CONFIG_FILE_NAME);
            return List.of();
        }
    }

    /** Pure parser: collects every object containing a string {@code "keys"} field. */
    static List<JsonHotkeyNode> extractHotkeyNodes(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) return List.of();
            List<JsonHotkeyNode> out = new ArrayList<>();
            walkHotkeyNodes(root.getAsJsonObject(), "", out, 0);
            return List.copyOf(out);
        } catch (Throwable t) {
            return List.of();
        }
    }

    private static void walkHotkeyNodes(JsonObject obj, String prefix, List<JsonHotkeyNode> out, int depth) {
        if (obj == null || depth > MAX_JSON_DEPTH) return;
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            String key = entry.getKey();
            JsonElement val = entry.getValue();
            if (key == null || key.isBlank() || val == null || !val.isJsonObject()) continue;
            JsonObject child = val.getAsJsonObject();
            String path = prefix.isEmpty() ? key : prefix + "." + key;
            if (child.has("keys") && child.get("keys").isJsonPrimitive()
                    && child.get("keys").getAsJsonPrimitive().isString()) {
                out.add(new JsonHotkeyNode(path, key, child.get("keys").getAsString()));
                continue;
            }
            walkHotkeyNodes(child, path, out, depth + 1);
        }
    }

    /** Pure reader: returns the current {@code "keys"} string at {@code dotPath}, or null. */
    static String readKeysAtPath(String json, String dotPath) {
        if (json == null || dotPath == null || dotPath.isBlank()) return null;
        try {
            JsonElement root = JsonParser.parseString(json);
            JsonObject target = navigateObject(root, dotPath);
            if (target == null || !target.has("keys") || !target.get("keys").isJsonPrimitive()) return null;
            return target.get("keys").getAsString();
        } catch (Throwable t) {
            return null;
        }
    }

    /** Pure patcher: updates only {@code "keys"} at {@code dotPath}, preserving all other fields. */
    static String updateKeysInJson(String json, String dotPath, String newKeysValue) {
        if (json == null || dotPath == null || dotPath.isBlank()) return null;
        try {
            JsonElement root = JsonParser.parseString(json);
            JsonObject target = navigateObject(root, dotPath);
            if (target == null) return null;
            target.addProperty("keys", newKeysValue == null ? "" : newKeysValue);
            return new GsonBuilder().setPrettyPrinting().create().toJson(root);
        } catch (Throwable t) {
            return null;
        }
    }

    private static JsonObject navigateObject(JsonElement root, String dotPath) {
        if (root == null || !root.isJsonObject()) return null;
        JsonObject cur = root.getAsJsonObject();
        String[] parts = dotPath.split("\\.");
        for (String part : parts) {
            if (part.isEmpty()) return null;
            JsonElement next = cur.get(part);
            if (next == null || !next.isJsonObject()) return null;
            cur = next.getAsJsonObject();
        }
        return cur;
    }

    private static Map<Discovered, JsonHotkeyNode> correlateWithJson(List<Discovered> discovered,
                                                                     List<JsonHotkeyNode> nodes) {
        Map<Discovered, JsonHotkeyNode> matched = new IdentityHashMap<>();
        if (nodes.isEmpty() || discovered.isEmpty()) return matched;

        Set<String> usedPaths = new HashSet<>();
        Map<String, List<JsonHotkeyNode>> byLeaf = new LinkedHashMap<>();
        Map<String, JsonHotkeyNode> byPath = new HashMap<>();
        Map<String, List<JsonHotkeyNode>> byNormLeaf = new HashMap<>();
        for (JsonHotkeyNode n : nodes) {
            byPath.put(n.dotPath().toLowerCase(Locale.ROOT), n);
            byLeaf.computeIfAbsent(n.leafName().toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(n);
            byNormLeaf.computeIfAbsent(normalizeToken(n.leafName()), k -> new ArrayList<>()).add(n);
        }

        // 1) Exact dot-path or unique leaf-name match against untranslated configName.
        for (Discovered d : discovered) {
            if (d.configName == null || d.configName.isBlank()) continue;
            String lower = d.configName.toLowerCase(Locale.ROOT);
            JsonHotkeyNode hit = byPath.get(lower);
            if (hit == null) {
                List<JsonHotkeyNode> leaves = byLeaf.get(lower);
                if (leaves != null && leaves.size() == 1) hit = leaves.get(0);
            }
            if (hit == null) {
                List<JsonHotkeyNode> normHits = byNormLeaf.get(normalizeToken(d.configName));
                if (normHits != null && normHits.size() == 1) hit = normHits.get(0);
            }
            if (hit != null && usedPaths.add(hit.dotPath())) {
                matched.put(d, hit);
            }
        }

        // 2) Unique non-empty keysValue match only when unambiguous on BOTH sides.
        Map<String, List<Discovered>> liveByKeys = new HashMap<>();
        for (Discovered d : discovered) {
            if (matched.containsKey(d)) continue;
            String sig = normalizeKeysValue(d.rawKeys);
            if (sig.isEmpty()) continue;
            liveByKeys.computeIfAbsent(sig, k -> new ArrayList<>()).add(d);
        }
        Map<String, List<JsonHotkeyNode>> jsonByKeys = new HashMap<>();
        for (JsonHotkeyNode n : nodes) {
            if (usedPaths.contains(n.dotPath())) continue;
            String sig = normalizeKeysValue(n.keysValue());
            if (sig.isEmpty()) continue;
            jsonByKeys.computeIfAbsent(sig, k -> new ArrayList<>()).add(n);
        }
        for (Map.Entry<String, List<Discovered>> e : liveByKeys.entrySet()) {
            if (e.getValue().size() != 1) continue;
            List<JsonHotkeyNode> jMatches = jsonByKeys.get(e.getKey());
            if (jMatches != null && jMatches.size() == 1) {
                JsonHotkeyNode n = jMatches.get(0);
                if (usedPaths.add(n.dotPath())) matched.put(e.getValue().get(0), n);
            }
        }
        return matched;
    }

    static String normalizeKeysValue(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String[] parts = raw.toUpperCase(Locale.ROOT).split(",");
        List<String> clean = new ArrayList<>(parts.length);
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty() && !t.equals("NONE") && !t.equals("UNKNOWN")) clean.add(t);
        }
        Collections.sort(clean);
        return String.join(",", clean);
    }

    private static String normalizeToken(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) sb.append(c);
        }
        return sb.toString();
    }

    static String prettyConfigName(String raw) {
        if (raw == null || raw.isBlank()) return "?";
        String spaced = raw.replace('_', ' ').replace('-', ' ')
                .replaceAll("([a-z0-9])([A-Z])", "$1 $2").trim();
        if (spaced.isEmpty()) return raw;
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    private static String uniqueStableKey(Set<String> used, String base) {
        if (used.add(base)) return base;
        int i = 2;
        while (!used.add(base + "#" + i)) i++;
        return base + "#" + i;
    }

    // ------------------------------------------------------------------ reflection helpers

    private static Object invokeStaticNoArg(Class<?> cls, String name) {
        try {
            Method m = cls.getMethod(name);
            return m.invoke(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String invokeOptionalString(Object target, String name) {
        if (target == null) return null;
        try {
            Object v = target.getClass().getMethod(name).invoke(target);
            return v instanceof String s && !s.isBlank() ? s : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object readFieldValue(Object target, String fieldName) {
        if (target == null) return null;
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static List<Field> allInstanceFields(Class<?> cls) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) fields.add(f);
            }
        }
        return fields;
    }
}

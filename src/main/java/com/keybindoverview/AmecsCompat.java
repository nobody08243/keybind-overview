package com.keybindoverview;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Optional Amecs access. The complete modifier state is read and restored without linking Amecs. */
public final class AmecsCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("KeybindOverview");
    private static final Set<String> WARNED_READ_FAILURES = ConcurrentHashMap.newKeySet();
    private static final Set<String> WARNED_NULL_SNAPSHOT = ConcurrentHashMap.newKeySet();

    /** Non-null means Amecs described this mapping, even when the list is empty. */
    public record Modifiers(List<String> extraSaveKeys) {
        public Modifiers {
            extraSaveKeys = extraSaveKeys == null ? List.of() : List.copyOf(extraSaveKeys);
        }

        public boolean isEmpty() {
            return extraSaveKeys.isEmpty();
        }
    }

    /** Internal seam so rollback semantics can be unit-tested without linking Amecs or Minecraft. */
    interface ModifierAccess {
        boolean getControl() throws Exception;
        boolean getAlt() throws Exception;
        boolean getShift() throws Exception;
        void setControl(boolean value) throws Exception;
        void setAlt(boolean value) throws Exception;
        void setShift(boolean value) throws Exception;
    }

    /** Pure outcome of {@link #applyFlagsAtomically}. */
    record RestoreOutcome(boolean ok, boolean rolledBack, boolean rollbackIncomplete, Throwable failure) {}

    private AmecsCompat() {}

    /** True only when Amecs reported at least one non-empty bound modifier key. */
    public static boolean hasModifiers(Modifiers modifiers) {
        return modifiers != null && !modifiers.isEmpty();
    }

    public static Modifiers readBoundModifiers(KeyMapping mapping) {
        if (mapping == null || !FabricLoader.getInstance().isModLoaded("amecs")) return null;
        try {
            Object modifiers = boundModifierObject(mapping);
            if (modifiers == null) {
                warnReadOnce(mapping.getName(), null, "Amecs returned null bound modifiers");
                return null;
            }
            List<String> extras = new ArrayList<>(3);
            addIfPressed(modifiers, "getControl", "key.keyboard.left.control", mapping.saveString(), extras);
            addIfPressed(modifiers, "getAlt", "key.keyboard.left.alt", mapping.saveString(), extras);
            addIfPressed(modifiers, "getShift", "key.keyboard.left.shift", mapping.saveString(), extras);
            WARNED_READ_FAILURES.remove(mapping.getName());
            return new Modifiers(List.copyOf(extras));
        } catch (Throwable t) {
            warnReadOnce(mapping.getName(), t, "Unable to read Amecs modifiers");
            return null;
        }
    }

    private static void warnReadOnce(String mappingName, Throwable t, String message) {
        String key = mappingName == null ? "" : mappingName;
        if (!WARNED_READ_FAILURES.add(key)) return;
        if (t != null) LogSanitizer.warn(LOGGER, message + " for {}", t, key);
        else LOGGER.warn("{} for {}", message, key);
    }

    /**
     * Restores all three modifier flags on the live bound combination (including an empty set).
     * Resolves getters/setters and snapshots prior flags before mutating; rolls back any
     * partial writes if a later setter fails.
     */
    public static boolean restoreBoundModifiers(KeyMapping mapping, Modifiers snapshot) {
        if (mapping == null) return true;
        if (snapshot == null) {
            if (FabricLoader.getInstance().isModLoaded("amecs") && WARNED_NULL_SNAPSHOT.add(mapping.getName())) {
                LOGGER.warn("Skipping Amecs modifier restore for {} because snapshot modifiers were unavailable",
                        mapping.getName());
            }
            return true;
        }
        try {
            Object modifiers = boundModifierObject(mapping);
            if (modifiers == null) {
                LOGGER.warn("Unable to restore Amecs modifiers for {}: Amecs returned null modifiers object",
                        mapping.getName());
                return false;
            }
            Class<?> cls = modifiers.getClass();
            Method getCtrl = cls.getMethod("getControl");
            Method getAlt = cls.getMethod("getAlt");
            Method getShift = cls.getMethod("getShift");
            Method setCtrl = cls.getMethod("setControl", boolean.class);
            Method setAlt = cls.getMethod("setAlt", boolean.class);
            Method setShift = cls.getMethod("setShift", boolean.class);
            ModifierAccess access = new ModifierAccess() {
                @Override public boolean getControl() throws Exception { return Boolean.TRUE.equals(getCtrl.invoke(modifiers)); }
                @Override public boolean getAlt() throws Exception { return Boolean.TRUE.equals(getAlt.invoke(modifiers)); }
                @Override public boolean getShift() throws Exception { return Boolean.TRUE.equals(getShift.invoke(modifiers)); }
                @Override public void setControl(boolean value) throws Exception { setCtrl.invoke(modifiers, value); }
                @Override public void setAlt(boolean value) throws Exception { setAlt.invoke(modifiers, value); }
                @Override public void setShift(boolean value) throws Exception { setShift.invoke(modifiers, value); }
            };
            List<String> keys = snapshot.extraSaveKeys();
            RestoreOutcome outcome = applyFlagsAtomically(access,
                    keys.contains("key.keyboard.left.control"),
                    keys.contains("key.keyboard.left.alt"),
                    keys.contains("key.keyboard.left.shift"));
            if (!outcome.ok()) {
                if (outcome.rollbackIncomplete()) {
                    LogSanitizer.warn(LOGGER,
                            "Amecs modifier restore failed for {} and rollback was incomplete",
                            outcome.failure(), mapping.getName());
                } else if (outcome.rolledBack()) {
                    LogSanitizer.warn(LOGGER,
                            "Amecs modifier restore failed for {} (previous flags rolled back)",
                            outcome.failure(), mapping.getName());
                } else {
                    LogSanitizer.warn(LOGGER, "Unable to restore Amecs modifiers for {}",
                            outcome.failure(), mapping.getName());
                }
                return false;
            }
            return true;
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "Unable to restore Amecs modifiers for {}", t, mapping.getName());
            return false;
        }
    }

    /**
     * Reads current flags before any mutation; if a setter throws mid-way, reverts every flag
     * already written in reverse order so the live keybind is not left half-modified.
     */
    static RestoreOutcome applyFlagsAtomically(ModifierAccess access,
                                               boolean targetCtrl, boolean targetAlt, boolean targetShift) {
        final boolean prevCtrl;
        final boolean prevAlt;
        final boolean prevShift;
        try {
            prevCtrl = access.getControl();
            prevAlt = access.getAlt();
            prevShift = access.getShift();
        } catch (Throwable t) {
            return new RestoreOutcome(false, false, false, t);
        }
        boolean wroteCtrl = false;
        boolean wroteAlt = false;
        boolean wroteShift = false;
        try {
            access.setControl(targetCtrl);
            wroteCtrl = true;
            access.setAlt(targetAlt);
            wroteAlt = true;
            access.setShift(targetShift);
            wroteShift = true;
            return new RestoreOutcome(true, false, false, null);
        } catch (Throwable t) {
            boolean rollbackFailed = false;
            if (wroteShift) {
                try { access.setShift(prevShift); } catch (Throwable rt) { rollbackFailed = true; t.addSuppressed(rt); }
            }
            if (wroteAlt) {
                try { access.setAlt(prevAlt); } catch (Throwable rt) { rollbackFailed = true; t.addSuppressed(rt); }
            }
            if (wroteCtrl) {
                try { access.setControl(prevCtrl); } catch (Throwable rt) { rollbackFailed = true; t.addSuppressed(rt); }
            }
            boolean attemptedRollback = wroteCtrl || wroteAlt || wroteShift;
            return new RestoreOutcome(false, attemptedRollback && !rollbackFailed, rollbackFailed, t);
        }
    }

    /** New API first, legacy view second. Falls back on any throwable from the new API. */
    private static Object boundModifierObject(KeyMapping mapping) throws Throwable {
        Throwable firstError = null;
        try {
            Class<?> api = Class.forName("de.siphalor.amecs.key_modifiers.api.AmecsKeyModifiersApi");
            Method read = api.getMethod("getBoundModifiers", KeyMapping.class);
            Object result = read.invoke(null, mapping);
            if (result != null) return result;
        } catch (Throwable t) {
            firstError = t;
            LogSanitizer.debug(LOGGER, "Amecs new API unavailable/failed for {}, trying legacy API",
                    t, mapping.getName());
        }
        try {
            Class<?> utils = Class.forName("de.siphalor.amecs.api.KeyBindingUtils");
            Method read = utils.getMethod("getBoundModifiers", KeyMapping.class);
            return read.invoke(null, mapping);
        } catch (Throwable legacyError) {
            if (firstError != null && legacyError != firstError) {
                legacyError.addSuppressed(firstError);
            }
            throw legacyError;
        }
    }

    private static void addIfPressed(Object modifiers, String getter, String saveKey,
                                     String primary, List<String> out) throws Exception {
        Object value = modifiers.getClass().getMethod(getter).invoke(modifiers);
        if (Boolean.TRUE.equals(value) && !saveKey.equals(primary)) out.add(saveKey);
    }
}

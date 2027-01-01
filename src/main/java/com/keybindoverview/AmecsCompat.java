package com.keybindoverview;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Optional Amecs access. The complete modifier state is read and restored without linking Amecs. */
public final class AmecsCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("KeybindOverview");

    /** Non-null means Amecs described this mapping, even when the list is empty. */
    public record Modifiers(List<String> extraSaveKeys) {}

    private AmecsCompat() {}

    public static Modifiers readBoundModifiers(KeyMapping mapping) {
        if (mapping == null || !FabricLoader.getInstance().isModLoaded("amecs")) return null;
        try {
            Object modifiers = boundModifierObject(mapping);
            if (modifiers == null) return null;
            List<String> extras = new ArrayList<>(3);
            addIfPressed(modifiers, "getControl", "key.keyboard.left.control", mapping.saveString(), extras);
            addIfPressed(modifiers, "getAlt", "key.keyboard.left.alt", mapping.saveString(), extras);
            addIfPressed(modifiers, "getShift", "key.keyboard.left.shift", mapping.saveString(), extras);
            return new Modifiers(List.copyOf(extras));
        } catch (Throwable t) {
            LogSanitizer.debug(LOGGER, "Unable to read Amecs modifiers for {}", t, mapping.getName());
            return null;
        }
    }

    /** Restores all three modifier flags on the live bound combination, including an empty set. */
    public static boolean restoreBoundModifiers(KeyMapping mapping, Modifiers snapshot) {
        if (mapping == null || snapshot == null) return true;
        try {
            Object modifiers = boundModifierObject(mapping);
            if (modifiers == null) return false;
            List<String> keys = snapshot.extraSaveKeys();
            modifiers.getClass().getMethod("setControl", boolean.class).invoke(modifiers,
                    keys.contains("key.keyboard.left.control"));
            modifiers.getClass().getMethod("setAlt", boolean.class).invoke(modifiers,
                    keys.contains("key.keyboard.left.alt"));
            modifiers.getClass().getMethod("setShift", boolean.class).invoke(modifiers,
                    keys.contains("key.keyboard.left.shift"));
            return true;
        } catch (Throwable t) {
            LogSanitizer.warn(LOGGER, "Unable to restore Amecs modifiers for {}", t, mapping.getName());
            return false;
        }
    }

    /** New API first, legacy view second. Both expose the same getters/setters used above. */
    private static Object boundModifierObject(KeyMapping mapping) throws Exception {
        try {
            Class<?> api = Class.forName("de.siphalor.amecs.key_modifiers.api.AmecsKeyModifiersApi");
            Method read = api.getMethod("getBoundModifiers", KeyMapping.class);
            return read.invoke(null, mapping);
        } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            Class<?> utils = Class.forName("de.siphalor.amecs.api.KeyBindingUtils");
            Method read = utils.getMethod("getBoundModifiers", KeyMapping.class);
            return read.invoke(null, mapping);
        }
    }

    private static void addIfPressed(Object modifiers, String getter, String saveKey,
                                     String primary, List<String> out) throws Exception {
        Object value = modifiers.getClass().getMethod(getter).invoke(modifiers);
        if (Boolean.TRUE.equals(value) && !saveKey.equals(primary)) out.add(saveKey);
    }
}

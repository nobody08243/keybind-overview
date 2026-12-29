package com.keybindoverview;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Optional reader for Amecs' official bound-modifier API.
 *
 * <p>Amecs keeps modifiers separately from {@link KeyMapping#saveString()}. Reading only that
 * string collapses Alt+I and plain I onto the same signature. The legacy API remains bundled by
 * current Amecs releases and works for every vanilla-registry mapping, including mappings created
 * by other mods. No Amecs class is linked at build time, so the mod remains optional.</p>
 */
public final class AmecsCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("KeybindOverview");

    /** Non-null means Amecs successfully described this mapping, even when the list is empty. */
    public record Modifiers(List<String> extraSaveKeys) {}

    private AmecsCompat() {}

    public static Modifiers readBoundModifiers(KeyMapping mapping) {
        if (mapping == null || !FabricLoader.getInstance().isModLoaded("amecs")) return null;
        try {
            Class<?> utils = Class.forName("de.siphalor.amecs.api.KeyBindingUtils");
            Method read = utils.getMethod("getBoundModifiers", KeyMapping.class);
            Object modifiers = read.invoke(null, mapping);
            if (modifiers == null) return null;

            List<String> extras = new ArrayList<>(3);
            addIfPressed(modifiers, "getControl", "key.keyboard.left.control", mapping.saveString(), extras);
            addIfPressed(modifiers, "getAlt", "key.keyboard.left.alt", mapping.saveString(), extras);
            addIfPressed(modifiers, "getShift", "key.keyboard.left.shift", mapping.saveString(), extras);
            return new Modifiers(List.copyOf(extras));
        } catch (Throwable t) {
            // Fail closed: if the optional API is incompatible, retain the original vanilla-style
            // potential warnings instead of pretending a partial chord is authoritative.
            LOGGER.debug("Unable to read Amecs modifiers for {}", mapping.getName(), t);
            return null;
        }
    }

    private static void addIfPressed(Object modifiers, String getter, String saveKey,
                                     String primary, List<String> out) throws Exception {
        Object value = modifiers.getClass().getMethod(getter).invoke(modifiers);
        if (Boolean.TRUE.equals(value) && !saveKey.equals(primary)) out.add(saveKey);
    }
}

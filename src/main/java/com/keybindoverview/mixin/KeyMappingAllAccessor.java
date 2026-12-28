package com.keybindoverview.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/**
 * Exposes KeyMapping.ALL - the static registry every KeyMapping registers itself into at
 * construction time, no matter when it was created. This is a superset of
 * Options.keyMappings: it also catches keymappings created dynamically after game options
 * were initialised (which the vanilla controls screen never shows).
 */
@Mixin(KeyMapping.class)
public interface KeyMappingAllAccessor {

    @Accessor("ALL")
    static Map<String, KeyMapping> keybindOverview$getAll() {
        throw new AssertionError("Mixin accessor was not applied");
    }
}

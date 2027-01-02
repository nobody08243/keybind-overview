package com.keybindoverview.mixin;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.WidgetTooltipHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes AbstractWidget's tooltip holder so toolbar tooltips can be saved and restored verbatim. */
@Mixin(AbstractWidget.class)
public interface AbstractWidgetTooltipAccessor {

    @Accessor("tooltip")
    WidgetTooltipHolder keybindOverview$getTooltipHolder();
}
package com.abto.minecraft.mixin;

import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only access to immutable vanilla expression operands for compilation. */
@Mixin(targets="net.minecraft.world.level.levelgen.DensityFunctions$RangeChoice")
public interface RangeChoiceAccess {
    @Accessor("input") DensityFunction abto$input();
    @Accessor("minInclusive") double abto$minInclusive();
    @Accessor("maxExclusive") double abto$maxExclusive();
    @Accessor("whenInRange") DensityFunction abto$whenInRange();
    @Accessor("whenOutOfRange") DensityFunction abto$whenOutOfRange();
}

package com.abto.minecraft.mixin;

import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets="net.minecraft.world.level.levelgen.DensityFunctions$Mapped")
public interface NoiseMapAccess {
    @Accessor("input") DensityFunction abto$input();
}

package com.abto.minecraft.mixin;

import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only native surface-search operands; no world/cache state is exposed. */
@Mixin(targets="net.minecraft.world.level.levelgen.DensityFunctions$FindTopSurface")
public interface FindTopSurfaceAccess {
    @Accessor("density") DensityFunction abto$density();
    @Accessor("upperBound") DensityFunction abto$upperBound();
    @Accessor("lowerBound") int abto$lowerBound();
    @Accessor("cellHeight") int abto$cellHeight();
}

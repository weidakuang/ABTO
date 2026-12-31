package com.abto.minecraft.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets="net.minecraft.world.level.levelgen.NoiseChunk$CacheAllInCell")
public interface CellDensityAccess {
    @Accessor("values") double[] abto$densities();
}

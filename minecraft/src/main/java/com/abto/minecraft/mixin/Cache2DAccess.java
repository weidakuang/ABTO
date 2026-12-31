package com.abto.minecraft.mixin;

import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Access the native cache object; no duplicate cache or world-level storage. */
@Mixin(targets="net.minecraft.world.level.levelgen.NoiseChunk$Cache2D")
public interface Cache2DAccess {
    @Accessor("function") DensityFunction abto$cacheInput();
    @Accessor("lastPos2D") long abto$cachePosition();
    @Accessor("lastPos2D") void abto$cachePosition(long position);
    @Accessor("lastValue") double abto$cacheValue();
    @Accessor("lastValue") void abto$cacheValue(double value);
}

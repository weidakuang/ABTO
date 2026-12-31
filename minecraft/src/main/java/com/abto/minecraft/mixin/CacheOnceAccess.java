package com.abto.minecraft.mixin;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Native per-owner state, never a global evaluation cache. */
@Mixin(targets="net.minecraft.world.level.levelgen.NoiseChunk$CacheOnce")
public interface CacheOnceAccess {
    @Accessor("this$0") NoiseChunk abto$onceOwner();
    @Accessor("function") DensityFunction abto$onceInput();
    @Accessor("lastCounter") long abto$onceCounter();
    @Accessor("lastCounter") void abto$onceCounter(long value);
    @Accessor("lastValue") double abto$onceValue();
    @Accessor("lastValue") void abto$onceValue(double value);
    @Accessor("lastArray") double[] abto$onceArray();
    @Accessor("lastArrayCounter") long abto$onceArrayCounter();
}

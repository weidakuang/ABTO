package com.abto.minecraft.mixin;

import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(NoiseChunk.class)
public interface InterpolationContextAccess {
    @Accessor("interpolationCounter") long abto$interpolationCounter();
    @Accessor("arrayInterpolationCounter") long abto$arrayInterpolationCounter();
    @Accessor("arrayIndex") int abto$arrayIndex();
    @Accessor("fillingCell") boolean abto$fillingCell();
    @Accessor("interpolating") boolean abto$interpolating();
    @Accessor("inCellX") int abto$inCellX();
    @Accessor("inCellY") int abto$inCellY();
    @Accessor("inCellZ") int abto$inCellZ();
    @Accessor("cellWidth") int abto$cellWidth();
    @Accessor("cellHeight") int abto$cellHeight();
}

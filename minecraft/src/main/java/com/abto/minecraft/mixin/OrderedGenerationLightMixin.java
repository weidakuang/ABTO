package com.abto.minecraft.mixin;

import com.abto.minecraft.OrderedNoiseGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldGenLevel;
import org.spongepowered.asm.mixin.Mixin;

/** Versioned ABTO generation rules: decoration must not observe asynchronously lit neighbors.
 * Use the unlit generation view for placement predicates; live-world lighting is unaffected.
 */
@Mixin(WorldGenRegion.class)
public abstract class OrderedGenerationLightMixin implements WorldGenLevel {
    private boolean abto$ordered(){return getLevel().getChunkSource().getGenerator() instanceof OrderedNoiseGenerator;}
    @Override public int getRawBrightness(BlockPos pos,int darkness){
        return abto$ordered()?0:WorldGenLevel.super.getRawBrightness(pos,darkness);
    }
    @Override public int getBrightness(LightLayer layer,BlockPos pos){
        return abto$ordered()?0:WorldGenLevel.super.getBrightness(layer,pos);
    }
}

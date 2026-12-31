package com.abto.minecraft.mixin;

import com.abto.minecraft.TiledNoiseGenerator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(WorldGenRegion.class)
public abstract class TiledFeatureHeightMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private ChunkStep generatingStep;

    @ModifyVariable(method="getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private Heightmap.Types abto$featureHeight(Heightmap.Types type) {
        if(generatingStep.targetStatus()!=ChunkStatus.FEATURES
                ||!(level.getChunkSource().getGenerator() instanceof TiledNoiseGenerator))return type;
        return switch(type){
            case OCEAN_FLOOR_WG -> Heightmap.Types.OCEAN_FLOOR;
            case WORLD_SURFACE_WG -> Heightmap.Types.WORLD_SURFACE;
            default -> type;
        };
    }
}

package com.abto.minecraft.mixin;

import com.abto.minecraft.TiledNoiseGenerator;
import com.abto.minecraft.generation.MemoryServer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.server.level.*;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.core.Holder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(WorldGenRegion.class)
public abstract class DecorationRegionMixin implements WorldGenLevel {
    @Shadow @Final private int centerChunkX,centerChunkZ;
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private ChunkStep generatingStep;
    @Unique private ChunkAccess[] abto$neighbors;

    @Inject(method="isOldChunkAround",at=@At("HEAD"),cancellable=true)
    private void abto$noLegacyRegions(ChunkPos pos, int radius, CallbackInfoReturnable<Boolean> ci) {
        // Only the private predictor is born empty. Saved worlds still need blending.
        if (MemoryServer.freshRelief(level)) ci.setReturnValue(false);
        else if (!(level.getServer() instanceof MemoryServer)) com.abto.minecraft.EmptyRegionProbe.enable(level);
    }

    @Override public Holder<Biome> getNoiseBiome(int x,int y,int z){
        var neighbors=abto$neighbors;
        if(neighbors!=null){
            int dx=(x>>2)-centerChunkX,dz=(z>>2)-centerChunkZ;
            if(dx>=-1&&dx<=1&&dz>=-1&&dz<=1){
                int index=(dx+1)*3+dz+1;
                var chunk=neighbors[index];
                var deps=generatingStep.directDependencies();
                int ring=(dx|dz)==0?0:1;
                if(chunk!=null&&ring<deps.size()&&ChunkStatus.BIOMES.isOrBefore(deps.get(ring)))return chunk.getNoiseBiome(x,y,z);
            }
        }
        return WorldGenLevel.super.getNoiseBiome(x,y,z);
    }

    @Redirect(method="getChunk(II)Lnet/minecraft/world/level/chunk/ChunkAccess;",
        at=@At(value="INVOKE",target="Lnet/minecraft/server/level/WorldGenRegion;getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;)Lnet/minecraft/world/level/chunk/ChunkAccess;"),require=1,allow=1)
    private ChunkAccess abto$neighbor(WorldGenRegion region,int x,int z,ChunkStatus status){
        int dx=x-centerChunkX+1,dz=z-centerChunkZ+1;
        if(dx<0||dx>2||dz<0||dz>2||status!=ChunkStatus.EMPTY)return region.getChunk(x,z,status);
        if(abto$neighbors==null){
            if(generatingStep.targetStatus()!=ChunkStatus.FEATURES
                ||!(level.getChunkSource().getGenerator() instanceof TiledNoiseGenerator)
                ||!com.abto.core.RegionExecutor.isGenerationWorker())return region.getChunk(x,z,status);
            abto$neighbors=new ChunkAccess[9];
        }
        int index=dx*3+dz;
        var known=abto$neighbors[index];
        if(known!=null)return known;
        return abto$neighbors[index]=region.getChunk(x,z,status);
    }
}

package com.abto.minecraft.mixin;

import com.abto.minecraft.TiledNoiseGenerator;
import net.minecraft.server.level.*;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldGenRegion.class)
public abstract class DecorationRegionMixin {
    @Shadow @Final private int centerChunkX,centerChunkZ;
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private ChunkStep generatingStep;
    @Unique private ChunkAccess[] abto$neighbors;

    @Inject(method="getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
        at=@At("HEAD"),cancellable=true,require=1)
    private void abto$biomeNeighbor(int x,int z,ChunkStatus status,boolean load,CallbackInfoReturnable<ChunkAccess> result){
        if(status!=ChunkStatus.BIOMES||abto$neighbors==null)return;
        int dx=x-centerChunkX,dz=z-centerChunkZ;
        if(dx< -1||dx>1||dz< -1||dz>1)return;
        var known=abto$neighbors[(dx+1)*3+dz+1];
        if(known==null)return;
        // The region resolves all permitted requests to the same maximum stage.
        var dependencies=generatingStep.directDependencies();
        int ring=(dx|dz)==0?0:1;
        if(ring<dependencies.size()&&status.isOrBefore(dependencies.get(ring)))result.setReturnValue(known);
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

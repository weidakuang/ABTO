package com.abto.gametest.mixin;

import com.abto.minecraft.mixin.CandidateChunkRequests;
import com.abto.minecraft.C2meGeneration;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only hypothesis, deliberately excluded from release jars and live worlds. */
@Mixin(ChunkStep.class)
public abstract class OrderedGenerationMixin {
    @Inject(method="apply",at=@At("HEAD"),cancellable=true)
    private void abto$ordered(WorldGenContext context,StaticCache2D<GenerationChunkHolder> cache,ChunkAccess chunk,
                             CallbackInfoReturnable<CompletableFuture<ChunkAccess>> callback) {
        var step=(ChunkStep)(Object)this;
        if(!(context.level().getServer() instanceof com.abto.minecraft.generation.MemoryServer))return;
        if(!chunk.getPersistedStatus().isBefore(step.targetStatus()))return;
        boolean features=step.targetStatus()==ChunkStatus.FEATURES;
        if(!features&&step.targetStatus()!=ChunkStatus.INITIALIZE_LIGHT)return;
        var p=chunk.getPos();int rank=Math.floorMod(p.x(),3)*3+Math.floorMod(p.z(),3);
        int radius=features?2:1;
        // A FEATURES task writes/reads its 3x3 area. Overlapping areas have distinct
        // ranks; each edge points to a strictly lower rank, so this graph is finite.
        var dependencies=CompletableFuture.supplyAsync(()->{
            var requests=new ArrayList<CompletableFuture<?>>();
            for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++) {
                int x=p.x()+dx,z=p.z()+dz;
                if(features&&Math.floorMod(x,3)*3+Math.floorMod(z,3)>=rank)continue;
                if(dx==0&&dz==0)continue;
                requests.add(((CandidateChunkRequests)context.level().getChunkSource()).abto$request(x,z,ChunkStatus.FEATURES,true)
                    .thenAccept(result->{if(!result.isSuccess())throw new IllegalStateException("ordered dependency unloaded");}));
            }
            return CompletableFuture.allOf(requests.toArray(CompletableFuture[]::new));
        },context.mainThreadExecutor()).thenCompose(future->future);
        callback.setReturnValue(dependencies.thenCompose(ignored->C2meGeneration.apply(step.task(),context,step,cache,chunk)).thenApply(result->{
            if(result instanceof ProtoChunk proto&&proto.getPersistedStatus().isBefore(step.targetStatus()))proto.setPersistedStatus(step.targetStatus());
            return result;
        }));
    }
}

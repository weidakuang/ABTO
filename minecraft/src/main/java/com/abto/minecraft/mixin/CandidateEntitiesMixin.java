package com.abto.minecraft.mixin;

import com.abto.minecraft.generation.MemoryServer;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkStatusTasks.class)
public abstract class CandidateEntitiesMixin {
    @Inject(method="postLoadProtoChunk",at=@At("HEAD"),cancellable=true)
    private static void abto$noCandidateEntities(net.minecraft.server.level.ServerLevel level,net.minecraft.world.level.storage.ValueInput.ValueInputList entities,CallbackInfo ci) {
        if(level.getServer() instanceof MemoryServer)ci.cancel();
    }
    @Inject(method="generateSpawn",at=@At("HEAD"),cancellable=true)
    private static void abto$noSimulation(WorldGenContext context,ChunkStep step,StaticCache2D<GenerationChunkHolder> cache,ChunkAccess chunk,CallbackInfoReturnable<CompletableFuture<ChunkAccess>> ci) {
        if(context.level().getServer() instanceof MemoryServer)ci.setReturnValue(CompletableFuture.completedFuture(chunk));
    }
}

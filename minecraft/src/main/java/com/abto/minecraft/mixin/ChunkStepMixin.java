package com.abto.minecraft.mixin;

import com.abto.minecraft.C2meGeneration;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(ChunkStep.class)
public abstract class ChunkStepMixin {
    @Redirect(method="apply",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/chunk/status/ChunkStatusTask;doWork(Lnet/minecraft/world/level/chunk/status/WorldGenContext;Lnet/minecraft/world/level/chunk/status/ChunkStep;Lnet/minecraft/util/StaticCache2D;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;"),require=2)
    private CompletableFuture<ChunkAccess> abto$dispatch(ChunkStatusTask task,WorldGenContext context,ChunkStep step,StaticCache2D<GenerationChunkHolder> cache,ChunkAccess chunk) {
        return C2meGeneration.apply(task,context,step,cache,chunk);
    }
}

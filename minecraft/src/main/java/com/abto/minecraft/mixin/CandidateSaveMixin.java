package com.abto.minecraft.mixin;

import com.abto.minecraft.generation.MemoryServer;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.*;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkMap.class)
public abstract class CandidateSaveMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private BlockableEventLoop<Runnable> mainThreadExecutor;
    @Shadow private ChunkAccess createEmptyChunk(ChunkPos pos) { throw new AssertionError(); }

    @Inject(method="save",at=@At("HEAD"),cancellable=true)
    private void abto$noCandidateChunkFiles(CallbackInfoReturnable<Boolean> ci){if(level.getServer() instanceof MemoryServer)ci.setReturnValue(false);}

    @Inject(method="scheduleChunkLoad",at=@At("HEAD"),cancellable=true)
    private void abto$loadPristineChunk(ChunkPos pos, CallbackInfoReturnable<CompletableFuture<ChunkAccess>> ci) {
        if (!MemoryServer.freshRelief(level)) return;
        // This private world starts empty and never saves chunk files. Use the native
        // missing-chunk path on its owner without queueing empty reads behind mesh jobs.
        ci.setReturnValue(CompletableFuture.supplyAsync(() -> createEmptyChunk(pos), mainThreadExecutor::schedule));
    }
}

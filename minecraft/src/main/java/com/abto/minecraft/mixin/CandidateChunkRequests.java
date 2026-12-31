package com.abto.minecraft.mixin;

import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Used only on MemoryServer's owner. The public getChunkFuture blocks on that thread. */
@Mixin(ServerChunkCache.class)
public interface CandidateChunkRequests {
    @Invoker("getChunkFutureMainThread")
    CompletableFuture<ChunkResult<ChunkAccess>> abto$request(int x,int z,ChunkStatus status,boolean generate);
}

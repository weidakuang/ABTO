package com.abto.minecraft.mixin;

import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.*;
import net.minecraft.world.level.TicketStorage;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.*;

@Mixin(ServerChunkCache.class)
public interface GenerationRequests {
    @Invoker("getChunkFutureMainThread")
    CompletableFuture<ChunkResult<ChunkAccess>> abto$generate(int x,int z,ChunkStatus status,boolean load);
    @Invoker("getVisibleChunkIfPresent") ChunkHolder abto$visible(long position);
    @Accessor("ticketStorage") TicketStorage abto$tickets();
}

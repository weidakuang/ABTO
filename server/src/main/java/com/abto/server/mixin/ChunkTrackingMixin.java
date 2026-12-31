package com.abto.server.mixin;

import com.abto.server.ServerTransfers;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe native authorization and readiness; do not add tickets or postpone native sending. */
@Mixin(ChunkMap.class)
public abstract class ChunkTrackingMixin {
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private ServerLevel level;
    @Inject(method="readChunk",at=@At("RETURN"))
    private void abto$missing(ChunkPos pos,org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<java.util.concurrent.CompletableFuture<java.util.Optional<net.minecraft.nbt.CompoundTag>>> cir) {
        // Exceptional reads and corrupt/nonempty tags cannot be mistaken for new terrain.
        cir.getReturnValue().thenAccept(tag->{if(tag.isEmpty())level.getServer().execute(()->ServerTransfers.storageRead(level,pos,tag));});
    }
    @Inject(method="markChunkPendingToSend(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/ChunkPos;)V",at=@At("HEAD"))
    private void abto$interest(ServerPlayer player,ChunkPos pos,CallbackInfo ci){ServerTransfers.interest(player,pos);}
    @Inject(method="applyChunkTrackingView",at=@At("TAIL"))
    private void abto$authorized(ServerPlayer player,ChunkTrackingView next,CallbackInfo ci){ServerTransfers.trackingUpdated(player);}
    @Inject(method="onChunkReadyToSend",at=@At("HEAD"))
    private void abto$authorityReady(ChunkHolder holder,LevelChunk chunk,CallbackInfo ci){ServerTransfers.authorityReady(chunk);}
}

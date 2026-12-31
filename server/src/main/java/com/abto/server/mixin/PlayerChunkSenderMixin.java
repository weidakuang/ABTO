package com.abto.server.mixin;

import com.abto.server.ServerRuntime;
import com.abto.server.ServerTransfers;
import java.util.List;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep native pending/tracking/batch semantics intact during identity negotiation. */
@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin {
    @Shadow @Final private LongSet pendingChunks;
    @Unique private ServerPlayer abto$player;
    @Shadow private float desiredChunksPerTick;
    @Shadow private int unacknowledgedBatches;
    @Shadow private float batchQuota;
    @Shadow @Final private boolean memoryConnection;
    @Inject(method="sendNextChunks",at=@At("HEAD"),cancellable=true)
    private void abto$authenticationBarrier(ServerPlayer player,CallbackInfo ci){
        abto$player=player;
        com.abto.minecraft.Measurements.sendQueue(pendingChunks.size(),desiredChunksPerTick,unacknowledgedBatches);
        if(!ServerRuntime.maySend(player))ci.cancel();
    }
    @Inject(method="collectChunksToSend",at=@At("HEAD"),cancellable=true)
    private void abto$verified(ChunkMap map,ChunkPos pos,org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<List<LevelChunk>> cir){
        if(abto$player==null||!com.abto.server.StrictTransfers.enabled(abto$player))return;
        // Apply readiness BEFORE the native quota. Otherwise one nearby generation
        // dependency can repeatedly consume the selection and starve ready chunks.
        int limit=net.minecraft.util.Mth.floor(batchQuota);
        var ready=pendingChunks.longStream().mapToObj(map::getChunkToSend)
            .filter(java.util.Objects::nonNull)
            .filter(chunk->com.abto.server.StrictTransfers.ready(abto$player,chunk))
            .sorted(java.util.Comparator.comparingInt(chunk->pos.distanceSquared(chunk.getPos())));
        var selected=(memoryConnection?ready:ready.limit(Math.max(0,limit))).toList();
        for(var chunk:selected)pendingChunks.remove(chunk.getPos().pack());
        cir.setReturnValue(selected);
    }
    @Redirect(method="sendChunk",at=@At(value="INVOKE",target="Lnet/minecraft/server/network/ServerGamePacketListenerImpl;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private static void abto$initialPacket(ServerGamePacketListenerImpl receiver,Packet<?> packet,ServerGamePacketListenerImpl connection,ServerLevel level,LevelChunk chunk) {
        ServerTransfers.send(connection,level,chunk,packet);
    }
    @Inject(method="dropChunk",at=@At("HEAD"))
    private void abto$forget(ServerPlayer player,ChunkPos pos,CallbackInfo ci){ServerTransfers.drop(player,pos);}
}

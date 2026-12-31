package com.abto.server.mixin;

import com.abto.server.StrictTransfers;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Covers native direct block events as well as ChunkHolder broadcasts, in one ordering queue. */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class InitialPacketGateMixin {
    @Inject(method="send(Lnet/minecraft/network/protocol/Packet;)V",at=@At("HEAD"),cancellable=true)
    private void abto$defer(Packet<?> packet,CallbackInfo ci){
        if((Object)this instanceof ServerGamePacketListenerImpl listener&&StrictTransfers.defer(listener.player,packet))ci.cancel();
    }
}

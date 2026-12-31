package com.abto.client.mixin;

import com.abto.client.ClientRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientLifecycleMixin {
    @Inject(method="handleLevelChunkWithLight",at=@At("HEAD"),cancellable=true)
    private void abto$nativeFull(ClientboundLevelChunkWithLightPacket packet,CallbackInfo ci){
        if(Minecraft.getInstance().packetProcessor().isSameThread()){if(ClientRuntime.networkFull()){ci.cancel();return;}ClientRuntime.forget(packet.getX(),packet.getZ());}
    }
    @Inject(method="handleForgetLevelChunk",at=@At("HEAD"))
    private void abto$nativeForget(ClientboundForgetLevelChunkPacket packet,CallbackInfo ci){
        if(Minecraft.getInstance().packetProcessor().isSameThread())ClientRuntime.forget(packet.pos().x(),packet.pos().z());
    }
    @Inject(method="handleRespawn",at=@At("HEAD"))
    private void abto$nativeRespawn(ClientboundRespawnPacket packet,CallbackInfo ci){
        if(Minecraft.getInstance().packetProcessor().isSameThread())ClientRuntime.clearCandidates();
    }
    @Inject(method="handleChunksBiomes",at=@At("HEAD"),cancellable=true)
    private void abto$biomes(ClientboundChunksBiomesPacket packet,CallbackInfo ci){if(Minecraft.getInstance().packetProcessor().isSameThread()&&ClientRuntime.nativeUpdate(packet))ci.cancel();}
    @Inject(method="handleBlockUpdate",at=@At("HEAD"),cancellable=true)
    private void abto$block(ClientboundBlockUpdatePacket packet,CallbackInfo ci){if(Minecraft.getInstance().packetProcessor().isSameThread()&&ClientRuntime.nativeUpdate(packet))ci.cancel();}
    @Inject(method="handleChunkBlocksUpdate",at=@At("HEAD"),cancellable=true)
    private void abto$section(ClientboundSectionBlocksUpdatePacket packet,CallbackInfo ci){if(Minecraft.getInstance().packetProcessor().isSameThread()&&ClientRuntime.nativeUpdate(packet))ci.cancel();}
    @Inject(method="handleLightUpdatePacket",at=@At("HEAD"),cancellable=true)
    private void abto$light(ClientboundLightUpdatePacket packet,CallbackInfo ci){if(Minecraft.getInstance().packetProcessor().isSameThread()&&ClientRuntime.nativeUpdate(packet))ci.cancel();}
    @Inject(method="handleBlockEntityData",at=@At("HEAD"),cancellable=true)
    private void abto$entity(ClientboundBlockEntityDataPacket packet,CallbackInfo ci){if(Minecraft.getInstance().packetProcessor().isSameThread()&&ClientRuntime.nativeUpdate(packet))ci.cancel();}
    @Inject(method="handleBlockEvent",at=@At("HEAD"),cancellable=true)
    private void abto$event(ClientboundBlockEventPacket packet,CallbackInfo ci){if(Minecraft.getInstance().packetProcessor().isSameThread()&&ClientRuntime.nativeUpdate(packet))ci.cancel();}
}

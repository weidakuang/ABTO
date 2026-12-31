package com.abto.client.mixin;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ServerData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(ClientCommonPacketListenerImpl.class)
public interface ServerDataAccessor {
    @Accessor("serverData") ServerData abto$serverData();
}

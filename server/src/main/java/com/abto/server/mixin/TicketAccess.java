package com.abto.server.mixin;

import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(DistanceManager.class)
public interface TicketAccess {
    @Invoker("updatePlayerTickets") void abto$loadRadius(int radius);
}

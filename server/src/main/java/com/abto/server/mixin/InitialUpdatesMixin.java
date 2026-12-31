package com.abto.server.mixin;

import com.abto.server.StrictTransfers;
import java.util.List;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkHolder.class)
public abstract class InitialUpdatesMixin {
    @Shadow @Final private LevelHeightAccessor levelHeightAccessor;
    @Redirect(method="broadcastChanges",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ChunkHolder$PlayerProvider;getPlayers(Lnet/minecraft/world/level/ChunkPos;Z)Ljava/util/List;"),require=2)
    private List<ServerPlayer> abto$recipients(ChunkHolder.PlayerProvider provider,ChunkPos pos,boolean border) {
        var original=provider.getPlayers(pos,border);
        return levelHeightAccessor instanceof ServerLevel level?StrictTransfers.recipients(level,pos,original):original;
    }
}

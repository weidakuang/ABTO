package com.abto.server.mixin;

import com.abto.server.Revisions;
import net.minecraft.server.level.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerChunkCache.class)
public abstract class ChunkChangesMixin {
    @Shadow @Final private ServerLevel level;
    @Inject(method="blockChanged",at=@At("HEAD"))
    private void abto$invalidateBlock(net.minecraft.core.BlockPos pos,CallbackInfo ci){Revisions.changed(level,net.minecraft.world.level.ChunkPos.pack(pos.getX()>>4,pos.getZ()>>4));}
    @Inject(method="onLightUpdate",at=@At("HEAD"))
    private void abto$invalidateLight(net.minecraft.world.level.LightLayer layer,net.minecraft.core.SectionPos pos,CallbackInfo ci){Revisions.changed(level,net.minecraft.world.level.ChunkPos.pack(pos.x(),pos.z()));}
}

package com.abto.server.mixin;

import com.abto.server.Revisions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
public abstract class BlockEntityChangesMixin {
    @Inject(method="setChanged()V",at=@At("HEAD"))
    private void abto$invalidatePublicData(CallbackInfo ci) {
        if(((BlockEntity)(Object)this).getLevel() instanceof ServerLevel level)Revisions.changed(level,net.minecraft.world.level.ChunkPos.pack(((BlockEntity)(Object)this).getBlockPos().getX()>>4,((BlockEntity)(Object)this).getBlockPos().getZ()>>4));
    }
}

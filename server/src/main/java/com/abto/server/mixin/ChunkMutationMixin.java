package com.abto.server.mixin;

import com.abto.server.Revisions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public abstract class ChunkMutationMixin {
    @Inject(method="setBlockState",at=@At("RETURN"))
    private void abto$changed(CallbackInfoReturnable<BlockState> ci) {
        if(ci.getReturnValue()!=null&&((LevelChunk)(Object)this).getLevel() instanceof ServerLevel level)Revisions.changed(level,((LevelChunk)(Object)this).getPos().pack());
    }
}

package com.abto.minecraft.mixin;

import com.abto.minecraft.generation.MemoryServer;
import net.minecraft.server.level.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkMap.class)
public abstract class CandidateSaveMixin {
    @Shadow @Final private ServerLevel level;
    @Inject(method="save",at=@At("HEAD"),cancellable=true)
    private void abto$noCandidateChunkFiles(CallbackInfoReturnable<Boolean> ci){if(level.getServer() instanceof MemoryServer)ci.setReturnValue(false);}
}

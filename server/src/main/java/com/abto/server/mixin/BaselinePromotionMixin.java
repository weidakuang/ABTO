package com.abto.server.mixin;

import com.abto.server.BaselineCarrier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
public abstract class BaselinePromotionMixin {
    @Inject(method="<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ProtoChunk;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;)V",at=@At("RETURN"))
    private void abto$carry(ServerLevel level,ProtoChunk proto,LevelChunk.PostLoadProcessor postLoad,CallbackInfo ci){
        ((BaselineCarrier)this).abto$baseline(((BaselineCarrier)proto).abto$baseline());
    }
}

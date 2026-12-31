package com.abto.client.mixin;

import com.abto.client.ClientRuntime;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla's 30-second visual timeout cannot stand in for authenticated terrain installation. */
@Mixin(LevelLoadTracker.class)
public abstract class LevelLoadTrackerMixin {
    @Inject(method="isLevelReady",at=@At("RETURN"),cancellable=true)
    private void abto$waitForTerrain(CallbackInfoReturnable<Boolean> cir) {
        if(cir.getReturnValueZ()&&ClientRuntime.waitingForPlayerTerrain())cir.setReturnValue(false);
    }
}

package com.abto.gametest.mixin;

import java.util.function.BooleanSupplier;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test harness only: GameTestServer otherwise spins ticks without any pacing.
 * Serve owner/chunk tasks while waiting, without spending a core on empty ticks.
 * Loaded only by the native feature test runner, never by either release JAR. */
@Mixin(GameTestServer.class)
public abstract class FeatureBenchmarkPacingMixin {
    @Unique private long abto$featureTickStart;
    @Inject(method="tickServer",at=@At("HEAD"))
    private void abto$startTick(BooleanSupplier haveTime,CallbackInfo ci){abto$featureTickStart=System.nanoTime();}
    @Inject(method="waitUntilNextTick",at=@At("TAIL"))
    private void abto$pace(CallbackInfo ci){
        long deadline=abto$featureTickStart+50_000_000L;
        ((MinecraftServer)(Object)this).managedBlock(()->System.nanoTime()>=deadline);
    }
}

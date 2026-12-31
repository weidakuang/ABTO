package com.abto.gametest.mixin;
import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.gametest.PrewarmRegionTest;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(MemoryGeneration.class)
public abstract class PrewarmPhaseProbeMixin {
    @Inject(method="startPristine(Ljava/util/List;Ljava/util/function/BiConsumer;Ljava/util/concurrent/CompletableFuture;Z)V",at=@At("HEAD"),remap=false,require=1)
    private void phase(List<?> batch,BiConsumer<?,?> publisher,CompletableFuture<?> result,boolean prewarm,CallbackInfo ci){
        PrewarmRegionTest.observe((MemoryGeneration)(Object)this,batch.size(),result,prewarm);
    }
}

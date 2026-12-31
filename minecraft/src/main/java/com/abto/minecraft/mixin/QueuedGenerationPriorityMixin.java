package com.abto.minecraft.mixin;

import com.abto.minecraft.C2meGeneration;
import com.abto.minecraft.QueuedGenerationPriority;
import net.minecraft.server.level.ChunkHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mirror only the native queue level; never read mutable holder state off its owner. */
@Mixin(ChunkHolder.class)
public abstract class QueuedGenerationPriorityMixin implements QueuedGenerationPriority {
    @Shadow public abstract int getQueueLevel();
    @Unique private volatile int abto$publishedPriority=Integer.MAX_VALUE;
    @Inject(method="<init>",at=@At("RETURN"))
    private void abto$initialPriority(CallbackInfo ci){abto$publishedPriority=getQueueLevel();}
    @Inject(method="setQueueLevel",at=@At("RETURN"))
    private void abto$changedPriority(int value,CallbackInfo ci){
        abto$publishedPriority=value;C2meGeneration.refreshPriorities();
    }
    @Override public int abto$queuePriority(){return abto$publishedPriority;}
}

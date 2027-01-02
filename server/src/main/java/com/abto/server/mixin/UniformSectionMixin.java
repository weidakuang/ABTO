package com.abto.server.mixin;

import java.util.List;
import java.util.Optional;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.Strategy;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PalettedContainer.class)
public abstract class UniformSectionMixin<T> {
    @Shadow @Final private Strategy<T> strategy;

    @Inject(method="pack",at=@At("HEAD"),cancellable=true,require=0)
    private void abto$packUniform(Strategy<T> target, CallbackInfoReturnable<PalettedContainerRO.PackedData<T>> result) {
        if(target!=strategy || target.entryCount()!=4096 || target.globalMap()!=Block.BLOCK_STATE_REGISTRY)return;
        @SuppressWarnings("unchecked")
        var states=(PalettedContainer<T>)(Object)this;
        if(states.getClass()!=PalettedContainer.class || states.bitsPerEntry()!=0)return;
        states.acquire();
        try {
            if(states.bitsPerEntry()!=0)return;
            T value=states.get(0,0,0);
            if(value instanceof BlockState)
                result.setReturnValue(new PalettedContainerRO.PackedData<>(List.of(value),Optional.empty(),0));
        } finally {
            states.release();
        }
    }
}

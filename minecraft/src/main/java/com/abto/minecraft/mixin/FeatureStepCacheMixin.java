package com.abto.minecraft.mixin;

import com.abto.minecraft.FeatureStepCache;
import java.util.List;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraftforge.common.util.ClearableLazy;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge 65.1.3's lazy slow path can return its pre-lock null after another initializer wins. */
@Mixin(ChunkGenerator.class)
public abstract class FeatureStepCacheMixin {
    @Shadow @Final @Mutable private ClearableLazy<List<FeatureSorter.StepFeatureData>> featuresPerStep;
    @Inject(method="<init>(Lnet/minecraft/world/level/biome/BiomeSource;Ljava/util/function/Function;)V",at=@At("RETURN"))
    private void abto$guardFeatureSteps(CallbackInfo ci){
        // Bind the constructor that owns field initialization, including delegated calls.
        if(!(featuresPerStep instanceof FeatureStepCache<?>))featuresPerStep=new FeatureStepCache<>(featuresPerStep);
    }
}

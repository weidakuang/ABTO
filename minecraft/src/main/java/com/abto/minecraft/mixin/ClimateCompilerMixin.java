package com.abto.minecraft.mixin;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.C2meGeneration;
import com.abto.minecraft.density.ClimateCompiler;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** C2ME's climate channel coverage, lazily bound on ABTO generation workers. */
@Mixin(RandomState.class)
public class ClimateCompilerMixin {
    @Unique private final ClimateCompiler.Lazy abto$climate=new ClimateCompiler.Lazy();
    @Inject(method="sampler",at=@At("RETURN"),cancellable=true,require=1)
    private void abto$compiledClimate(CallbackInfoReturnable<Climate.Sampler> cir){
        boolean eligible=com.abto.minecraft.AbtoConfig.options().densityCompiler()&&RegionExecutor.isGenerationWorker()&&C2meGeneration.compatible();
        if(eligible)cir.setReturnValue(abto$climate.get(cir.getReturnValue(),true));
    }
}

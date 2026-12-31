package com.abto.minecraft.mixin;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.C2meGeneration;
import com.abto.minecraft.density.DensityCompiler;
import com.abto.minecraft.density.ClimateCompiler;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Compile wrapped cache/interpolator operands and the preliminary surface entry. */
@Mixin(NoiseChunk.class)
public class DensityCompilerMixin {
    @Inject(method="cachedClimateSampler",at=@At("RETURN"),cancellable=true,require=1)
    private void abto$chunkClimate(CallbackInfoReturnable<Climate.Sampler> cir){
        if(Boolean.getBoolean("abto.experimentalNoiseLeafCompiler")&&abto$densityCompilerEligible())
            cir.setReturnValue(ClimateCompiler.compileWrapped(cir.getReturnValue()));
    }
    @Redirect(method="<init>",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseRouter;preliminarySurfaceLevel()Lnet/minecraft/world/level/levelgen/DensityFunction;"),require=1)
    private DensityFunction abto$surfaceSearch(NoiseRouter wrapped){return abto$compile(wrapped.preliminarySurfaceLevel());}
    @ModifyArg(method="wrapNew",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseChunk$NoiseInterpolator;<init>(Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/levelgen/DensityFunction;)V"),index=1,require=1)
    private DensityFunction abto$interpolator(DensityFunction original){return abto$compile(original);}
    @ModifyArg(method="wrapNew",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseChunk$FlatCache;<init>(Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/levelgen/DensityFunction;Z)V"),index=1,require=1)
    private DensityFunction abto$flat(DensityFunction original){return abto$compile(original);}
    @ModifyArg(method="wrapNew",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseChunk$Cache2D;<init>(Lnet/minecraft/world/level/levelgen/DensityFunction;)V"),index=0,require=1)
    private DensityFunction abto$twoDimensional(DensityFunction original){return abto$compile(original);}
    @ModifyArg(method="wrapNew",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseChunk$CacheOnce;<init>(Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/levelgen/DensityFunction;)V"),index=1,require=1)
    private DensityFunction abto$once(DensityFunction original){return abto$compile(original);}
    @ModifyArg(method="wrapNew",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseChunk$CacheAllInCell;<init>(Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/levelgen/DensityFunction;)V"),index=1,require=1)
    private DensityFunction abto$cell(DensityFunction original){return abto$compile(original);}
    private static DensityFunction abto$compile(DensityFunction original){
        if(!abto$densityCompilerEligible())return original;
        return DensityCompiler.compile(original);
    }
    @org.spongepowered.asm.mixin.Unique
    private static boolean abto$densityCompilerEligible(){return com.abto.minecraft.AbtoConfig.options().densityCompiler()&&RegionExecutor.isGenerationWorker()&&C2meGeneration.compatible();}
}

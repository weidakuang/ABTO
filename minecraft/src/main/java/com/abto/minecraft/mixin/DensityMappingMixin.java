package com.abto.minecraft.mixin;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.C2meGeneration;
import com.abto.minecraft.density.DensityMapping;
import net.minecraft.world.level.levelgen.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(NoiseChunk.class)
public abstract class DensityMappingMixin {
    @org.spongepowered.asm.mixin.Unique
    private static boolean abto$densityMappingEligible(){return RegionExecutor.isGenerationWorker()&&C2meGeneration.compatible();}
    @Redirect(method="<init>",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/NoiseRouter;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/NoiseRouter;"),require=1,allow=1)
    private NoiseRouter abto$router(NoiseRouter router,DensityFunction.Visitor visitor){return abto$densityMappingEligible()?DensityMapping.router(router,visitor):router.mapAll(visitor);}
    @Redirect(method={"<init>","cachedClimateSampler"},at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/DensityFunction;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/DensityFunction;"),require=7,allow=7)
    private DensityFunction abto$function(DensityFunction function,DensityFunction.Visitor visitor){return abto$densityMappingEligible()?DensityMapping.map(function,visitor):function.mapAll(visitor);}
}

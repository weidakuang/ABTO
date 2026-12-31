package com.abto.minecraft.density;

import net.minecraft.world.level.levelgen.DensityFunction;

/** DFC-only entry; native compute/fill remain the reference and fallback. */
public interface CompiledInterpolator {
    double abto$computeInterpolated(DensityFunction.FunctionContext context);
    boolean abto$canFillInterpolated(DensityFunction.ContextProvider provider);
}

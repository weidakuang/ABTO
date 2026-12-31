package com.abto.minecraft.mixin;

import java.util.List;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only operands of the native, configured piecewise density expression. */
@Mixin(targets="net.minecraft.world.level.levelgen.DensityFunctions$IntervalSelect")
public interface IntervalSelectAccess {
    @Accessor("input") DensityFunction abto$input();
    @Accessor("thresholds") DoubleList abto$thresholds();
    @Accessor("functions") List<DensityFunction> abto$functions();
}

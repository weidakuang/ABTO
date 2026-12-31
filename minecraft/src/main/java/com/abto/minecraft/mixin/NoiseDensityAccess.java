package com.abto.minecraft.mixin;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(targets="net.minecraft.world.level.levelgen.DensityFunctions$Noise")
public interface NoiseDensityAccess {
    @Accessor("noise") DensityFunction.NoiseHolder abto$noise();
    @Accessor("xzScale") double abto$xzScale();
    @Accessor("yScale") double abto$yScale();
}

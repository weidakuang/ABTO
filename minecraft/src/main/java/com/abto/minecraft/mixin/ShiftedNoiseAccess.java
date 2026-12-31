package com.abto.minecraft.mixin;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(targets="net.minecraft.world.level.levelgen.DensityFunctions$ShiftedNoise")
public interface ShiftedNoiseAccess {
    @Accessor("noise") DensityFunction.NoiseHolder abto$noise();
    @Accessor("xzScale") double abto$xzScale();
    @Accessor("yScale") double abto$yScale();
    @Accessor("shiftX") DensityFunction abto$shiftX();
    @Accessor("shiftY") DensityFunction abto$shiftY();
    @Accessor("shiftZ") DensityFunction abto$shiftZ();
}

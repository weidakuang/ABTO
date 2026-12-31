package com.abto.minecraft.mixin;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(targets={"net.minecraft.world.level.levelgen.DensityFunctions$Shift","net.minecraft.world.level.levelgen.DensityFunctions$ShiftA","net.minecraft.world.level.levelgen.DensityFunctions$ShiftB"})
public interface ShiftDensityAccess {
    @Accessor("offsetNoise") DensityFunction.NoiseHolder abto$offsetNoise();
}

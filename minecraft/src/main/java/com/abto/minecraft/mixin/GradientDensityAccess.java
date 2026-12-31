package com.abto.minecraft.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(targets="net.minecraft.world.level.levelgen.DensityFunctions$YClampedGradient")
public interface GradientDensityAccess {
    @Accessor("fromY") int abto$fromY();
    @Accessor("toY") int abto$toY();
    @Accessor("fromValue") double abto$fromValue();
    @Accessor("toValue") double abto$toValue();
}

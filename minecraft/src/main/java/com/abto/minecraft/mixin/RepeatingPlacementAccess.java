package com.abto.minecraft.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import net.minecraft.world.level.levelgen.placement.RepeatingPlacement;

@Mixin(RepeatingPlacement.class)
public interface RepeatingPlacementAccess {
    @Invoker("count") int abto$count(net.minecraft.util.RandomSource random,net.minecraft.core.BlockPos origin);
}

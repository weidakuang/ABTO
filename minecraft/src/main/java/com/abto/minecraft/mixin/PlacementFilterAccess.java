package com.abto.minecraft.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import net.minecraft.world.level.levelgen.placement.*;

@Mixin(PlacementFilter.class)
public interface PlacementFilterAccess {
    @Invoker("shouldPlace") boolean abto$allows(PlacementContext context,net.minecraft.util.RandomSource random,net.minecraft.core.BlockPos origin);
}

package com.abto.minecraft.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import net.minecraft.world.level.levelgen.placement.HeightRangePlacement;

@Mixin(HeightRangePlacement.class)
public interface HeightRangePlacementAccess {
    @Accessor("height") net.minecraft.world.level.levelgen.heightproviders.HeightProvider abto$height();
}

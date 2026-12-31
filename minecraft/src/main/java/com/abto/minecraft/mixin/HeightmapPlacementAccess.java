package com.abto.minecraft.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import net.minecraft.world.level.levelgen.placement.HeightmapPlacement;

@Mixin(HeightmapPlacement.class)
public interface HeightmapPlacementAccess {
    @Accessor("heightmap") net.minecraft.world.level.levelgen.Heightmap.Types abto$map();
}

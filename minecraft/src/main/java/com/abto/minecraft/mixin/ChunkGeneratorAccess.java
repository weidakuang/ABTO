package com.abto.minecraft.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import net.minecraft.world.level.chunk.ChunkGenerator;

@Mixin(ChunkGenerator.class)
public interface ChunkGeneratorAccess {
    @Accessor("featuresPerStep") net.minecraftforge.common.util.ClearableLazy<java.util.List<net.minecraft.world.level.biome.FeatureSorter.StepFeatureData>> abto$steps();
}

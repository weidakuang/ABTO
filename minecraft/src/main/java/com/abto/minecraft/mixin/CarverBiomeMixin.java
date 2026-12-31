package com.abto.minecraft.mixin;

import java.util.function.Supplier;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Carvers write their own terrain; the radius-eight neighbor access only memoizes biome settings. */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class CarverBiomeMixin {
    @Redirect(method="applyCarvers",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/chunk/ChunkAccess;carverBiome(Ljava/util/function/Supplier;)Lnet/minecraft/world/level/biome/BiomeGenerationSettings;"))
    private BiomeGenerationSettings abto$publishedBiome(ChunkAccess chunk,Supplier<BiomeGenerationSettings> source) {
        synchronized(chunk){return chunk.carverBiome(source);}
    }
}

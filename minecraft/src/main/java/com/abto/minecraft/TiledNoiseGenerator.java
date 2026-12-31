package com.abto.minecraft;

import com.abto.core.GenerationOrder;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.*;

public class TiledNoiseGenerator extends OrderedNoiseGenerator {
    public static final MapCodec<TiledNoiseGenerator> TILED_CODEC=NoiseBasedChunkGenerator.CODEC.xmap(
        generator->new TiledNoiseGenerator(generator.getBiomeSource(),generator.generatorSettings()),generator->generator);
    public TiledNoiseGenerator(BiomeSource biomes,Holder<NoiseGeneratorSettings> settings){super(biomes,settings,GenerationOrder.TILED_V3);}
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return TILED_CODEC;}
}

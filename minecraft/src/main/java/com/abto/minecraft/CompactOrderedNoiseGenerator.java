package com.abto.minecraft;

import com.abto.core.GenerationOrder;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.*;

/** Experimental new-world schedule. Native terrain, structures and configured
 * features remain; their deterministic decoration order has its own saved codec.
 */
public final class CompactOrderedNoiseGenerator extends OrderedNoiseGenerator {
    public static final MapCodec<CompactOrderedNoiseGenerator> COMPACT_CODEC=NoiseBasedChunkGenerator.CODEC.xmap(
        generator->new CompactOrderedNoiseGenerator(generator.getBiomeSource(),generator.generatorSettings()),generator->generator);
    public CompactOrderedNoiseGenerator(BiomeSource biomes,Holder<NoiseGeneratorSettings> settings){super(biomes,settings,GenerationOrder.COMPACT_V2);}
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return COMPACT_CODEC;}
}

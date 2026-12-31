package com.abto.minecraft;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.*;

/** Explicit, versioned new-world opt-in. Vanilla generators and existing saves are unchanged. */
public class OrderedNoiseGenerator extends NoiseBasedChunkGenerator {
    public static final MapCodec<OrderedNoiseGenerator> ORDERED_CODEC=NoiseBasedChunkGenerator.CODEC.xmap(
        generator->new OrderedNoiseGenerator(generator.getBiomeSource(),generator.generatorSettings()),generator->generator);
    private final com.abto.core.GenerationOrder generationOrder;
    public OrderedNoiseGenerator(BiomeSource biomes,Holder<NoiseGeneratorSettings> settings){this(biomes,settings,com.abto.core.GenerationOrder.ROW_MAJOR_V1);}
    protected OrderedNoiseGenerator(BiomeSource biomes,Holder<NoiseGeneratorSettings> settings,com.abto.core.GenerationOrder order){super(biomes,settings);this.generationOrder=order;}
    public final com.abto.core.GenerationOrder generationOrder(){return generationOrder;}
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return ORDERED_CODEC;}
}

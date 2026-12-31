package com.abto.minecraft;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.*;

public class WideNoiseGenerator extends TiledNoiseGenerator {
    public static final MapCodec<WideNoiseGenerator> WIDE_CODEC=NoiseBasedChunkGenerator.CODEC.xmap(
        generator->new WideNoiseGenerator(generator.getBiomeSource(),generator.generatorSettings()),
        generator->generator);
    private final java.util.function.Supplier<NoiseGeneratorSettings> settings;
    public WideNoiseGenerator(BiomeSource biomes,Holder<NoiseGeneratorSettings> settings){
        super(biomes,settings);
        this.settings=com.google.common.base.Suppliers.memoize(()->adapt(settings));
    }
    public NoiseGeneratorSettings terrain(){return settings.get();}
    @SuppressWarnings("deprecation")
    private static NoiseGeneratorSettings adapt(Holder<NoiseGeneratorSettings> original){
        if(!original.is(NoiseGeneratorSettings.OVERWORLD))return original.value();
        var s=original.value();var noise=s.noiseSettings();
        return new NoiseGeneratorSettings(
            NoiseSettings.create(noise.minY(),noise.height(),4,4),s.defaultBlock(),s.defaultFluid(),
            s.noiseRouter(),s.surfaceRule(),s.spawnTarget(),s.seaLevel(),s.disableMobGeneration(),
            s.aquifersEnabled(),s.oreVeinsEnabled(),s.useLegacyRandomSource());
    }
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return WIDE_CODEC;}
}

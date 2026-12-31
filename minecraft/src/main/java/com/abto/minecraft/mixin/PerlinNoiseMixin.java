package com.abto.minecraft.mixin;

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * C2ME 276cf8d Math.floor precision-wrap optimization, adapted to Mojang mappings.
 * Copyright (c) 2021-2026 ishland; MIT, see META-INF/LICENSE-C2ME.txt.
 * Preserve vanilla's saturated long conversion for non-finite/out-of-range inputs.
 */
@Mixin(PerlinNoise.class)
public abstract class PerlinNoiseMixin {
    /** @author ishland, ABTO @reason avoid double/long round trips in normal worldgen coordinates */
    @Overwrite
    public static double wrap(double value) {
        double shifted=value / 3.3554432E7 + 0.5;
        double rounded=shifted>=-0x1.0p63&&shifted<0x1.0p63?Math.floor(shifted):Mth.lfloor(shifted);
        return value-rounded*3.3554432E7;
    }
}

package com.abto.minecraft.mixin;

import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Optional C2ME 276cf8d common-octave loop, adapted to Mojang mappings.
 * Copyright (c) 2021-2026 ishland; MIT, see META-INF/LICENSE-C2ME.txt.
 * Applied only by the explicit experimental startup flag.
 */
@Mixin(PerlinNoise.class)
public abstract class PerlinOctavesMixin {
    @Shadow @Final private ImprovedNoise[] noiseLevels;
    @Shadow @Final private DoubleList amplitudes;
    @Shadow @Final private double lowestFreqInputFactor;
    @Shadow @Final private double lowestFreqValueFactor;
    @Shadow public abstract double getValue(double x,double y,double z,double yScale,double yFudge);

    /** @author ishland, ABTO @reason specialize the native three-coordinate octave loop */
    @Overwrite
    public double getValue(double x,double y,double z) {
        if(!com.abto.minecraft.C2meGeneration.compatible()
            ||((Object)this).getClass()!=PerlinNoise.class||amplitudes.getClass()!=DoubleArrayList.class
            ||amplitudes.size()<noiseLevels.length)return getValue(x,y,z,0.0,0.0);
        // C2ME uses a constructor snapshot. Keep the native live amplitude list:
        // exact DoubleArrayList only, reacquiring its backing array after growth.
        return abto$sampleOctaves(x,y,z,((DoubleArrayList)amplitudes).elements());
    }
    @Unique private double abto$sampleOctaves(double x,double y,double z,double[] weights) {
        double result=0.0,factor=lowestFreqInputFactor,valueFactor=lowestFreqValueFactor;
        for(int i=0;i<noiseLevels.length;i++) {
            ImprovedNoise noise=noiseLevels[i];
            if(noise!=null) {
                // Retain 0*factor, including NaN when an extreme octave overflows.
                double zero=0.0*factor;
                double value=noise.noise(PerlinNoise.wrap(x*factor),PerlinNoise.wrap(y*factor),PerlinNoise.wrap(z*factor),zero,zero);
                result+=weights[i]*value*valueFactor;
            }
            factor*=2.0;valueFactor/=2.0;
        }
        return result;
    }
}

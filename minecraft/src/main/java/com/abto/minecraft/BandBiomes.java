package com.abto.minecraft;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.*;

public final class BandBiomes implements BiomeResolver {
    private final BiomeResolver original;
    private final int[] xs=new int[16],ys=new int[16],zs=new int[16];
    @SuppressWarnings("unchecked")
    private final Holder<Biome>[] values=(Holder<Biome>[])new Holder<?>[16];
    public BandBiomes(BiomeResolver original){this.original=original;}
    @Override public Holder<Biome> getNoiseBiome(int x,int y,int z,Climate.Sampler sampler){
        int i=(x&3)*4+(z&3),band=(y&~3)+2;
        if(values[i]==null||xs[i]!=x||zs[i]!=z||ys[i]!=band){
            values[i]=original.getNoiseBiome(x,band,z,sampler);
            xs[i]=x;ys[i]=band;zs[i]=z;
        }
        return values[i];
    }
}

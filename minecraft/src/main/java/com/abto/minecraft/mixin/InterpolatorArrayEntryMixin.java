package com.abto.minecraft.mixin;

import com.abto.minecraft.density.InterpolatorUpdateAccess;

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Native 26.2 arithmetic in one entry rather than invoker -> private method.
 * Only the guarded native-owner array path calls these entries. The untouched
 * native methods remain the independent parity oracle and fallback.
 */
@Mixin(NoiseChunk.NoiseInterpolator.class)
public abstract class InterpolatorArrayEntryMixin implements InterpolatorUpdateAccess {
    @Shadow private double noise000,noise001,noise100,noise101,noise010,noise011,noise110,noise111;
    @Shadow private double valueXZ00,valueXZ10,valueXZ01,valueXZ11,valueZ0,valueZ1,value;
    @Shadow private double[][] slice0,slice1;
    @Override public final void abto$updateForY(double factor){
        valueXZ00=Mth.lerp(factor,noise000,noise010);
        valueXZ10=Mth.lerp(factor,noise100,noise110);
        valueXZ01=Mth.lerp(factor,noise001,noise011);
        valueXZ11=Mth.lerp(factor,noise101,noise111);
    }
    @Override public final void abto$updateForX(double factor){
        valueZ0=Mth.lerp(factor,valueXZ00,valueXZ10);
        valueZ1=Mth.lerp(factor,valueXZ01,valueXZ11);
    }
    @Override public final void abto$updateForZ(double factor){value=Mth.lerp(factor,valueZ0,valueZ1);}
    @Override public final void abto$swapSlices(){var old=slice0;slice0=slice1;slice1=old;}
}

/*
 * The MIT License (MIT)
 *
 * Copyright (c) 2021-2026 ishland
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */

package com.abto.minecraft.mixin;

import com.abto.minecraft.density.InterpolatorUpdateAccess;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.AbtoConfig;
import com.abto.minecraft.C2meGeneration;
import com.abto.minecraft.density.DensityCompiler;
import java.util.*;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** C2ME 276cf8d MixinChunkNoiseSampler array iteration, adapted to 26.2.
 * Copyright (c) 2021-2026 ishland; MIT, see META-INF/LICENSE-C2ME.txt.
 * Native arithmetic and field order are retained in a single entry. Vanilla appends interpolators
 * during wrapping; rebuild when another native wrapper is registered. Unknown
 * owner/list types retain the original iteration and its observable behavior.
 */
@Mixin(NoiseChunk.class)
public abstract class InterpolatorArrayMixin {
    @Shadow @Final private List<NoiseChunk.NoiseInterpolator> interpolators;
    @Shadow private int inCellX,inCellY,inCellZ;
    @Shadow private int cellStartBlockX,cellStartBlockY,cellStartBlockZ;
    @Shadow private long interpolationCounter;
    @Unique private final boolean abto$useInterpolationArrays=abto$eligible(this);
    @Unique private static boolean abto$eligible(Object owner){
        return Boolean.getBoolean("abto.experimentalInterpolatorArrays")&&AbtoConfig.options().densityCompiler()
            &&RegionExecutor.isGenerationWorker()&&C2meGeneration.compatible()&&owner.getClass()==NoiseChunk.class;
    }
    @Unique private InterpolatorUpdateAccess[] abto$interpolationArray;

    @Unique private InterpolatorUpdateAccess[] abto$interpolators(){
        if(!abto$useInterpolationArrays||interpolators.getClass()!=ArrayList.class)return null;
        var array=abto$interpolationArray;
        if(array==null||array.length!=interpolators.size()){
            var elements=interpolators.toArray();array=new InterpolatorUpdateAccess[elements.length];
            for(int i=0;i<elements.length;i++){
                if(elements[i]==null||elements[i].getClass()!=NoiseChunk.NoiseInterpolator.class
                    ||!(elements[i] instanceof InterpolatorUpdateAccess access)){
                    abto$interpolationArray=null;return null;
                }
                array[i]=access;
            }
            abto$interpolationArray=array;DensityCompiler.recordInterpolatorArrayBinding();
        }
        return array;
    }
    @Inject(method="updateForY",at=@At("HEAD"),cancellable=true,require=1)
    private void abto$updateY(int position,double factor,CallbackInfo ci){
        var array=abto$interpolators();if(array==null)return;
        inCellY=position-cellStartBlockY;
        for(var value:array)value.abto$updateForY(factor);
        ci.cancel();
    }
    @Inject(method="updateForX",at=@At("HEAD"),cancellable=true,require=1)
    private void abto$updateX(int position,double factor,CallbackInfo ci){
        var array=abto$interpolators();if(array==null)return;
        inCellX=position-cellStartBlockX;
        for(var value:array)value.abto$updateForX(factor);
        ci.cancel();
    }
    @Inject(method="updateForZ",at=@At("HEAD"),cancellable=true,require=1)
    private void abto$updateZ(int position,double factor,CallbackInfo ci){
        var array=abto$interpolators();if(array==null)return;
        inCellZ=position-cellStartBlockZ;interpolationCounter++;
        for(var value:array)value.abto$updateForZ(factor);
        ci.cancel();
    }
    @Inject(method="swapSlices",at=@At("HEAD"),cancellable=true,require=1)
    private void abto$swap(CallbackInfo ci){
        var array=abto$interpolators();if(array==null)return;
        for(var value:array)value.abto$swapSlices();
        ci.cancel();
    }
}

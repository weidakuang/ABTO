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

import com.abto.minecraft.density.CompiledInterpolator;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** C2ME-style explicit interpolation entry, with a last-XY partial-result reuse.
 * Preserve native x-then-y-then-z arithmetic, rather than using updateForY's
 * differently ordered interpolation. State belongs to one native interpolator.
 */
@Mixin(NoiseChunk.NoiseInterpolator.class)
public abstract class CompiledInterpolatorMixin implements CompiledInterpolator,com.abto.minecraft.AirCells.UpperBound {
    @Shadow @Final private NoiseChunk this$0;
    @Shadow private double noise000,noise100,noise010,noise110,noise001,noise101,noise011,noise111;
    @Shadow public abstract double compute(DensityFunction.FunctionContext context);
    @Unique private boolean abto$hasRow;
    @Unique private int abto$rowX,abto$rowY;
    @Unique private double abto$row0,abto$row1;

    @Inject(method="selectCellYZ",at=@At("HEAD"),require=1)
    private void abto$invalidateRow(int y,int z,CallbackInfo ci){abto$hasRow=false;abto$liveRow=false;}

    @Override public double abto$computeInterpolated(DensityFunction.FunctionContext context){
        var owner=(InterpolationContextAccess)this$0;
        if(context!=this$0||!owner.abto$fillingCell()||!owner.abto$interpolating())return compute(context);
        int x=owner.abto$inCellX(),y=owner.abto$inCellY();
        if(!abto$hasRow||x!=abto$rowX||y!=abto$rowY){
            double dx=(double)x/owner.abto$cellWidth(),dy=(double)y/owner.abto$cellHeight();
            abto$row0=Mth.lerp2(dx,dy,noise000,noise100,noise010,noise110);
            abto$row1=Mth.lerp2(dx,dy,noise001,noise101,noise011,noise111);
            abto$rowX=x;abto$rowY=y;abto$hasRow=true;
        }
        return Mth.lerp((double)owner.abto$inCellZ()/owner.abto$cellWidth(),abto$row0,abto$row1);
    }
    @Override public boolean abto$canFillInterpolated(DensityFunction.ContextProvider provider){
        return provider==this$0&&this$0.getClass()==NoiseChunk.class&&((InterpolationContextAccess)this$0).abto$fillingCell();
    }

    @Shadow private double value;
    @Unique private boolean abto$liveRow;
    @Unique private int abto$liveX,abto$liveY;
    @Unique private double abto$live0,abto$live1;
    @Redirect(method="compute",at=@At(value="FIELD",target="Lnet/minecraft/world/level/levelgen/NoiseChunk$NoiseInterpolator;value:D"),require=1,allow=1)
    private double abto$material(NoiseChunk.NoiseInterpolator entry){
        if(!((com.abto.minecraft.AirCells)this$0).abto$lazy())return value;
        var context=(InterpolationContextAccess)this$0;
        int x=context.abto$inCellX(),y=context.abto$inCellY();
        if(!abto$liveRow||abto$liveX!=x||abto$liveY!=y){
            double dx=(double)x/context.abto$cellWidth(),dy=(double)y/context.abto$cellHeight();
            abto$live0=Mth.lerp2(dy,dx,noise000,noise010,noise100,noise110);
            abto$live1=Mth.lerp2(dy,dx,noise001,noise011,noise101,noise111);
            abto$liveX=x;abto$liveY=y;abto$liveRow=true;
        }
        return Mth.lerp((double)context.abto$inCellZ()/context.abto$cellWidth(),abto$live0,abto$live1);
    }


    @Override public void abto$corners(double[] output,int offset){
        output[offset]=noise000;output[offset+1]=noise100;output[offset+2]=noise010;output[offset+3]=noise110;
        output[offset+4]=noise001;output[offset+5]=noise101;output[offset+6]=noise011;output[offset+7]=noise111;
    }
    @Override public boolean abto$weakVein(){
        return Math.abs(noise000)<.399999&&Math.abs(noise100)<.399999&&Math.abs(noise010)<.399999
            &&Math.abs(noise110)<.399999&&Math.abs(noise001)<.399999&&Math.abs(noise101)<.399999
            &&Math.abs(noise011)<.399999&&Math.abs(noise111)<.399999;
    }
    @Unique private static boolean abto$negativeCorner(double v){return v>=-1048576.0&&v< -1e-7;}
    @Override public boolean abto$negative(){
        return abto$negativeCorner(noise000)&&abto$negativeCorner(noise100)&&abto$negativeCorner(noise010)
            &&abto$negativeCorner(noise110)&&abto$negativeCorner(noise001)&&abto$negativeCorner(noise101)
            &&abto$negativeCorner(noise011)&&abto$negativeCorner(noise111);
    }

}

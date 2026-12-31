package com.abto.minecraft;

import com.abto.minecraft.mixin.NoiseMapAccess;
import com.abto.minecraft.mixin.RangeChoiceAccess;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

public final class SectionKernel {
    private static final boolean VERIFY=Boolean.getBoolean("abto.auditColumnOrder");
    private static final LongAdder checked=new LongAdder();
    private final AirCells.UpperBound land,switcher,thickness,ridgeX,ridgeZ;
    private final double[] points=new double[40];
    private SectionKernel(AirCells.UpperBound land,AirCells.UpperBound switcher,AirCells.UpperBound thickness,
                          AirCells.UpperBound ridgeX,AirCells.UpperBound ridgeZ){
        this.land=land;this.switcher=switcher;this.thickness=thickness;this.ridgeX=ridgeX;this.ridgeZ=ridgeZ;
    }
    private static DensityFunctions.TwoArgumentSimpleFunction binary(DensityFunction node,String kind){
        return node instanceof DensityFunctions.TwoArgumentSimpleFunction pair&&pair.type().name().equals(kind)?pair:null;
    }
    private static AirCells.UpperBound mapped(DensityFunction node,boolean abs){
        if(node instanceof NoiseMapAccess map&&map.abto$input() instanceof AirCells.UpperBound source
                &&node.equals(abs?map.abto$input().abs():map.abto$input().squeeze()))return source;
        return null;
    }
    public static SectionKernel bind(DensityFunction root){
        var pair=binary(root,"MIN");
        if(pair==null||!(pair.argument2() instanceof RangeChoiceAccess range)
            ||range.abto$minInclusive()!=-1000000.0||range.abto$maxExclusive()!=0.0
            ||!range.abto$whenInRange().equals(DensityFunctions.constant(64))
            ||!(range.abto$input() instanceof AirCells.UpperBound toggle))return null;
        var land=mapped(pair.argument1(),false);
        var sum=binary(range.abto$whenOutOfRange(),"ADD");
        if(land==null||sum==null||!(sum.argument1() instanceof AirCells.UpperBound thickness))return null;
        var mul=binary(sum.argument2(),"MUL");
        if(mul==null||!mul.argument1().equals(DensityFunctions.constant(1.5)))return null;
        var ridge=binary(mul.argument2(),"MAX");
        if(ridge==null)return null;
        var a=mapped(ridge.argument1(),true);var b=mapped(ridge.argument2(),true);
        return a==null||b==null?null:new SectionKernel(land,toggle,thickness,a,b);
    }
    private double edge(int offset,double x,double y){
        return Mth.lerp2(x,y,points[offset],points[offset+1],points[offset+2],points[offset+3]);
    }
    public void fill(double[] values,PieceField field,DensityFunction original,DensityFunction.ContextProvider context){
        land.abto$corners(points,0);switcher.abto$corners(points,8);thickness.abto$corners(points,16);
        ridgeX.abto$corners(points,24);ridgeZ.abto$corners(points,32);
        int index=0;
        for(int y=15;y>=0;y--)for(int x=0;x<16;x++){
            double u=x*.0625,v=y*.0625;
            double a=edge(0,u,v),b=edge(4,u,v),c=edge(8,u,v),d=edge(12,u,v);
            if(field==null&&c>=-1000000&&c<0){
                double last=Mth.lerp(15*.0625,c,d);
                if(last>=-1000000&&last<0){
                    for(int z=0;z<16;z++){
                        double raw=Mth.clamp(Mth.lerp(z*.0625,a,b),-1,1);
                        values[index++]=(raw*.5-raw*raw*raw/24)+0.0;
                    }
                    continue;
                }
            }
            double h=edge(16,u,v),j=edge(20,u,v),p=edge(24,u,v),q=edge(28,u,v),r=edge(32,u,v),s=edge(36,u,v);
            for(int z=0;z<16;z++){
                double t=z*.0625,raw=Mth.clamp(Mth.lerp(t,a,b),-1,1);
                double value=raw*.5-raw*raw*raw/24;
                double toggle=Mth.lerp(t,c,d);
                if(!(toggle>=-1000000&&toggle<0)){
                    double ridges=Math.max(Math.abs(Mth.lerp(t,p,q)),Math.abs(Mth.lerp(t,r,s)));
                    value=Math.min(value,Mth.lerp(t,h,j)+1.5*ridges);
                }
                values[index++]=value+(field==null?0:field.adjustment(x,y,z));
            }
        }
        if(VERIFY){
            double[] expected=new double[values.length];
            original.fillArray(expected,context);
            for(int i=0;i<values.length;i++)
                if(Double.doubleToLongBits(expected[i])!=Double.doubleToLongBits(values[i]))
                    throw new AssertionError("density at "+i+" expected "+expected[i]+" computed "+values[i]);
            checked.add(values.length);
        }
    }
    public static long verifiedSamples(){return checked.sum();}
}

package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import java.lang.management.ManagementFactory;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.*;

/** Compare only bound specialization, using seeded native overworld expressions. */
final class DensityBoundsBenchmark {
    private static volatile double sink;
    static void run(ServerLevel level){
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();bean.setThreadCpuTimeEnabled(true);
        var points=new DensityFunction.FunctionContext[512];
        for(int i=0;i<points.length;i++)points[i]=new DensityFunction.SinglePointContext((i%16)*97-777,(i/16%16)*17-64,(i/256)*389-37);
        var provider=new DensityFunction.ContextProvider(){
            public DensityFunction.FunctionContext forIndex(int i){return points[i];}
            public void fillAllDirectly(double[] out,DensityFunction function){for(int i=0;i<out.length;i++)out[i]=function.compute(points[i]);}
        };
        for(long seed:new long[]{0,42,-1}){
            var state=RandomState.create(level.registryAccess(),NoiseGeneratorSettings.OVERWORLD,seed);
            var candidates=new ArrayList<DensityFunction>();
            state.router().finalDensity().mapAll(new DensityFunction.Visitor(){
                public DensityFunction apply(DensityFunction f){
                    if(f instanceof DensityFunctions.HolderHolder h)return h.function().value();
                    if(f.getClass().getName().equals("net.minecraft.world.level.levelgen.DensityFunctions$Marker"))return ((DensityFunctions.MarkerOrMarked)f).wrapped();
                    if(f instanceof DensityFunctions.TwoArgumentSimpleFunction pair&&(pair.type().name().equals("MIN")||pair.type().name().equals("MAX")))candidates.add(f);
                    return f;
                }
            });
            var variants=new ArrayList<DensityFunction[]>();long limits=0;
            for(var original:candidates){
                long before=DensityCompiler.boundFixedLimits();
                var folded=DensityCompiler.compile(original,false,true);
                long fixed=DensityCompiler.boundFixedLimits()-before;
                if(fixed==0)continue;
                var dynamic=DensityCompiler.compile(original,false,false);
                if(!DensityCompiler.isCompiled(dynamic)||!DensityCompiler.isCompiled(folded))throw new AssertionError("bounds benchmark stayed native");
                var functions=new DensityFunction[]{original,dynamic,folded};
                var expected=new double[points.length];original.fillArray(expected,provider);
                var distinct=new HashSet<Double>();
                for(int mode=0;mode<3;mode++){
                    var actual=new double[points.length];functions[mode].fillArray(actual,provider);
                    for(int i=0;i<points.length;i++){
                        if(Double.doubleToRawLongBits(expected[i])!=Double.doubleToRawLongBits(actual[i])||
                           Double.doubleToRawLongBits(original.compute(points[i]))!=Double.doubleToRawLongBits(functions[mode].compute(points[i])))throw new AssertionError("native bounds benchmark field mismatch");
                        distinct.add(expected[i]);
                    }
                }
                if(distinct.size()<16)continue;
                variants.add(functions);limits+=fixed;if(variants.size()==6)break;
            }
            if(variants.isEmpty())throw new AssertionError("no native overworld expressions with fixed bounds");
            for(boolean bulk:new boolean[]{false,true}){
                long[][] cpu=new long[3][9];var out=new double[points.length];
                for(int round=-24;round<9;round++)for(int turn=0;turn<3;turn++){
                    int mode=Math.floorMod(round+turn,3);long start=bean.getCurrentThreadCpuTime();double sum=0;
                    for(int repeat=0;repeat<8;repeat++)for(var functions:variants){
                        if(bulk){functions[mode].fillArray(out,provider);sum+=out[repeat];}
                        else for(var point:points)sum+=functions[mode].compute(point);
                    }
                    sink=sum;
                    if(round>=0)cpu[mode][round]=(bean.getCurrentThreadCpuTime()-start)/(8*variants.size());
                }
                for(var samples:cpu)Arrays.sort(samples);
                System.out.println("ABTO_DENSITY_BOUNDS_COST seed="+seed+" bulk="+bulk+" expressions="+variants.size()+" fixed_limits="+limits+" points=512 warmups=24 samples=9 native_cpu_ns="+cpu[0][4]+" dynamic_cpu_ns="+cpu[1][4]+" fixed_cpu_ns="+cpu[2][4]);
            }
        }
    }
}

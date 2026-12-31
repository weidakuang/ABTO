package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import java.lang.management.ManagementFactory;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.*;

/** Isolate the added cache boundary compilation from already compiled operands. */
final class Cache2DBenchmark {
    private static volatile double sink;
    private static DensityFunction cache(DensityFunction input)throws Exception{
        var type=Class.forName("net.minecraft.world.level.levelgen.NoiseChunk$Cache2D");
        var ctor=type.getDeclaredConstructor(DensityFunction.class);ctor.setAccessible(true);
        return (DensityFunction)ctor.newInstance(input);
    }
    static void run(ServerLevel level){
        try{
            var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();bean.setThreadCpuTimeEnabled(true);
            for(long seed:new long[]{0,42,-1}){
                var state=RandomState.create(level.registryAccess(),NoiseGeneratorSettings.OVERWORLD,seed);
                var input=state.router().continents().mapAll(new DensityFunction.Visitor(){
                    public DensityFunction apply(DensityFunction f){
                        if(f instanceof DensityFunctions.HolderHolder h)return h.function().value();
                        if(f.getClass().getName().equals("net.minecraft.world.level.levelgen.DensityFunctions$Marker")){
                            DensityFunction[] child={null};f.mapChildren(v->{if(child[0]!=null)throw new AssertionError("cache benchmark marker changed");child[0]=v;return v;});return Objects.requireNonNull(child[0]);
                        }
                        return f;
                    }
                }).abs().square().halfNegative();
                var operand=DensityCompiler.compile(input);if(!DensityCompiler.isCompiled(operand))throw new AssertionError("benchmark operand stayed native");
                for(boolean parent:new boolean[]{false,true})for(int repeatColumn:new int[]{1,8,512}){
                    var points=new DensityFunction.FunctionContext[512];
                    for(int i=0;i<points.length;i++){int column=i/repeatColumn;points[i]=new DensityFunction.SinglePointContext(column%32*137-1700,i%384-64,column/32*139-1200);}
                    var original=cache(input);var opaque=cache(operand);var candidate=cache(operand);
                    if(parent){original=original.abs().square().halfNegative();opaque=DensityCompiler.compile(opaque.abs().square().halfNegative(),false);candidate=candidate.abs().square().halfNegative();}
                    var code=DensityCompiler.compile(candidate,true);if(!DensityCompiler.isCompiled(code))throw new AssertionError("benchmark cache stayed native");
                    var variants=new DensityFunction[]{original,opaque,code};
                    var distinct=new HashSet<Double>();
                    for(var point:points){
                        double expected=variants[0].compute(point);distinct.add(expected);
                        for(int v=1;v<3;v++)if(Double.doubleToRawLongBits(expected)!=Double.doubleToRawLongBits(variants[v].compute(point)))throw new AssertionError("seeded cache sample differs");
                    }
                    if(repeatColumn==1&&distinct.size()<32)throw new AssertionError("cache benchmark noise unbound or constant");
                    long[][] cpu=new long[3][9];
                    for(int round=-32;round<9;round++)for(int turn=0;turn<3;turn++){
                        int variant=Math.floorMod(round+turn,3);long start=bean.getCurrentThreadCpuTime();double sum=0;
                        for(int pass=0;pass<16;pass++)for(var point:points)sum+=variants[variant].compute(point);sink=sum;
                        if(round>=0)cpu[variant][round]=(bean.getCurrentThreadCpuTime()-start)/16;
                    }
                    for(var samples:cpu)Arrays.sort(samples);
                    System.out.println("ABTO_CACHE2D_COST seed="+seed+" samples_per_column="+repeatColumn+" compiled_parent="+parent+" points=512 warmups=32 samples=9 native_cpu_ns="+cpu[0][4]+" opaque_cache_cpu_ns="+cpu[1][4]+" inline_cache_cpu_ns="+cpu[2][4]+" distinct_values="+distinct.size());
                }
            }
        }catch(Exception e){throw new AssertionError("cache benchmark",e);}
    }
}

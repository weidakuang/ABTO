package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import java.lang.management.ManagementFactory;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.*;

/** Seeded native surface-search expression; isolated CPU, not login latency. */
final class FindTopSurfaceBenchmark {
    private static volatile double sink;
    static void run(ServerLevel level){
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();long thread=Thread.currentThread().threadId();
        if(!bean.isCurrentThreadCpuTimeSupported()||!bean.isThreadAllocatedMemorySupported())throw new AssertionError("surface CPU/allocation measurement unavailable");
        if(!bean.isThreadCpuTimeEnabled())bean.setThreadCpuTimeEnabled(true);
        if(!bean.isThreadAllocatedMemoryEnabled())bean.setThreadAllocatedMemoryEnabled(true);
        var points=new DensityFunction.FunctionContext[128];
        for(int i=0;i<points.length;i++)points[i]=new DensityFunction.SinglePointContext((i%16-8)*127,0,(i/16-4)*131);
        for(long seed:new long[]{0,42,-1}){
            var state=RandomState.create(level.registryAccess(),NoiseGeneratorSettings.OVERWORLD,seed);
            var original=state.router().preliminarySurfaceLevel().mapAll(new DensityFunction.Visitor(){
                public DensityFunction apply(DensityFunction f){
                    if(f instanceof DensityFunctions.HolderHolder h)return h.function().value();
                    if(f.getClass().getName().equals("net.minecraft.world.level.levelgen.DensityFunctions$Marker")){
                        DensityFunction[] child={null};f.mapChildren(v->{if(child[0]!=null)throw new AssertionError("surface marker shape changed");child[0]=v;return v;});return Objects.requireNonNull(child[0]);
                    }
                    return f;
                }
            });
            var code=DensityCompiler.compile(original);if(!DensityCompiler.isCompiled(code))throw new AssertionError("real surface expression did not compile");
            var heights=new HashSet<Double>();
            for(var p:points){double a=original.compute(p),b=code.compute(p);if(Double.doubleToLongBits(a)!=Double.doubleToLongBits(b))throw new AssertionError("seeded surface value mismatch");heights.add(a);}
            if(heights.size()<4)throw new AssertionError("surface fixture is constant/unbound");
            var variants=new DensityFunction[]{original,code};long[][] cpu=new long[2][9],allocation=new long[2][9];
            for(int round=-64;round<9;round++)for(int turn=0;turn<2;turn++){
                int variant=(round+turn)&1;long start=bean.getCurrentThreadCpuTime(),bytes=bean.getThreadAllocatedBytes(thread);double result=0;
                for(int repeat=0;repeat<4;repeat++)for(var p:points)result+=variants[variant].compute(p);sink=result;
                if(round>=0){cpu[variant][round]=(bean.getCurrentThreadCpuTime()-start)/4;allocation[variant][round]=(bean.getThreadAllocatedBytes(thread)-bytes)/4;}
            }
            for(int i=0;i<2;i++){Arrays.sort(cpu[i]);Arrays.sort(allocation[i]);}
            System.out.println("ABTO_FIND_TOP_SURFACE_COST seed="+seed+" points=128 warmups=64 samples=9 native_cpu_ns="+cpu[0][4]+" compiled_cpu_ns="+cpu[1][4]+" native_bytes="+allocation[0][4]+" compiled_bytes="+allocation[1][4]+" distinct_heights="+heights.size());
        }
    }
}

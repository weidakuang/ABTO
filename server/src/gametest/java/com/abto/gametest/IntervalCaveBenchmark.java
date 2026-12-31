package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import com.abto.minecraft.mixin.IntervalSelectAccess;
import java.lang.management.ManagementFactory;
import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.*;

/** Native vanilla cave selectors with seeded noise. Isolated CPU cost, not world latency. */
final class IntervalCaveBenchmark {
    private static volatile double sink;
    static void run(ServerLevel level){
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        bean.setThreadCpuTimeEnabled(true);bean.setThreadAllocatedMemoryEnabled(true);
        long thread=Thread.currentThread().threadId();
        var contexts=new DensityFunction.FunctionContext[512];
        for(int i=0;i<contexts.length;i++)contexts[i]=new DensityFunction.SinglePointContext((i%16)*97-777,(i/16%16)*17-64,(i/256)*389-37);
        var provider=new DensityFunction.ContextProvider(){
            public DensityFunction.FunctionContext forIndex(int i){return contexts[i];}
            public void fillAllDirectly(double[] out,DensityFunction f){for(int i=0;i<out.length;i++)out[i]=f.compute(contexts[i]);}
        };
        for(long seed:new long[]{0,1,-1}){
            var state=RandomState.create(level.registryAccess(),NoiseGeneratorSettings.OVERWORLD,seed);
            var inputs=new ArrayList<DensityFunction>();
            for(String id:List.of("overworld/caves/entrances","overworld/caves/spaghetti_2d")){
                var source=level.registryAccess().lookupOrThrow(Registries.DENSITY_FUNCTION).getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION,Identifier.withDefaultNamespace(id))).value();
                source.mapAll(new DensityFunction.Visitor(){
                    public DensityFunction apply(DensityFunction f){
                        if(f instanceof DensityFunctions.HolderHolder h)return h.function().value();
                        if(f.getClass().getName().equals("net.minecraft.world.level.levelgen.DensityFunctions$Marker")){
                            DensityFunction[] child={null};f.mapChildren(v->{if(child[0]!=null)throw new AssertionError("marker shape changed");child[0]=v;return v;});return Objects.requireNonNull(child[0]);
                        }
                        if(f instanceof IntervalSelectAccess)inputs.add(f);
                        return f;
                    }
                    public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder h){return new DensityFunction.NoiseHolder(h.noiseData(),state.getOrCreateNoise(h.noiseData().unwrapKey().orElseThrow()));}
                });
            }
            if(inputs.size()!=3)throw new AssertionError("native cave selector fixture changed: "+inputs.size());
            var nativeFunctions=inputs.toArray(DensityFunction[]::new);var compiled=inputs.stream().map(DensityCompiler::compile).toArray(DensityFunction[]::new);
            var a=new double[contexts.length];var b=new double[contexts.length];
            for(int n=0;n<compiled.length;n++){
                if(!DensityCompiler.isCompiled(compiled[n]))throw new AssertionError("native selector not compiled");
                nativeFunctions[n].fillArray(a,provider);compiled[n].fillArray(b,provider);
                if(Arrays.stream(a).distinct().count()<16)throw new AssertionError("cave benchmark has unbound/constant noise");
                for(int i=0;i<a.length;i++)if(Double.doubleToLongBits(a[i])!=Double.doubleToLongBits(b[i]))throw new AssertionError("native cave field differs");
            }
            var variants=new DensityFunction[][]{nativeFunctions,compiled};long[][] cpu=new long[2][9],allocated=new long[2][9];
            for(int round=-6;round<9;round++)for(int turn=0;turn<2;turn++){
                int mode=(round+turn)&1;long start=bean.getCurrentThreadCpuTime(),bytes=bean.getThreadAllocatedBytes(thread);
                for(int repeat=0;repeat<16;repeat++)for(var f:variants[mode]){f.fillArray(a,provider);sink=a[repeat];}
                if(round>=0){cpu[mode][round]=(bean.getCurrentThreadCpuTime()-start)/48;allocated[mode][round]=(bean.getThreadAllocatedBytes(thread)-bytes)/48;}
            }
            for(int i=0;i<2;i++){Arrays.sort(cpu[i]);Arrays.sort(allocated[i]);}
            System.out.println("ABTO_INTERVAL_CAVE_COST seed="+seed+" selectors=3 points=512 native_cpu_ns="+cpu[0][4]+" compiled_cpu_ns="+cpu[1][4]+" native_bytes="+allocated[0][4]+" compiled_bytes="+allocated[1][4]);
        }
    }
}

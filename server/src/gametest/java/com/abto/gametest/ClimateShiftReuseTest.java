package com.abto.gametest;

import com.abto.minecraft.density.ClimateCompiler;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** Native class instances supply all expected values; no production hash oracle. */
final class ClimateShiftReuseTest {
    private static DensityFunction shift(String axis,DensityFunction.NoiseHolder noise){
        try{
            var type=Class.forName("net.minecraft.world.level.levelgen.DensityFunctions$Shift"+axis);
            var constructor=type.getDeclaredConstructor(DensityFunction.NoiseHolder.class);constructor.setAccessible(true);
            return (DensityFunction)constructor.newInstance(noise);
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static DensityFunction.NoiseHolder noise(long seed){
        var parameters=Holder.direct(new NormalNoise.NoiseParameters(-3,1,.5,.25));
        return new DensityFunction.NoiseHolder(parameters,NormalNoise.create(new XoroshiroRandomSource(seed),parameters.value()));
    }
    private static DensityFunction[] channels(Climate.Sampler s){return new DensityFunction[]{s.temperature(),s.humidity(),s.continentalness(),s.erosion(),s.depth(),s.weirdness()};}
    private static void same(double a,double b){if(Double.doubleToLongBits(a)!=Double.doubleToLongBits(b))throw new AssertionError("shift reuse changed bits");}
    static void run(){
        var first=noise(0);var second=noise(42);var a=shift("A",first);var b=shift("B",first);var a2=shift("A",second);var b2=shift("B",second);
        // Equal but separately constructed nodes still reference the same immutable noise holder.
        var nativeSampler=new Climate.Sampler(a,b,a2,b2,shift("A",first),shift("B",first),List.of());
        long before=ClimateCompiler.boundShifts();var optimized=ClimateCompiler.compile(nativeSampler);
        if(ClimateCompiler.boundShifts()!=before+4)throw new AssertionError("shifts not shared by holder and axis");
        if(optimized.temperature()==optimized.depth()||optimized.humidity()==optimized.weirdness()||optimized.temperature()==optimized.humidity()||optimized.temperature()==optimized.continentalness())throw new AssertionError("distinct native callback identities were merged");
        if(ClimateCompiler.compile(optimized)!=optimized)throw new AssertionError("second compilation rebuilt memo bindings");
        var original=channels(nativeSampler);var actual=channels(optimized);long checks=0;
        int[] coordinates={0,1,-1,1048576,-1048576,Integer.MIN_VALUE,Integer.MAX_VALUE};
        int[] heights={-2048,-64,0,319,2048,Integer.MIN_VALUE,Integer.MAX_VALUE};
        for(int cycle=0;cycle<3;cycle++)for(int x:coordinates)for(int z:coordinates)for(int y:heights)for(int i=0;i<6;i++){
            var point=new DensityFunction.SinglePointContext(x,y,z);same(original[i].compute(point),actual[i].compute(point));checks++;
        }
        for(int i=0;i<6;i++){
            if(actual[i].codec()!=original[i].codec())throw new AssertionError("codec identity changed");same(original[i].minValue(),actual[i].minValue());same(original[i].maxValue(),actual[i].maxValue());
            // Mutating getters must be evaluated with the same count and order as native.
            for(int n=0;n<64;n++){
                var c1=new Mutable(n);var c2=new Mutable(n);same(original[i].compute(c1),actual[i].compute(c2));if(!c1.trace.equals(c2.trace))throw new AssertionError("mutable context getter order changed");checks++;
            }
            bulk(original[i],actual[i]);
            var replacement=noise(-1);DensityFunction.Visitor rebind=new DensityFunction.Visitor(){
                public DensityFunction apply(DensityFunction f){return f;}
                public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder ignored){return replacement;}
            };
            var expected=original[i].mapAll(rebind);var mapped=actual[i].mapAll(rebind);
            for(int n=0;n<64;n++){var p=new DensityFunction.SinglePointContext(n*97,n%31-16,n*103);same(expected.compute(p),mapped.compute(p));checks++;}
        }
        try(var pool=Executors.newFixedThreadPool(8)){
            var barrier=new CyclicBarrier(8);var futures=new ArrayList<Future<?>>();
            for(int t=0;t<8;t++){final int index=t;futures.add(pool.submit(()->{
                barrier.await(5,TimeUnit.SECONDS);
                for(int n=0;n<512;n++)for(int i=0;i<6;i++){
                    var p=new DensityFunction.SinglePointContext((n/4)*73+index*113,n%4-64,(n/4)*79-index*127);
                    same(original[i].compute(p),actual[i].compute(p));
                }return null;
            }));}
            for(var f:futures)f.get(10,TimeUnit.SECONDS);
        }catch(Exception e){throw new AssertionError(e);}
        System.out.println("ABTO_CLIMATE_SHIFT_REUSE_PASS comparisons="+checks+" parallel=24576 holder_axis_isolation=true repeated_xz=true all_heights=true mutable_context=true bulk_provider=true rebind=true");
    }
    private static final class Mutable implements DensityFunction.FunctionContext {
        int cursor;final List<String> trace=new ArrayList<>();Mutable(int start){cursor=start;}
        public int blockX(){trace.add("x");return cursor++*13;}
        public int blockY(){trace.add("y");return cursor++-64;}
        public int blockZ(){trace.add("z");return cursor++*-17;}
    }
    private static final class Provider implements DensityFunction.ContextProvider {
        final DensityFunction expected;final int failure;final List<String> calls=new ArrayList<>();
        Provider(DensityFunction expected,int failure){this.expected=expected;this.failure=failure;}
        public DensityFunction.FunctionContext forIndex(int n){calls.add("point:"+n);if(n==failure)throw new IllegalStateException("injected provider failure");return new Mutable(n);}
        public void fillAllDirectly(double[] out,DensityFunction function){
            if(function!=expected)throw new AssertionError("bulk provider function identity changed");calls.add("fill");
            for(int n=0;n<out.length;n++)out[n]=function.compute(forIndex(n));
        }
    }
    private static void bulk(DensityFunction original,DensityFunction optimized){
        for(int size:new int[]{0,1,17})for(int failure:new int[]{-1,3}){
            double[] a=new double[size],b=new double[size];Arrays.fill(a,Double.NaN);Arrays.fill(b,Double.NaN);
            var p=new Provider(original,failure);var q=new Provider(original,failure);boolean threwA=false,threwB=false;
            try{original.fillArray(a,p);}catch(IllegalStateException expected){threwA=true;}
            try{optimized.fillArray(b,q);}catch(IllegalStateException expected){threwB=true;}
            if(threwA!=threwB||!p.calls.equals(q.calls))throw new AssertionError("bulk exception/order changed");for(int n=0;n<size;n++)same(a[n],b[n]);
        }
    }
}

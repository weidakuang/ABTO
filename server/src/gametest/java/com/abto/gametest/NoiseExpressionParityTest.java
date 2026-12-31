package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.Holder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** Native density objects are the oracle; compare samples and observable evaluation order. */
final class NoiseExpressionParityTest {
    private static final List<String> trace=new ArrayList<>();
    private static final int[] POINTS={0,1,-1,15,16,-16,-17,30000000,-30000000,Integer.MIN_VALUE,Integer.MAX_VALUE,641,-8193};
    private record Context(int x,int y,int z) implements DensityFunction.FunctionContext {
        public int blockX(){trace.add("x");return x;}
        public int blockY(){trace.add("y");return y;}
        public int blockZ(){trace.add("z");return z;}
    }
    private record Shift(int id) implements DensityFunction.SimpleFunction {
        public double compute(DensityFunction.FunctionContext context){trace.add("shift:"+id);return (id+1)*.03125*context.blockY();}
        public double minValue(){return -Double.MAX_VALUE;}public double maxValue(){return Double.MAX_VALUE;}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private static DensityFunction shifted(DensityFunction x,DensityFunction y,DensityFunction z,double xz,double ys,Holder<NormalNoise.NoiseParameters> params){
        try{
            var type=Class.forName("net.minecraft.world.level.levelgen.DensityFunctions$ShiftedNoise");
            var ctor=type.getDeclaredConstructor(DensityFunction.class,DensityFunction.class,DensityFunction.class,double.class,double.class,DensityFunction.NoiseHolder.class);ctor.setAccessible(true);
            return (DensityFunction)ctor.newInstance(x,y,z,xz,ys,new DensityFunction.NoiseHolder(params));
        }catch(ReflectiveOperationException error){throw new AssertionError("native shifted-noise fixture",error);}
    }
    private static DensityFunction bind(DensityFunction original,long seed,boolean modern){
        return original.mapAll(new DensityFunction.Visitor(){
            public DensityFunction apply(DensityFunction function){return function;}
            public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder noise){
                var random=modern?new XoroshiroRandomSource(seed):new LegacyRandomSource(seed);
                return new DensityFunction.NoiseHolder(noise.noiseData(),NormalNoise.create(random,noise.noiseData().value()));
            }
        });
    }
    private static void equal(double expected,double actual){if(Double.doubleToLongBits(expected)!=Double.doubleToLongBits(actual))throw new AssertionError("compiled noise expression differs "+Double.toHexString(expected)+" / "+Double.toHexString(actual));}
    static void run(){
        long before=DensityCompiler.boundNoiseNodes(),checks=0;
        var parameters=Holder.direct(new NormalNoise.NoiseParameters(-3,1.0,.5,.25));
        var shapes=new ArrayList<DensityFunction>();
        for(double scale:new double[]{0.0,-0.0,.25,1.0,-.3,1e8,Double.POSITIVE_INFINITY,Double.NaN}){
            shapes.add(DensityFunctions.noise(parameters,scale,scale*.125));
            shapes.add(shifted(new Shift(0),new Shift(1),new Shift(2),scale,.25,parameters));
        }
        shapes.add(DensityFunctions.shift(parameters));shapes.add(DensityFunctions.shiftA(parameters));shapes.add(DensityFunctions.shiftB(parameters));
        shapes.add(shifted(DensityFunctions.shiftA(parameters).abs(),DensityFunctions.yClampedGradient(-64,320,-.5,.5),DensityFunctions.shiftB(parameters).square(),.5,-.0,parameters));
        shapes.add(DensityFunctions.yClampedGradient(-64,320,-.8,.7));
        shapes.add(DensityFunctions.yClampedGradient(0,0,-0.0,1));
        var provider=new DensityFunction.ContextProvider(){
            public DensityFunction.FunctionContext forIndex(int i){trace.add("context:"+i);return context(i);}
            public void fillAllDirectly(double[] out,DensityFunction f){trace.add("native-bulk");for(int i=0;i<out.length;i++)out[i]=f.compute(forIndex(i));}
        };
        for(boolean modern:new boolean[]{false,true})for(long seed:new long[]{0,1,-1,Long.MIN_VALUE,Long.MAX_VALUE})for(var shape:shapes){
            var original=bind(shape,seed,modern).abs().square().halfNegative();var compiled=DensityCompiler.compile(original);
            if(!DensityCompiler.isCompiled(compiled))throw new AssertionError("noise expression not compiled");
            for(int i=0;i<169;i++){
                var context=context(i);trace.clear();double expected=original.compute(context);var order=List.copyOf(trace);
                trace.clear();equal(expected,compiled.compute(context));if(!trace.equals(order))throw new AssertionError("noise scalar coordinate/shift order changed");checks++;
            }
            for(int size:new int[]{0,1,7,129}){
                double[] expected=new double[size],actual=new double[size];trace.clear();original.fillArray(expected,provider);var order=List.copyOf(trace);
                trace.clear();compiled.fillArray(actual,provider);for(int i=0;i<size;i++){equal(expected[i],actual[i]);checks++;}
                if(!trace.equals(order))throw new AssertionError("noise bulk dispatch/order changed");
            }
        }
        if(DensityCompiler.boundNoiseNodes()<=before)throw new AssertionError("noise stayed opaque");
        // Unbound holders must retain vanilla's +0 return while still evaluating all coordinates.
        var unbound=DensityFunctions.noise(parameters,-0.0,Double.NaN).abs().square().halfNegative();
        var transformed=DensityCompiler.compile(unbound);
        for(int i=0;i<13;i++)equal(unbound.compute(context(i)),transformed.compute(context(i)));
        parallel(parameters);trace.clear();
        System.out.println("ABTO_NOISE_EXPRESSION_PASS comparisons="+checks+" shapes="+shapes.size()+" seeds=5 rngs=2 bitwise=true scalar_bulk_order=true parallel_bindings=true");
    }
    private static DensityFunction.FunctionContext context(int i){return new Context(POINTS[i%POINTS.length],POINTS[(i/POINTS.length)%POINTS.length],POINTS[(i*7)%POINTS.length]);}
    private static void parallel(Holder<NormalNoise.NoiseParameters> parameters){
        try(var workers=Executors.newFixedThreadPool(4)){
            var jobs=new ArrayList<Future<?>>();
            for(int seed=0;seed<16;seed++){
                final int worldSeed=seed;
                jobs.add(workers.submit(()->{
                    var original=bind(DensityFunctions.shiftedNoise2d(DensityFunctions.shiftA(parameters),DensityFunctions.shiftB(parameters),.25,parameters),worldSeed,true).abs().square().halfNegative();
                    var compiled=DensityCompiler.compile(original);
                    for(int i=-1024;i<1024;i++){
                        var c=new DensityFunction.SinglePointContext(i*2731,i%384-64,-i*3779);equal(original.compute(c),compiled.compute(c));
                    }
                }));
            }
            for(var job:jobs)try{job.get(30,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("noise world bindings crossed",e);}
        }
    }
}

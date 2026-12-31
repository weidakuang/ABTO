package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import java.util.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.*;

/** Original vanilla expressions are the oracle; production bytecode never calculates expected values. */
public final class DensityParityTest {
    private static final double[] EDGES={0.0,-0.0,1,-1,Math.nextUp(0.0),Math.nextDown(0.0),Double.MAX_VALUE,-Double.MAX_VALUE,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NaN,.37,-.8,24.125};
    private static final List<String> trace=new ArrayList<>();
    private record Leaf(int offset) implements DensityFunction.SimpleFunction {
        @Override public double compute(DensityFunction.FunctionContext c){trace.add("leaf"+offset+":"+c.blockX());return EDGES[Math.floorMod(c.blockX()+offset,EDGES.length)];}
        @Override public double minValue(){return Double.NEGATIVE_INFINITY;}
        @Override public double maxValue(){return Double.POSITIVE_INFINITY;}
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private static DensityFunction tree(SplittableRandom random,int depth){
        if(depth==0)return new Leaf(random.nextInt(3));
        DensityFunction a=tree(random,depth-1);
        return switch(random.nextInt(16)){
            case 0->DensityFunctions.add(a,tree(random,depth-1));
            case 1->DensityFunctions.mul(a,tree(random,depth-1));
            case 2->DensityFunctions.min(a,tree(random,depth-1));
            case 3->DensityFunctions.max(a,tree(random,depth-1));
            case 4->DensityFunctions.add(a,DensityFunctions.constant(-.37));
            case 5->DensityFunctions.mul(a,DensityFunctions.constant(random.nextBoolean()?-0.0:.7));
            case 6->a.abs();case 7->a.square();case 8->a.cube();case 9->a.halfNegative();case 10->a.quarterNegative();case 11->a.invert();case 12->a.squeeze();case 13->a.clamp(-.8,.4);
            case 14->DensityFunctions.rangeChoice(a,-.8,.4,tree(random,depth-1),tree(random,depth-1));
            default->DensityFunctions.rangeChoice(a,-0.0,1,a,tree(random,depth-1));
        };
    }
    private static final DensityFunction.ContextProvider PROVIDER=new DensityFunction.ContextProvider(){
        @Override public DensityFunction.FunctionContext forIndex(int i){trace.add("context:"+i);return new DensityFunction.SinglePointContext(i,0,0);}
        @Override public void fillAllDirectly(double[] out,DensityFunction function){for(int i=0;i<out.length;i++)out[i]=function.compute(forIndex(i));}
    };
    private static void equal(double expected,double actual){if(Double.doubleToLongBits(expected)!=Double.doubleToLongBits(actual))throw new AssertionError("density bits differ: "+Double.toHexString(expected)+" / "+Double.toHexString(actual));}
    public static void run(GameTestHelper test){
        var random=new SplittableRandom(42);long comparisons=0;int optimized=0;
        for(int n=0;n<128;n++){
            var original=tree(random,5);var transformed=DensityCompiler.compile(original);if(DensityCompiler.isCompiled(transformed))optimized++;
            for(int i=0;i<EDGES.length*3;i++){
                var context=new DensityFunction.SinglePointContext(i,0,0);trace.clear();double expected=original.compute(context);var order=List.copyOf(trace);trace.clear();double actual=transformed.compute(context);
                equal(expected,actual);if(!trace.equals(order))throw new AssertionError("scalar evaluation order changed tree="+n+" point="+i+" expected="+order+" actual="+trace);comparisons++;
            }
            for(int size:new int[]{0,1,7,64,257}){
                double[] expected=new double[size],actual=new double[size];trace.clear();original.fillArray(expected,PROVIDER);var order=List.copyOf(trace);trace.clear();transformed.fillArray(actual,PROVIDER);
                for(int i=0;i<size;i++){equal(expected[i],actual[i]);comparisons++;}
                if(!trace.equals(order))throw new AssertionError("bulk evaluation order changed tree="+n+" size="+size);
                if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("scratch leaked after bulk");
            }
        }
        if(optimized!=128)throw new AssertionError("parity did not exercise all generated expressions: "+optimized);
        rangeEdges();
        BulkUnaryParityTest.run();
        DensityBoundsTest.run();
        SplineParityTest.run();
        NoiseExpressionParityTest.run();
        NoiseLeafCompilerTest.run(test.getLevel());
        IntervalSelectParityTest.run();
        FindTopSurfaceParityTest.run();
        FindTopSurfaceBenchmark.run(test.getLevel());
        ClimateCompilerTest.run(test.getLevel());
        InterpolatorCompilerTest.run(test.getLevel());
        InterpolatorArrayTest.run(test.getLevel());
        Cache2DCompilerTest.run();
        CacheOnceCompilerTest.run(test.getLevel());
        Cache2DBenchmark.run(test.getLevel());
        IntervalCaveBenchmark.run(test.getLevel());
        DensityBoundsBenchmark.run(test.getLevel());
        var bad=new DensityFunction.SimpleFunction(){
            @Override public double compute(DensityFunction.FunctionContext c){if(c.blockX()==3)throw new IllegalArgumentException("injected density failure");return .5;}
            @Override public double minValue(){return -1;}
            @Override public double maxValue(){return 1;}
            @Override public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
        };
        var failure=DensityCompiler.compile(DensityFunctions.add(new Leaf(0).abs().square(),bad));
        if(!DensityCompiler.isCompiled(failure))throw new AssertionError("exception test not compiled");
        for(int i=0;i<16;i++){
            try{failure.fillArray(new double[8],PROVIDER);throw new AssertionError("exception swallowed");}catch(IllegalArgumentException expected){}
            if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("scratch leaked after exception");
        }
        // Identical code templates must never retain the first world's leaf objects.
        long templatesBefore=DensityCompiler.compiledTemplates();
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(4)){
            var jobs=new ArrayList<java.util.concurrent.Future<?>>();
            for(int salt=0;salt<16;salt++){
                final int offset=salt;
                jobs.add(pool.submit(()->{
                    var leaf=new DensityFunction.SimpleFunction(){
                        @Override public double compute(DensityFunction.FunctionContext c){return (c.blockX()-31)*.013+offset*.017;}
                        @Override public double minValue(){return -100;}
                        @Override public double maxValue(){return 100;}
                        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
                    };
                    var original=DensityFunctions.add(leaf.abs().square(),DensityFunctions.mul(leaf.squeeze(),DensityFunctions.constant(.375)));
                    var code=DensityCompiler.compile(original);if(!DensityCompiler.isCompiled(code))throw new AssertionError("binding test not compiled");
                    var provider=new DensityFunction.ContextProvider(){
                        @Override public DensityFunction.FunctionContext forIndex(int i){return new DensityFunction.SinglePointContext(i,0,0);}
                        @Override public void fillAllDirectly(double[] out,DensityFunction f){for(int i=0;i<out.length;i++)out[i]=f.compute(forIndex(i));}
                    };
                    for(int repeat=0;repeat<8;repeat++){
                        double[] expected=new double[64],actual=new double[64];original.fillArray(expected,provider);code.fillArray(actual,provider);
                        for(int i=0;i<64;i++){equal(expected[i],actual[i]);equal(original.compute(provider.forIndex(i)),code.compute(provider.forIndex(i)));}
                    }
                    if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("parallel scratch leaked");
                }));
            }
            for(var job:jobs)try{job.get(30,java.util.concurrent.TimeUnit.SECONDS);}catch(Exception error){throw new RuntimeException("parallel template bindings",error);}
        }
        if(DensityCompiler.compiledTemplates()!=templatesBefore+1)throw new AssertionError("identical shapes did not share one template");
        trace.clear();
        System.out.println("ABTO_DENSITY_PARITY_PASS comparisons="+comparisons+" compiled_expressions="+optimized+" bitwise=true scalar_bulk_order=true exception_cleanup=true templates="+DensityCompiler.compiledTemplates());test.succeed();
    }
    private static void rangeEdges(){
        long before=DensityCompiler.boundRangeNodes();long checks=0;
        for(double[] bounds:new double[][]{{-.8,.4},{-0.0,0.0},{Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY},{Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY},{Double.NaN,1},{0,Double.NaN}}){
            var input=new Leaf(0);
            // Same input is deliberately re-evaluated by both branches. Eliminating
            // that call is invalid for native interpolator/cache context behavior.
            var original=DensityFunctions.rangeChoice(input,bounds[0],bounds[1],input,input).abs().square();
            var code=DensityCompiler.compile(original);if(!DensityCompiler.isCompiled(code))throw new AssertionError("range edges not compiled");
            for(int i=0;i<EDGES.length;i++){
                var context=new DensityFunction.SinglePointContext(i,0,0);trace.clear();double expected=original.compute(context);var order=List.copyOf(trace);
                trace.clear();equal(expected,code.compute(context));if(!trace.equals(order))throw new AssertionError("range scalar calls changed");checks++;
            }
            for(int size:new int[]{0,1,14,43}){
                double[] expected=new double[size],actual=new double[size];trace.clear();original.fillArray(expected,PROVIDER);var order=List.copyOf(trace);
                trace.clear();code.fillArray(actual,PROVIDER);for(int i=0;i<size;i++){equal(expected[i],actual[i]);checks++;}
                if(!trace.equals(order))throw new AssertionError("range bulk calls changed");
            }
        }
        if(DensityCompiler.boundRangeNodes()<before+6)throw new AssertionError("ranges remained opaque native leaves");
        System.out.println("ABTO_DENSITY_RANGE_PASS comparisons="+checks+" nan_and_boundaries=true scalar_bulk_order=true input_revisited=true");
    }
}

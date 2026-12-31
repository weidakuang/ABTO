package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.*;

/** The original native selector and its linear comparisons are the test oracle. */
final class IntervalSelectParityTest {
    private static final List<String> trace=new ArrayList<>();
    private static double[] values;
    private record Leaf(int id) implements DensityFunction.SimpleFunction {
        public double compute(DensityFunction.FunctionContext c){trace.add("leaf:"+id+":"+c.blockX());return id==0?values[Math.floorMod(c.blockX(),values.length)]:id+.03125*c.blockX();}
        public double minValue(){return Double.NEGATIVE_INFINITY;}public double maxValue(){return Double.POSITIVE_INFINITY;}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private static final DensityFunction.ContextProvider PROVIDER=new DensityFunction.ContextProvider(){
        public DensityFunction.FunctionContext forIndex(int i){trace.add("context:"+i);return new DensityFunction.SinglePointContext(i,0,0);}
        public void fillAllDirectly(double[] out,DensityFunction f){trace.add("bulk");for(int i=0;i<out.length;i++)out[i]=f.compute(forIndex(i));}
    };
    private static void equal(double a,double b){if(Double.doubleToLongBits(a)!=Double.doubleToLongBits(b))throw new AssertionError("interval bits: "+a+" / "+b);}
    static void run(){
        long before=DensityCompiler.boundIntervalNodes(),checks=0;
        var cases=new ArrayList<double[]>();
        cases.add(new double[]{-.5,0,.5});cases.add(new double[]{-0.0,+0.0,+0.0,Double.MIN_VALUE});
        cases.add(new double[]{Double.NEGATIVE_INFINITY,-1,1,Double.POSITIVE_INFINITY,Double.NaN});
        cases.add(new double[]{Double.NaN});cases.add(new double[]{1,1,1,1});
        double[] many=new double[64];for(int i=0;i<many.length;i++)many[i]=(i-32)*.125;cases.add(many);
        int compiledCases=0;
        for(double[] thresholds:cases){
            var points=new ArrayList<Double>(List.of(-0.0,+0.0,Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY,Double.NaN,Double.MAX_VALUE,-Double.MAX_VALUE));
            for(double t:thresholds){points.add(Math.nextDown(t));points.add(t);points.add(Math.nextUp(t));}
            values=points.stream().mapToDouble(Double::doubleValue).toArray();
            var input=new Leaf(0);var branches=new ArrayList<DensityFunction>();
            for(int i=0;i<=thresholds.length;i++)branches.add(i%3==0?input:DensityFunctions.add(new Leaf(i+1).abs(),DensityFunctions.constant(.125)));
            for(boolean nested:new boolean[]{false,true}){
                DensityFunction original=DensityFunctions.intervalSelect(input,new DoubleArrayList(thresholds),List.copyOf(branches));
                if(nested)original=DensityFunctions.intervalSelect(original,new DoubleArrayList(new double[]{.1,.4}),List.of(input,original,new Leaf(99)));
                original=original.abs().square();var code=DensityCompiler.compile(original);
                if(!DensityCompiler.isCompiled(code))throw new AssertionError("interval fixture not compiled");compiledCases++;
                for(int i=0;i<values.length;i++){
                    var context=new DensityFunction.SinglePointContext(i,0,0);trace.clear();double expected=original.compute(context);var order=List.copyOf(trace);
                    trace.clear();equal(expected,code.compute(context));if(!trace.equals(order))throw new AssertionError("interval scalar evaluation order");checks++;
                }
                for(int size:new int[]{0,1,7,values.length,257}){
                    var a=new double[size];var b=new double[size];trace.clear();original.fillArray(a,PROVIDER);var order=List.copyOf(trace);
                    trace.clear();code.fillArray(b,PROVIDER);for(int i=0;i<size;i++){equal(a[i],b[i]);checks++;}
                    if(!trace.equals(order))throw new AssertionError("interval bulk evaluation order");
                    if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("interval scratch retained");
                }
            }
        }
        // Directly constructed invalid or oversized tables retain native behavior.
        for(double[] thresholds:new double[][]{new double[]{2,-1,0},new double[65],new double[0]}){
            var branches=new ArrayList<DensityFunction>();for(int i=0;i<=thresholds.length;i++)branches.add(new Leaf(i+1));
            var original=DensityFunctions.intervalSelect(new Leaf(0),new DoubleArrayList(thresholds),List.copyOf(branches));
            if(DensityCompiler.compile(original)!=original)throw new AssertionError("invalid/oversized interval should remain native");
        }
        if(DensityCompiler.boundIntervalNodes()<before+compiledCases)throw new AssertionError("intervals stayed opaque");
        failure();parallel();trace.clear();values=null;
        System.out.println("ABTO_INTERVAL_SELECT_PASS comparisons="+checks+" shapes="+compiledCases+" native_order=true boundaries=true fallback=true parallel_bindings=true");
    }
    private static void failure(){
        values=new double[]{-1,0,1,.1,-.1};
        var bad=new DensityFunction.SimpleFunction(){
            public double compute(DensityFunction.FunctionContext c){trace.add("bad:"+c.blockX());if(c.blockX()==3)throw new IllegalArgumentException("interval fixture failure");return .25;}
            public double minValue(){return -1;}public double maxValue(){return 1;}
            public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
        };
        var original=DensityFunctions.intervalSelect(new Leaf(0),new DoubleArrayList(new double[]{-.5,.5}),List.of(new Leaf(1),bad,new Leaf(2))).abs().square();
        var code=DensityCompiler.compile(original);double[][] outputs={new double[9],new double[9]};List<String> expected=null;
        for(int i=0;i<2;i++){
            trace.clear();try{(i==0?original:code).fillArray(outputs[i],PROVIDER);throw new AssertionError("interval exception swallowed");}catch(IllegalArgumentException required){}
            if(i==0)expected=List.copyOf(trace);else if(!trace.equals(expected))throw new AssertionError("interval exception call order");
            if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("scratch retained on interval failure");
        }
        for(int i=0;i<outputs[0].length;i++)equal(outputs[0][i],outputs[1][i]);
    }
    private static void parallel(){
        try(var pool=Executors.newFixedThreadPool(4)){
            var futures=new ArrayList<Future<?>>();
            for(int seed=0;seed<16;seed++){
                final int salt=seed;
                futures.add(pool.submit(()->{
                    var leaf=new DensityFunction.SimpleFunction(){
                        public double compute(DensityFunction.FunctionContext c){return Math.sin((c.blockX()+salt)*.25);}
                        public double minValue(){return -1;}public double maxValue(){return 1;}
                        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
                    };
                    var original=DensityFunctions.intervalSelect(leaf,new DoubleArrayList(new double[]{-.25,0,.125,.25}),List.of(leaf,leaf.abs(),leaf.square(),leaf.cube(),leaf.squeeze())).abs().square();
                    var code=DensityCompiler.compile(original);
                    for(int x=-512;x<512;x++){var c=new DensityFunction.SinglePointContext(x,0,0);equal(original.compute(c),code.compute(c));}
                }));
            }
            for(var f:futures)try{f.get(30,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("interval parallel",e);}
        }
    }
}

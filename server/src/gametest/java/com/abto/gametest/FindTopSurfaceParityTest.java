package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.*;

/** Original 26.2 search, including observable boundary/context/exception order. */
final class FindTopSurfaceParityTest {
    private static final class Trace {
        final List<String> calls=new ArrayList<>();final List<DensityFunction.FunctionContext> samples=new ArrayList<>();
        final double upper;final int stop;boolean fail;
        Trace(double upper,int stop){this.upper=upper;this.stop=stop;}
        void reset(){calls.clear();samples.clear();}
    }
    private record Leaf(Trace trace,boolean upper) implements DensityFunction.SimpleFunction {
        public double compute(DensityFunction.FunctionContext c){
            trace.calls.add((upper?"upper:":"density:")+c.blockX()+":"+c.blockY()+":"+c.blockZ()+":"+c.getClass().getName());
            if(upper)return trace.upper;
            if(!(c instanceof DensityFunction.SinglePointContext))throw new AssertionError("surface sample is not an immutable native point");
            trace.samples.add(c);
            if(trace.fail&&c.blockY()==trace.stop)throw new IllegalArgumentException("surface lower-bound failure");
            return c.blockY()<=trace.stop?1:0;
        }
        public double minValue(){return Double.NEGATIVE_INFINITY;}public double maxValue(){return Double.POSITIVE_INFINITY;}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private static DensityFunction.FunctionContext context(Trace t,int x){return new DensityFunction.FunctionContext(){
        public int blockX(){t.calls.add("getX");return x;}public int blockY(){t.calls.add("getY");return 13;}
        public int blockZ(){t.calls.add("getZ");return -x;}
    };}
    private static DensityFunction.ContextProvider provider(Trace t){return new DensityFunction.ContextProvider(){
        public DensityFunction.FunctionContext forIndex(int i){t.calls.add("index:"+i);return context(t,i);}
        public void fillAllDirectly(double[] out,DensityFunction f){
            t.calls.add("direct:"+f.getClass().getName());
            for(int i=out.length-1;i>=0;i--)out[i]=f.compute(forIndex(i));
        }
    };}
    private static void equal(double a,double b){if(Double.doubleToLongBits(a)!=Double.doubleToLongBits(b))throw new AssertionError("surface value differs: "+a+" / "+b);}
    static void run(){
        long before=DensityCompiler.boundSurfaceNodes(),checks=0;int shapes=0;
        for(int step:new int[]{1,4,16,63})for(int lower:new int[]{-64,0,64})for(double upper:new double[]{-80,-.5,0,17,64,80.75}){
            var t=new Trace(upper,lower+3);
            var search=DensityFunctions.findTopSurface(DensityFunctions.add(new Leaf(t,false),DensityFunctions.constant(0)),new Leaf(t,true),lower,step);
            for(int form=0;form<3;form++){
                DensityFunction original=switch(form){case 0->search;case 1->DensityFunctions.add(search,search.abs());default->DensityFunctions.rangeChoice(DensityFunctions.constant(0),-1,1,search,DensityFunctions.zero());};
                var code=DensityCompiler.compile(original);if(!DensityCompiler.isCompiled(code))throw new AssertionError("surface fixture not compiled");shapes++;
                t.reset();double value=original.compute(context(t,7));var trace=List.copyOf(t.calls);var samples=List.copyOf(t.samples);
                t.reset();equal(value,code.compute(context(t,7)));if(!trace.equals(t.calls))throw new AssertionError("surface scalar order differs");checks++;
                // Search creates a fresh immutable point on each iteration. A
                // density leaf retaining earlier contexts must not see mutations.
                if(form==0){
                    var identities=Collections.newSetFromMap(new IdentityHashMap<DensityFunction.FunctionContext,Boolean>());identities.addAll(t.samples);
                    if(identities.size()!=t.samples.size())throw new AssertionError("surface context reused");
                    if(!samples.equals(t.samples))throw new AssertionError("retained surface contexts changed");
                }
                for(int size:new int[]{0,1,9}){
                    var a=new double[size];var b=new double[size];t.reset();original.fillArray(a,provider(t));trace=List.copyOf(t.calls);
                    t.reset();code.fillArray(b,provider(t));if(!trace.equals(t.calls))throw new AssertionError("surface provider order differs");
                    for(int i=0;i<size;i++){equal(a[i],b[i]);checks++;}
                    if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("surface scratch retained");
                }
            }
        }
        // Nonfinite upper bounds and Java integer multiplication overflow must
        // retain native behavior. Positive density terminates any nonempty scan.
        for(double upper:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.MAX_VALUE,-Double.MAX_VALUE})for(int step:new int[]{1,16,Integer.MAX_VALUE}){
            var original=DensityFunctions.findTopSurface(DensityFunctions.constant(1),DensityFunctions.constant(upper),-64,step);
            var code=DensityCompiler.compile(original);equal(original.compute(new DensityFunction.SinglePointContext(0,0,0)),code.compute(new DensityFunction.SinglePointContext(0,0,0)));checks++;
        }
        // Nested searches must use the correct enclosing/local coordinates.
        for(double density:new double[]{Double.NaN,-0.0,+0.0,Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY,Double.MIN_VALUE}){
            var original=DensityFunctions.findTopSurface(DensityFunctions.constant(density),DensityFunctions.constant(16),0,4);
            var c=new DensityFunction.SinglePointContext(0,0,0);equal(original.compute(c),DensityCompiler.compile(original).compute(c));checks++;
        }
        var inner=DensityFunctions.findTopSurface(DensityFunctions.yClampedGradient(-32,32,1,-1),DensityFunctions.constant(48),-32,4);
        var nested=DensityFunctions.findTopSurface(DensityFunctions.add(inner,DensityFunctions.constant(1)),DensityFunctions.constant(80),-64,4);
        equal(nested.compute(new DensityFunction.SinglePointContext(-7,12,9)),DensityCompiler.compile(nested).compute(new DensityFunction.SinglePointContext(-7,12,9)));checks++;
        for(int invalid:new int[]{0,-1}){
            var nativeOnly=DensityFunctions.findTopSurface(DensityFunctions.constant(1),DensityFunctions.constant(8),0,invalid);
            if(DensityCompiler.compile(nativeOnly)!=nativeOnly)throw new AssertionError("invalid step must remain native");
        }
        failure();parallel();if(DensityCompiler.boundSurfaceNodes()<=before)throw new AssertionError("surface stayed opaque");
        System.out.println("ABTO_FIND_TOP_SURFACE_PASS comparisons="+checks+" shapes="+shapes+" scalar_and_provider_order=true inclusive_lower=true fresh_contexts=true nonfinite_and_overflow=true nested=true exception_cleanup=true parallel_bindings=true");
    }
    private static void failure(){
        var t=new Trace(16,0);t.fail=true;
        var original=DensityFunctions.findTopSurface(new Leaf(t,false),new Leaf(t,true),0,4);
        var code=DensityCompiler.compile(original);List<String> expected=null;
        for(int i=0;i<2;i++){
            t.reset();try{(i==0?original:code).compute(context(t,1));throw new AssertionError("lower-bound exception skipped");}catch(IllegalArgumentException required){}
            if(i==0)expected=List.copyOf(t.calls);else if(!expected.equals(t.calls))throw new AssertionError("surface exception order");
        }
        original=DensityFunctions.add(DensityFunctions.constant(2),original);code=DensityCompiler.compile(original);
        double[][] out={new double[7],new double[7]};
        for(int i=0;i<2;i++){
            t.reset();try{(i==0?original:code).fillArray(out[i],provider(t));throw new AssertionError("bulk exception skipped");}catch(IllegalArgumentException required){}
            if(i==0)expected=List.copyOf(t.calls);else if(!expected.equals(t.calls))throw new AssertionError("bulk exception order");
            if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("surface failure retained scratch");
        }
        for(int i=0;i<out[0].length;i++)equal(out[0][i],out[1][i]);
    }
    private static void parallel(){
        try(var workers=Executors.newFixedThreadPool(4)){
            var jobs=new ArrayList<Future<?>>();
            for(int n=0;n<16;n++){final int salt=n;jobs.add(workers.submit(()->{
                var input=new DensityFunction.SimpleFunction(){
                    public double compute(DensityFunction.FunctionContext c){return Math.sin((c.blockX()+salt)*.25)-c.blockY()/32.0;}
                    public double minValue(){return -32;}public double maxValue(){return 32;}
                    public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
                };
                var original=DensityFunctions.findTopSurface(input,DensityFunctions.constant(64),-64,4);var code=DensityCompiler.compile(original);
                for(int x=-128;x<128;x++){var c=new DensityFunction.SinglePointContext(x,0,-x);equal(original.compute(c),code.compute(c));}
            }));}
            for(var job:jobs)try{job.get(30,TimeUnit.SECONDS);}catch(Exception error){throw new AssertionError("surface parallel bindings",error);}
        }
    }
}

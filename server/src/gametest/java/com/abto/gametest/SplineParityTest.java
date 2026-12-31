package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import com.abto.minecraft.density.SplineCompiler;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.*;

/** Uses untouched vanilla CubicSpline evaluation, including call traces and mutable bulk contexts. */
final class SplineParityTest {
    private static final List<String> trace=new ArrayList<>();
    private static final float[] POINTS=points();
    private static volatile double sink;
    private static float[] points(){
        var points=new ArrayList<Float>(List.of(Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY,Float.NaN,-0.0f,0.0f,Float.MIN_VALUE,-Float.MIN_VALUE,Float.MAX_VALUE,-Float.MAX_VALUE));
        for(int n=-32;n<=32;n++){float f=n*.25f;points.add(Math.nextDown(f));points.add(f);points.add(Math.nextUp(f));}
        float[] result=new float[points.size()];for(int i=0;i<result.length;i++)result[i]=points.get(i);return result;
    }
    private record Coordinate(int offset) implements DensityFunction.SimpleFunction {
        public double compute(DensityFunction.FunctionContext context){trace.add("coordinate:"+offset+":"+context.blockX());return POINTS[Math.floorMod(context.blockX()+offset,POINTS.length)];}
        public double minValue(){return -Double.MAX_VALUE;}
        public double maxValue(){return Double.MAX_VALUE;}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private static CubicSpline<DensityFunctions.Spline.Coordinate> tree(SplittableRandom random,int depth){
        if(depth==0)return new CubicSpline.Constant<>((float)(random.nextInt(-32,33)*.125));
        int n=random.nextInt(1,6);float[] locations=new float[n],derivatives=new float[n];
        var values=new ArrayList<CubicSpline<DensityFunctions.Spline.Coordinate>>();float cursor=-4;
        for(int i=0;i<n;i++){
            cursor+=random.nextInt(1,5)*.25f;locations[i]=cursor;
            derivatives[i]=switch(random.nextInt(5)){case 0->-0.0f;case 1->0.0f;default->random.nextInt(-16,17)*.125f;};
            values.add(tree(random,random.nextBoolean()?depth-1:0));
        }
        return new CubicSpline.Multipoint<>(new DensityFunctions.Spline.Coordinate(new Coordinate(random.nextInt(3))),locations,values,derivatives);
    }
    private static void equal(double expected,double actual){if(Double.doubleToLongBits(expected)!=Double.doubleToLongBits(actual))throw new AssertionError("spline bits differ "+Double.toHexString(expected)+" / "+Double.toHexString(actual));}
    static void run(){
        var random=new SplittableRandom(7729);long comparisons=0;
        var provider=new DensityFunction.ContextProvider(){
            public DensityFunction.FunctionContext forIndex(int index){throw new AssertionError("spline replaced native bulk dispatch with forIndex");}
            public void fillAllDirectly(double[] out,DensityFunction function){trace.add("native-bulk");for(int i=0;i<out.length;i++)out[i]=function.compute(new DensityFunction.SinglePointContext(i,17,-9));}
        };
        for(int sample=0;sample<64;sample++){
            var original=new DensityFunctions.Spline(tree(random,3));var compiled=DensityCompiler.compile(original);
            if(!SplineCompiler.isCompiled(compiled))throw new AssertionError("spline compilation was not exercised");
            for(int i=0;i<POINTS.length;i++){
                var context=new DensityFunction.SinglePointContext(i,17,-9);trace.clear();double expected=original.compute(context);var order=List.copyOf(trace);
                trace.clear();equal(expected,compiled.compute(context));if(!trace.equals(order))throw new AssertionError("spline scalar call order changed");comparisons++;
            }
            // Exercise both the standalone compiler and splines bound inside arithmetic bytecode.
            for(boolean arithmetic:new boolean[]{false,true}){
                DensityFunction expectedFunction=arithmetic?original.abs().square().halfNegative():original;
                var actualFunction=DensityCompiler.compile(expectedFunction);
                for(int size:new int[]{0,1,7,64,257}){
                    double[] expected=new double[size],actual=new double[size];trace.clear();expectedFunction.fillArray(expected,provider);var order=List.copyOf(trace);
                    trace.clear();actualFunction.fillArray(actual,provider);for(int i=0;i<size;i++){equal(expected[i],actual[i]);comparisons++;}
                    if(!trace.equals(order))throw new AssertionError("spline bulk call order/context changed");
                }
            }
        }
        exceptionsAndLimits(provider);parallelBindings();trace.clear();
        System.out.println("ABTO_SPLINE_PARITY_PASS comparisons="+comparisons+" trees=64 bitwise=true order=true native_bulk=true limits=true parallel_bindings=true templates="+SplineCompiler.compiledTemplates());
        timing();
    }
    private static void exceptionsAndLimits(DensityFunction.ContextProvider provider){
        var failing=new DensityFunction.SimpleFunction(){
            public double compute(DensityFunction.FunctionContext c){if(c.blockX()==3)throw new IllegalArgumentException("spline injected failure");return .25;}
            public double minValue(){return -1;}public double maxValue(){return 1;}
            public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
        };
        var original=new DensityFunctions.Spline(new CubicSpline.Multipoint<>(new DensityFunctions.Spline.Coordinate(failing),new float[]{0},List.of(new CubicSpline.Constant<>(1f)),new float[]{0}));
        var compiled=DensityCompiler.compile(original);
        try{compiled.fillArray(new double[8],provider);throw new AssertionError("spline exception swallowed");}catch(IllegalArgumentException expected){}
        var values=new ArrayList<CubicSpline<DensityFunctions.Spline.Coordinate>>();for(int i=0;i<129;i++)values.add(new CubicSpline.Constant<>(0f));
        float[] locations=new float[129];for(int i=0;i<locations.length;i++)locations[i]=i;
        var tooWide=new DensityFunctions.Spline(new CubicSpline.Multipoint<>(new DensityFunctions.Spline.Coordinate(failing),locations,values,new float[129]));
        if(DensityCompiler.compile(tooWide)!=tooWide)throw new AssertionError("oversized spline did not fall back");
    }
    private static DensityFunctions.Spline fixed(DensityFunction coordinate){
        var nested=new CubicSpline.Multipoint<>(new DensityFunctions.Spline.Coordinate(coordinate),new float[]{-.75f,.25f,1.25f},List.of(new CubicSpline.Constant<>(-.2f),new CubicSpline.Constant<>(.8f),new CubicSpline.Constant<>(.1f)),new float[]{.125f,0,-.25f});
        return new DensityFunctions.Spline(new CubicSpline.Multipoint<>(new DensityFunctions.Spline.Coordinate(coordinate),new float[]{-2.125f,.625f,2.875f},List.of(nested,new CubicSpline.Constant<>(.33f),nested),new float[]{0,.375f,-.125f}));
    }
    private static void parallelBindings(){
        long before=SplineCompiler.compiledTemplates();
        try(var workers=Executors.newFixedThreadPool(4)){
            var jobs=new ArrayList<Future<?>>();
            for(int salt=0;salt<16;salt++){
                final int offset=salt;
                jobs.add(workers.submit(()->{
                    var coordinate=new DensityFunction.SimpleFunction(){
                        public double compute(DensityFunction.FunctionContext c){return c.blockX()*.01-3+offset*.03125;}
                        public double minValue(){return -100;}public double maxValue(){return 100;}
                        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
                    };
                    var original=fixed(coordinate);var compiled=DensityCompiler.compile(original);
                    for(int i=-1024;i<1024;i++){var c=new DensityFunction.SinglePointContext(i,0,0);equal(original.compute(c),compiled.compute(c));}
                }));
            }
            for(var job:jobs)try{job.get(30,TimeUnit.SECONDS);}catch(Exception error){throw new AssertionError("spline binding contamination",error);}
        }
        if(SplineCompiler.compiledTemplates()!=before+1)throw new AssertionError("spline shapes not shared independently of world bindings");
    }
    private static void timing(){
        var original=fixed(DensityFunctions.yClampedGradient(-80,160,-3,3));var compiled=DensityCompiler.compile(original);
        var contexts=new DensityFunction.FunctionContext[1024];for(int i=0;i<contexts.length;i++)contexts[i]=new DensityFunction.SinglePointContext(i,(i*73)%320-100,i*13);
        for(int n=0;n<4;n++){measure(original,contexts,100000);measure(compiled,contexts,100000);}
        var originalTimes=new long[8];var compiledTimes=new long[8];
        for(int n=0;n<8;n++){
            if((n&1)==0){originalTimes[n]=measure(original,contexts,500000);compiledTimes[n]=measure(compiled,contexts,500000);}
            else{compiledTimes[n]=measure(compiled,contexts,500000);originalTimes[n]=measure(original,contexts,500000);}
        }
        Arrays.sort(originalTimes);Arrays.sort(compiledTimes);
        System.out.printf(Locale.ROOT,"ABTO_SPLINE_CPU_SAMPLE native_median_ms=%.3f compiled_median_ms=%.3f samples=8 evaluations_per_sample=500000 microbenchmark_only=true%n",originalTimes[4]/1e6,compiledTimes[4]/1e6);
    }
    private static long measure(DensityFunction function,DensityFunction.FunctionContext[] contexts,int count){
        var cpu=ManagementFactory.getThreadMXBean();if(!cpu.isCurrentThreadCpuTimeSupported())throw new AssertionError("CPU timer unsupported");
        if(!cpu.isThreadCpuTimeEnabled())cpu.setThreadCpuTimeEnabled(true);
        long started=cpu.getCurrentThreadCpuTime();double sum=0;for(int i=0;i<count;i++)sum+=function.compute(contexts[i&(contexts.length-1)]);sink=sum;
        return cpu.getCurrentThreadCpuTime()-started;
    }
}

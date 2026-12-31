package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.*;

/** Native methods, independent instances and raw values are the oracle. */
final class DensityBoundsTest {
    private static long nanPayloadDifferences;
    private static final double[] VALUES={Double.NEGATIVE_INFINITY,-1,Math.nextDown(-0.0),-0.0,0.0,
        Math.nextUp(0.0),.5,1,Double.POSITIVE_INFINITY,Double.longBitsToDouble(0x7ff8000000001234L)};
    private static final class State {
        final List<String> trace=new ArrayList<>();
        double min=-1,max=1;
        boolean failBounds;
        int failPoint=Integer.MIN_VALUE;
        void reset(int phase){trace.clear();min=phase%2==0?-.25:-2;max=phase%2==0?.25:2;failBounds=false;failPoint=Integer.MIN_VALUE;}
    }
    private record Sample(State state,int salt) implements DensityFunction.SimpleFunction {
        public double compute(DensityFunction.FunctionContext point){
            state.trace.add("compute:"+salt+":"+point.blockX());
            if(point.blockX()==state.failPoint)throw new IllegalArgumentException("point");
            return VALUES[Math.floorMod(point.blockX()+salt,VALUES.length)];
        }
        public double minValue(){state.trace.add("min:"+salt);if(state.failBounds)throw new IllegalStateException("min");return state.min;}
        public double maxValue(){state.trace.add("max:"+salt);if(state.failBounds)throw new IllegalStateException("max");return state.max;}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private record Fixture(State state,DensityFunction function){}
    private static DensityFunction cache(DensityFunction input){
        try{var ctor=Class.forName("net.minecraft.world.level.levelgen.NoiseChunk$Cache2D").getDeclaredConstructor(DensityFunction.class);ctor.setAccessible(true);return (DensityFunction)ctor.newInstance(input);}
        catch(ReflectiveOperationException error){throw new AssertionError(error);}
    }
    private static Fixture fixture(boolean min,boolean stable,int kind,boolean compile,boolean fold){
        var state=new State();var left=new Sample(state,0);var right=new Sample(state,3);
        DensityFunction operand=stable?switch(kind){
            case 0->right.clamp(-.5,.5);
            case 1->right.square();
            case 2->DensityFunctions.add(right,new Sample(state,4));
            case 3->DensityFunctions.add(right,DensityFunctions.constant(.125));
            case 4->DensityFunctions.rangeChoice(left,-.25,.75,right.clamp(-0.0,1),DensityFunctions.constant(-0.0));
            case 5->DensityFunctions.flatCache(DensityFunctions.rangeChoice(left,-1,1,right.clamp(-1,1),DensityFunctions.constant(.25)));
            case 6->cache(DensityFunctions.rangeChoice(left,-1,1,right.clamp(-1,1),DensityFunctions.constant(.25)));
            case 7->DensityFunctions.blendDensity(right);
            case 8->DensityFunctions.constant(Double.longBitsToDouble(0x7ff8000000004321L));
            default->throw new AssertionError();
        }:switch(kind){
            case 0->right;
            case 1->DensityFunctions.rangeChoice(left,-1,1,right,DensityFunctions.constant(.25));
            case 2->DensityFunctions.flatCache(right);
            case 3->cache(right);
            case 4->new DensityFunctions.HolderHolder(Holder.direct(right));
            default->throw new AssertionError();
        };
        DensityFunction root=(min?DensityFunctions.min(left,operand):DensityFunctions.max(left,operand)).abs().square();
        if(compile){
            long before=DensityCompiler.boundFixedLimits();
            root=DensityCompiler.compile(root,false,fold);
            if(!DensityCompiler.isCompiled(root))throw new AssertionError("bounds test stayed native");
            long expected=stable&&fold?1:0;
            if(DensityCompiler.boundFixedLimits()-before!=expected)throw new AssertionError("incorrect bound proof stable="+stable+" kind="+kind+" fold="+fold);
        }
        return new Fixture(state,root);
    }
    private static DensityFunction.ContextProvider provider(State state){
        return new DensityFunction.ContextProvider(){
            public DensityFunction.FunctionContext forIndex(int i){state.trace.add("index:"+i);return new DensityFunction.SinglePointContext(i,i*3-64,i*17);}
            public void fillAllDirectly(double[] out,DensityFunction function){
                state.trace.add("fill:"+function.getClass().getName());
                for(int i=0;i<out.length;i++)out[i]=function.compute(forIndex(i));
            }
        };
    }
    private record Result(double[] values,List<String> trace,String failure){}
    private static Result evaluate(Fixture f,int phase,int size,boolean scalar,int failure){
        f.state.reset(phase);f.state.failBounds=failure==1;if(failure==2)f.state.failPoint=3;
        double[] out=new double[size];Arrays.fill(out,12345.75);String error="";
        try{
            if(scalar)for(int i=0;i<size;i++)out[i]=f.function.compute(provider(f.state).forIndex(i));
            else f.function.fillArray(out,provider(f.state));
        }catch(IllegalArgumentException|IllegalStateException e){error=e.getClass().getName()+":"+e.getMessage();}
        if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("bounds failure leaked scratch");
        return new Result(out,List.copyOf(f.state.trace),error);
    }
    private static long equal(Result expected,Result actual){
        if(!expected.trace.equals(actual.trace)||!expected.failure.equals(actual.failure))throw new AssertionError("bound calls/exception order differs: "+expected+" / "+actual);
        for(int i=0;i<expected.values.length;i++)if(Double.doubleToRawLongBits(expected.values[i])!=Double.doubleToRawLongBits(actual.values[i])){
            // Java arithmetic does not specify which payload wins for two NaNs.
            // Native and generated Math.min/max paths can differ here on AArch64.
            // Preserve strict raw-bit comparison for every non-NaN (including signed zero).
            if(Double.isNaN(expected.values[i])&&Double.isNaN(actual.values[i]))nanPayloadDifferences++;
            else throw new AssertionError("bound result raw bits differ at "+i+": "+Long.toHexString(Double.doubleToRawLongBits(expected.values[i]))+" / "+Long.toHexString(Double.doubleToRawLongBits(actual.values[i])));
        }
        return expected.values.length;
    }
    static void run(){
        long comparisons=0;int scenarios=0;nanPayloadDifferences=0;
        var optionFixture=fixture(true,true,4,false,false);long optionBefore=DensityCompiler.boundFixedLimits();
        var optionCode=DensityCompiler.compile(optionFixture.function,false);
        long expectedOption=Boolean.getBoolean("abto.experimentalFixedDensityBounds")?1:0;
        if(!DensityCompiler.isCompiled(optionCode)||DensityCompiler.boundFixedLimits()-optionBefore!=expectedOption)throw new AssertionError("fixed-bound option was not forwarded");
        for(boolean min:new boolean[]{true,false})for(boolean stable:new boolean[]{true,false})for(int kind=0;kind<(stable?9:5);kind++){
            var nativeFixture=fixture(min,stable,kind,false,false);
            var dynamic=fixture(min,stable,kind,true,false);
            var fixed=fixture(min,stable,kind,true,true);
            for(int phase=0;phase<3;phase++)for(boolean scalar:new boolean[]{true,false})for(int size:new int[]{0,1,10,37})for(int failure=0;failure<3;failure++){
                var expected=evaluate(nativeFixture,phase,size,scalar,failure);
                try{
                    comparisons+=equal(expected,evaluate(dynamic,phase,size,scalar,failure));
                    comparisons+=equal(expected,evaluate(fixed,phase,size,scalar,failure));scenarios++;
                }catch(AssertionError e){throw new AssertionError("min="+min+" stable="+stable+" kind="+kind+" phase="+phase+" scalar="+scalar+" size="+size+" failure="+failure,e);}
            }
        }
        // Same expression shape with different constants must not reuse another world's limits.
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(4)){
            var tasks=new ArrayList<java.util.concurrent.Future<?>>();
            for(int i=0;i<16;i++){
                int salt=i;tasks.add(pool.submit(()->{
                    var state=new State();var leaf=new Sample(state,salt);
                    var original=DensityFunctions.min(leaf,DensityFunctions.rangeChoice(leaf,-1,1,leaf.clamp(-salt-.5,salt+.5),DensityFunctions.constant(-salt-.25))).abs().square();
                    var compiled=DensityCompiler.compile(original,false,true);
                    for(int x=0;x<128;x++){
                        var point=new DensityFunction.SinglePointContext(x,0,0);
                        if(Double.doubleToRawLongBits(original.compute(point))!=Double.doubleToRawLongBits(compiled.compute(point)))throw new AssertionError("cross-binding bound mismatch");
                    }
                }));
            }
            for(var task:tasks)try{task.get(30,java.util.concurrent.TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("parallel bounds",e);}
        }
        System.out.println("ABTO_DENSITY_BOUNDS_PASS comparisons="+comparisons+" scenarios="+scenarios+" non_nan_raw_bits=true nan_classification=true nan_payload_differences="+nanPayloadDifferences+" dynamic_bounds=true native_call_order=true partial_failure=true parallel_bindings=true");
    }
}

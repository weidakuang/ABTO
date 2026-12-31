package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import java.util.*;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.*;

/** Native array evaluation is the oracle, including provider identity and failure prefixes. */
final class BulkUnaryParityTest {
    private static final double[] VALUES={0.0,-0.0,1,-1,.37,-.8,Double.MIN_VALUE,-Double.MIN_VALUE,
        Double.MAX_VALUE,-Double.MAX_VALUE,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NaN};
    private static final class Trace implements DensityFunction.ContextProvider {
        final List<String> events=new ArrayList<>();
        final IdentityHashMap<DensityFunction,Integer> identities=new IdentityHashMap<>();
        double[] root;
        @Override public DensityFunction.FunctionContext forIndex(int index){
            events.add("index:"+index);return new DensityFunction.SinglePointContext(index,0,0);
        }
        @Override public void fillAllDirectly(double[] output,DensityFunction function){
            Integer id=identities.get(function);
            if(id==null)throw new AssertionError("native leaf identity was replaced");
            events.add("fill:"+id+":root="+(output==root));
            for(int i=0;i<output.length;i++)output[i]=function.compute(forIndex(i));
        }
        void begin(double[] output){events.clear();root=output;}
    }
    private static DensityFunction leaf(Trace trace,int salt,boolean fail){
        var function=new DensityFunction.SimpleFunction(){
            @Override public double compute(DensityFunction.FunctionContext context){
                trace.events.add("leaf:"+salt+":"+context.blockX());
                if(fail&&context.blockX()==3)throw new IllegalArgumentException("bulk unary injected failure");
                return VALUES[Math.floorMod(context.blockX()+salt,VALUES.length)];
            }
            @Override public double minValue(){return Double.NEGATIVE_INFINITY;}
            @Override public double maxValue(){return Double.POSITIVE_INFINITY;}
            @Override public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
        };
        trace.identities.put(function,salt);return function;
    }
    private static DensityFunction chain(DensityFunction input,int variant){
        var value=switch(variant){
            case 0->input.abs().square().cube();
            case 1->input.invert().halfNegative().quarterNegative();
            case 2->input.clamp(-.8,.37).squeeze().square();
            case 3->DensityFunctions.add(DensityFunctions.mul(input,DensityFunctions.constant(-0.0)),DensityFunctions.constant(-.37)).abs();
            case 4->DensityFunctions.mul(DensityFunctions.add(input,DensityFunctions.constant(.25)),DensityFunctions.constant(.125)).cube();
            default->input.square().squeeze().invert().quarterNegative().clamp(-2,2);
        };
        return value;
    }
    static void run(){
        long checked=0,executed=DensityCompiler.executedBulkUnaryFills();
        for(int variant=0;variant<6;variant++)for(int shape=0;shape<3;shape++){
            var trace=new Trace();var a=leaf(trace,0,false);var b=leaf(trace,5,false);
            var original=switch(shape){
                case 0->chain(a,variant);
                case 1->chain(DensityFunctions.add(chain(a,variant),chain(b,(variant+1)%6)),variant);
                default->chain(DensityFunctions.rangeChoice(a,-.8,.4,chain(a,variant),chain(b,(variant+1)%6)),variant);
            };
            var legacy=DensityCompiler.compile(original,false,false,false,false);
            var fused=DensityCompiler.compile(original,false,false,false,true);
            if(!DensityCompiler.isCompiled(fused)||!DensityCompiler.isCompiled(legacy))throw new AssertionError("unary test did not compile");
            if(evaluation(legacy)==evaluation(fused))throw new AssertionError("opposite unary modes shared generated code");
            for(int size:new int[]{0,1,7,64,257}){
                var expected=new double[size];trace.begin(expected);original.fillArray(expected,trace);var order=List.copyOf(trace.events);
                for(var actualFunction:List.of(legacy,fused,legacy,fused)){
                    var actual=new double[size];trace.begin(actual);actualFunction.fillArray(actual,trace);
                    equal(expected,actual);checked+=size;
                    if(!order.equals(trace.events))throw new AssertionError("unary provider/leaf order or output identity changed");
                    if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("unary scratch leaked");
                }
            }
        }
        if(DensityCompiler.executedBulkUnaryFills()<=executed)throw new AssertionError("fused code was not executed");
        failures();
        System.out.println("ABTO_BULK_UNARY_PASS shapes=18 comparisons="+checked+" provider_identity=true order=true partial_failure=true template_modes=true");
    }
    private static void failures(){
        for(boolean rightSide:new boolean[]{false,true})for(boolean enabled:new boolean[]{false,true}){
            var trace=new Trace();var failing=chain(leaf(trace,0,true),2);
            var original=rightSide?chain(DensityFunctions.add(chain(leaf(trace,5,false),5),failing),4):chain(failing,3);
            var compiled=DensityCompiler.compile(original,false,false,false,enabled);
            double[] expected=new double[8],actual=new double[8];Arrays.fill(expected,173);Arrays.fill(actual,173);
            trace.begin(expected);expectFailure(original,expected,trace);var order=List.copyOf(trace.events);
            trace.begin(actual);expectFailure(compiled,actual,trace);
            equal(expected,actual);
            if(!order.equals(trace.events))throw new AssertionError("unary exception evaluation order changed");
            if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("unary exception scratch leaked");
        }
    }
    private static void expectFailure(DensityFunction function,double[] output,Trace trace){
        try{function.fillArray(output,trace);throw new AssertionError("injected failure swallowed");}
        catch(IllegalArgumentException failure){if(!"bulk unary injected failure".equals(failure.getMessage()))throw failure;}
    }
    private static Object evaluation(DensityFunction function){
        try{
            var method=function.getClass().getDeclaredMethod("evaluation");method.setAccessible(true);return method.invoke(function);
        }catch(ReflectiveOperationException failure){throw new AssertionError("compiled evaluation fixture",failure);}
    }
    private static void equal(double[] expected,double[] actual){
        if(expected.length!=actual.length)throw new AssertionError("unary array size");
        for(int i=0;i<expected.length;i++)if(Double.doubleToLongBits(expected[i])!=Double.doubleToLongBits(actual[i]))
            throw new AssertionError("unary value differs at "+i+": "+Double.toHexString(expected[i])+" / "+Double.toHexString(actual[i]));
    }
}

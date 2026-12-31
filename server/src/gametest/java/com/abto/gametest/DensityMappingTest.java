package com.abto.gametest;

import com.abto.minecraft.density.DensityMapping;
import java.util.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.*;

/** Native mapAll is the independent oracle; neither side uses the density compiler. */
public final class DensityMappingTest {
    private record Leaf(double bias) implements DensityFunction.SimpleFunction {
        public double compute(DensityFunction.FunctionContext c){return c.blockX()*.125+c.blockY()*.0625-c.blockZ()*.015625+bias;}
        public double minValue(){return Double.NEGATIVE_INFINITY;}
        public double maxValue(){return Double.POSITIVE_INFINITY;}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private static final class Visitor implements DensityFunction.Visitor {
        final double bias;long calls;
        private final Map<DensityFunction,DensityFunction> intern=new HashMap<>();
        Visitor(double bias){this.bias=bias;}
        public DensityFunction apply(DensityFunction input){calls++;return intern.computeIfAbsent(input,value->value instanceof Leaf l?new Leaf(l.bias+bias):value);}
    }
    private static DensityFunction graph(){
        DensityFunction shared=new Leaf(.375);
        for(int i=0;i<8;i++)shared=DensityFunctions.add(shared,shared).halfNegative();
        return DensityFunctions.rangeChoice(new Leaf(0),-3,5,shared.abs(),DensityFunctions.mul(shared,shared));
    }
    private static void same(double a,double b){if(Double.doubleToLongBits(a)!=Double.doubleToLongBits(b))throw new AssertionError("mapping changed floating result");}
    public static void run(GameTestHelper test){
        try{
            var root=graph();long checks=0,oldCalls=0,newCalls=0;
            for(int scope=0;scope<8;scope++){
                // Reusing one original graph must never retain another chunk's mapped wrappers.
                var ordinary=new Visitor(scope*.25);var optimized=new Visitor(scope*.25);
                var expected=root.mapAll(ordinary);var actual=DensityMapping.map(root,optimized);
                oldCalls+=ordinary.calls;newCalls+=optimized.calls;
                var provider=new DensityFunction.ContextProvider(){
                    public DensityFunction.FunctionContext forIndex(int i){return new DensityFunction.SinglePointContext(i-16,i%7,-i*3);}
                    public void fillAllDirectly(double[] values,DensityFunction function){for(int i=0;i<values.length;i++)values[i]=function.compute(forIndex(i));}
                };
                for(int i=0;i<64;i++){same(expected.compute(provider.forIndex(i)),actual.compute(provider.forIndex(i)));checks++;}
                double[] a=new double[64],b=new double[64];expected.fillArray(a,provider);actual.fillArray(b,provider);
                for(int i=0;i<64;i++){same(a[i],b[i]);checks++;}
                same(expected.minValue(),actual.minValue());same(expected.maxValue(),actual.maxValue());checks+=2;
            }
            var router=new NoiseRouter(root,root.abs(),root.square(),root.halfNegative(),root.quarterNegative(),root.invert(),root.squeeze(),root.cube(),root.clamp(-2,3),new Leaf(1),new Leaf(2),new Leaf(3),new Leaf(4),new Leaf(5),new Leaf(6));
            var ordinary=new Visitor(.5);var optimized=new Visitor(.5);var reference=router.mapAll(ordinary);var mapped=DensityMapping.router(router,optimized);
            oldCalls+=ordinary.calls;newCalls+=optimized.calls;
            for(var field:NoiseRouter.class.getRecordComponents()){
                var a=(DensityFunction)field.getAccessor().invoke(reference);var b=(DensityFunction)field.getAccessor().invoke(mapped);
                for(int i=0;i<32;i++){var position=new DensityFunction.SinglePointContext(i-16,i,-i);same(a.compute(position),b.compute(position));checks++;}
            }
            if(newCalls*8>=oldCalls)throw new AssertionError("fixture did not eliminate shared-subgraph traversal: "+oldCalls+" / "+newCalls);
            try{DensityMapping.map(root,input->{throw new IllegalStateException("injected mapping failure");});throw new AssertionError("mapping failure suppressed");}catch(IllegalStateException expected){}
            same(root.mapAll(new Visitor(2)).compute(new DensityFunction.SinglePointContext(1,2,3)),DensityMapping.map(root,new Visitor(2)).compute(new DensityFunction.SinglePointContext(1,2,3)));
            System.out.println("ABTO_DENSITY_MAPPING_PASS checks="+checks+" native_visits="+oldCalls+" optimized_visits="+newCalls+" scopes=8 exception_cleanup=true");test.succeed();
        }catch(Exception error){throw new RuntimeException("density mapping parity",error);}
    }
}

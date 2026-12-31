package com.abto.minecraft.density;

import com.abto.minecraft.mixin.ShiftDensityAccess;
import java.util.IdentityHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/** One traversal of an immutable RandomState climate graph. Only the native
 * ShiftA/B functions ignore Y; no general function or mutable chunk cache is memoized.
 */
final class ClimateShiftReuse implements DensityFunction.Visitor {
    private final IdentityHashMap<DensityFunction,DensityFunction> mapped=new IdentityHashMap<>();
    private final IdentityHashMap<DensityFunction.NoiseHolder,Binding[]> shifts=new IdentityHashMap<>();
    private static final LongAdder bound=new LongAdder();
    static long boundShifts(){return bound.sum();}
    @Override public DensityFunction apply(DensityFunction input){
        var known=mapped.get(input);if(known!=null)return known;
        String name=input.getClass().getName();DensityFunction result=input;
        if(input instanceof ShiftDensityAccess shift&&(name.equals("net.minecraft.world.level.levelgen.DensityFunctions$ShiftA")||name.equals("net.minecraft.world.level.levelgen.DensityFunctions$ShiftB"))){
            int axis=name.endsWith("$ShiftA")?0:1;
            var pair=shifts.computeIfAbsent(shift.abto$offsetNoise(),key->new Binding[2]);
            if(pair[axis]==null){pair[axis]=new Binding();bound.increment();}
            result=new Memo(input,pair[axis]);
        }else if(name.startsWith("net.minecraft.world.level.levelgen.DensityFunctions$")){
            // Unknown/modded or already compiled nodes remain opaque. Native
            // traversal keeps native spline/noise wiring and bounds semantics.
            boolean[] changed={false};
            var rebuilt=input.mapChildren(child->{
                var mappedChild=apply(child);if(mappedChild!=child)changed[0]=true;return mappedChild;
            });
            result=changed[0]?rebuilt:input;
        }
        mapped.put(input,result);return result;
    }
    private static final class Point {
        boolean valid;int x,z;double value;
    }
    private static final class Binding {
        final ThreadLocal<Point> last=ThreadLocal.withInitial(Point::new);
    }
    private static final class Memo implements DensityFunction {
        private final DensityFunction original;
        private final Binding binding;
        Memo(DensityFunction original,Binding binding){this.original=original;this.binding=binding;}
        public double compute(FunctionContext context){
            if(!(context instanceof DensityFunction.SinglePointContext))return original.compute(context);
            int x=context.blockX(),z=context.blockZ();var p=binding.last.get();
            if(p.valid&&p.x==x&&p.z==z)return p.value;
            double value=original.compute(context);p.x=x;p.z=z;p.value=value;p.valid=true;return value;
        }
        // Retain the native provider contract, even though climate sampling is scalar.
        public void fillArray(double[] output,ContextProvider provider){original.fillArray(output,provider);}
        public DensityFunction mapChildren(Visitor visitor){return original.mapChildren(visitor);}
        public double minValue(){return original.minValue();}
        public double maxValue(){return original.maxValue();}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return original.codec();}
    }
}

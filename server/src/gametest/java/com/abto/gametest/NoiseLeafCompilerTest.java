package com.abto.gametest;

import com.abto.minecraft.density.DensityCompiler;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** Uncompiled native fills are the oracle, including provider state and failures. */
final class NoiseLeafCompilerTest {
    private static final String[] STATE={"cellStartBlockX","cellStartBlockY","cellStartBlockZ",
        "inCellX","inCellY","inCellZ","arrayIndex","interpolationCounter","arrayInterpolationCounter"};
    private static final List<String> trace=new ArrayList<>();
    private static Field field(String name)throws Exception{var f=NoiseChunk.class.getDeclaredField(name);f.setAccessible(true);return f;}
    private static final DensityFunctions.BeardifierOrMarker EMPTY=new DensityFunctions.BeardifierOrMarker(){
        public double compute(DensityFunction.FunctionContext c){return 0;}
        public double minValue(){return 0;}public double maxValue(){return 0;}
    };
    private static NoiseChunk owner(ServerLevel level,net.minecraft.resources.ResourceKey<NoiseGeneratorSettings> key,long seed){
        var settings=level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();
        return new NoiseChunk(1,RandomState.create(level.registryAccess(),key,seed),-1024,2048,settings.noiseSettings(),EMPTY,settings,
            (x,y,z)->new Aquifer.FluidStatus(63,Blocks.WATER.defaultBlockState()),Blender.empty());
    }
    private static void reset(NoiseChunk owner,int variant)throws Exception{
        for(String name:STATE){var f=field(name);
            if(f.getType()==long.class)f.setLong(owner,variant==0?Long.MAX_VALUE:Long.MIN_VALUE);
            else f.setInt(owner,name.startsWith("cellStart")?(variant==0?Integer.MAX_VALUE:Integer.MIN_VALUE):0);
        }
        trace.clear();
    }
    private static List<Object> state(NoiseChunk owner)throws Exception{
        var result=new ArrayList<Object>();for(String name:STATE)result.add(field(name).get(owner));return result;
    }
    private record Shift(int axis,boolean failing) implements DensityFunction.SimpleFunction {
        public double compute(DensityFunction.FunctionContext context){
            int index=((com.abto.minecraft.mixin.InterpolationContextAccess)context).abto$arrayIndex();
            trace.add(axis+":"+index+":"+context.blockX()+":"+context.blockY()+":"+context.blockZ());
            if(failing&&index==3)throw new IllegalStateException("native sample injected failure");
            return (axis+1)*.125*context.blockY();
        }
        public double minValue(){return Double.NEGATIVE_INFINITY;}public double maxValue(){return Double.POSITIVE_INFINITY;}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return DensityFunctions.zero().codec();}
    }
    private static Class<?> fill(DensityFunction function,double[] output,DensityFunction.ContextProvider provider){
        try{function.fillArray(output,provider);return null;}catch(IndexOutOfBoundsException|IllegalStateException failure){return failure.getClass();}
    }
    private static void equal(double[] a,double[] b){
        for(int i=0;i<a.length;i++)if(Double.doubleToLongBits(a[i])!=Double.doubleToLongBits(b[i]))throw new AssertionError("native sample value/prefix differs at "+i);
    }
    static void run(ServerLevel level){
        try{
            long before=DensityCompiler.executedNoiseLeafSamples(),checks=0;
            var parameters=Holder.direct(new NormalNoise.NoiseParameters(-3,1.0,.5,.25));
            for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END))for(long seed:new long[]{0,42,-1}){
                var owner=owner(level,key,seed);
                var referenceOwner=owner(level,key,seed);
                var settings=level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();
                var entry=NoiseChunk.class.getDeclaredMethod("cachedClimateSampler",NoiseRouter.class,List.class);entry.setAccessible(true);
                var expectedSampler=(net.minecraft.world.level.biome.Climate.Sampler)entry.invoke(referenceOwner,RandomState.create(level.registryAccess(),key,seed).router(),settings.spawnTarget());
                var nativeSampler=(net.minecraft.world.level.biome.Climate.Sampler)entry.invoke(owner,RandomState.create(level.registryAccess(),key,seed).router(),settings.spawnTarget());
                var actualSampler=com.abto.minecraft.density.ClimateCompiler.compileWrapped(nativeSampler);
                if(actualSampler.spawnTarget()!=nativeSampler.spawnTarget())throw new AssertionError("wrapped sampler spawn targets changed");
                for(int i=-128;i<128;i++){
                    var expected=expectedSampler.sample(i*13,i%96-16,-i*29);
                    var actual=actualSampler.sample(i*13,i%96-16,-i*29);
                    if(!expected.equals(actual))throw new AssertionError("independent wrapped sampler climate differs");checks+=6;
                }
                var shapes=List.of(DensityFunctions.noise(parameters,.25,.125),DensityFunctions.noise(parameters,Double.NaN,Double.POSITIVE_INFINITY),DensityFunctions.shift(parameters),
                    DensityFunctions.shiftA(parameters),DensityFunctions.shiftB(parameters),
                    DensityFunctions.shiftedNoise2d(DensityFunctions.shiftA(parameters).abs(),DensityFunctions.shiftB(parameters).square(),.25,parameters),
                    DensityFunctions.shiftedNoise2d(new Shift(0,false),new Shift(2,true),-.0,parameters));
                for(var shape:shapes){
                    var leaf=shape.mapAll(new DensityFunction.Visitor(){
                        public DensityFunction apply(DensityFunction f){return f;}
                        public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder n){return new DensityFunction.NoiseHolder(n.noiseData(),NormalNoise.create(new XoroshiroRandomSource(seed),n.noiseData().value()));}
                    });
                    // A bare native cache operand must compile too; otherwise
                    // synthetic arithmetic wrappers can hide a production no-op.
                    var bare=DensityCompiler.compile(leaf,false,false,false,false,true);
                    if(!DensityCompiler.isCompiled(bare))throw new AssertionError("bare noise operand stayed uncompiled");
                    for(int variant=0;variant<2;variant++)for(int index=0;index<3;index++){
                        reset(owner,variant);var context=owner.forIndex(index);double expected=leaf.compute(context);var order=List.copyOf(trace);
                        reset(owner,variant);context=owner.forIndex(index);double actual=bare.compute(context);
                        equal(new double[]{expected},new double[]{actual});checks++;
                        if(!trace.equals(order))throw new AssertionError("compiled noise leaf scalar order changed");
                    }

                    for(var original:List.of(leaf,leaf.abs().square().halfNegative())){
                    var off=DensityCompiler.compile(original,false,false,false,false,false);
                    var on=DensityCompiler.compile(original,false,false,false,false,true);
                    if(!DensityCompiler.isCompiled(on))throw new AssertionError("native sample fixture not compiled");
                    for(boolean slice:new boolean[]{false,true})for(int variant=0;variant<2;variant++){
                        var provider=slice?(DensityFunction.ContextProvider)field("sliceFillingContextProvider").get(owner):owner;
                        int length=slice?field("cellCountY").getInt(owner)+1:field("cellWidth").getInt(owner)*field("cellWidth").getInt(owner)*field("cellHeight").getInt(owner);
                        for(int size:new int[]{0,length-1,length,length+3}){
                            var expected=new double[size];Arrays.fill(expected,173);reset(owner,variant);
                            var failure=fill(original,expected,provider);var expectedState=state(owner);var expectedTrace=List.copyOf(trace);
                            for(var compiled:List.of(off,on,on,off)){
                                var actual=new double[size];Arrays.fill(actual,173);reset(owner,variant);
                                if(fill(compiled,actual,provider)!=failure)throw new AssertionError("native sample exception changed");
                                equal(expected,actual);checks+=size;
                                if(!state(owner).equals(expectedState)||!trace.equals(expectedTrace))throw new AssertionError("native sample provider state/order changed");
                                if(DensityCompiler.Scratch.mark()!=0)throw new AssertionError("native sample scratch leak");
                            }
                        }
                    }
                    // Unknown providers still receive the original leaf, including
                    // the zero-length call, and may decline to invoke it at all.
                    var foreign=new DensityFunction.ContextProvider(){
                        public DensityFunction.FunctionContext forIndex(int i){throw new AssertionError("foreign forIndex bypass");}
                        public void fillAllDirectly(double[] output,DensityFunction f){if(f!=leaf)throw new AssertionError("foreign native identity changed");Arrays.fill(output,-.37);}
                    };
                    for(int size:new int[]{0,7}){var a=new double[size];var b=new double[size];original.fillArray(a,foreign);on.fillArray(b,foreign);equal(a,b);}
                    }
                }
            }
            if(DensityCompiler.executedNoiseLeafSamples()<=before)throw new AssertionError("compiled noise leaf scalar never executed");
            System.out.println("ABTO_NOISE_LEAF_PASS comparisons="+checks+" dimensions=3 seeds=3 providers=2 native_counters=true failures=true foreign_identity=true independent_wrapped_climate=true");
        }catch(Exception failure){throw new AssertionError("native sample fixture",failure);}
    }
}

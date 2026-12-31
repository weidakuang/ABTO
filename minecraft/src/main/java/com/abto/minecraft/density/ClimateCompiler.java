package com.abto.minecraft.density;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

/** Compile the six native climate roots without unwrapping any chunk cache. */
public final class ClimateCompiler {
    private ClimateCompiler() {}
    private static final LongAdder samplers=new LongAdder(),channels=new LongAdder(),published=new LongAdder(),wrappedSamplers=new LongAdder();
    public static long optimizedSamplers(){return samplers.sum();}
    public static long optimizedChannels(){return channels.sum();}
    public static long publishedStates(){return published.sum();}
    public static long boundShifts(){return ClimateShiftReuse.boundShifts();}
    public static long compiledWrappedSamplers(){return wrappedSamplers.sum();}
    public static Climate.Sampler compile(Climate.Sampler original){
        var walk=new ClimateShiftReuse();
        return compileRoots(original,walk::apply);
    }
    /** Chunk-bound caches have already been wrapped. Do not map their children or
     * introduce climate shift memoization: native owner/counter state must survive.
     */
    public static Climate.Sampler compileWrapped(Climate.Sampler original){
        var result=compileRoots(original,java.util.function.UnaryOperator.identity());
        if(result!=original)wrappedSamplers.increment();return result;
    }
    private static Climate.Sampler compileRoots(Climate.Sampler original,java.util.function.UnaryOperator<DensityFunction> transform){
        DensityFunction temperature=DensityCompiler.compile(transform.apply(original.temperature())),humidity=DensityCompiler.compile(transform.apply(original.humidity())),
            continents=DensityCompiler.compile(transform.apply(original.continentalness())),erosion=DensityCompiler.compile(transform.apply(original.erosion())),
            depth=DensityCompiler.compile(transform.apply(original.depth())),weirdness=DensityCompiler.compile(transform.apply(original.weirdness()));
        int changed=(temperature!=original.temperature()?1:0)+(humidity!=original.humidity()?1:0)
            +(continents!=original.continentalness()?1:0)+(erosion!=original.erosion()?1:0)
            +(depth!=original.depth()?1:0)+(weirdness!=original.weirdness()?1:0);
        if(changed==0)return original;
        var result=new Climate.Sampler(temperature,humidity,continents,erosion,depth,weirdness,original.spawnTarget());
        samplers.increment();channels.add(changed);return result;
    }
    /** Owned by one RandomState, never shared across seeds or worlds. A losing
     * caller uses the original sampler while the winning generation worker compiles.
     * No waiting, partial publication, world-global sampler cache, or owner-thread work.
     */
    public static final class Lazy {
        private final AtomicBoolean compiling=new AtomicBoolean();
        private volatile Climate.Sampler ready;
        public Climate.Sampler get(Climate.Sampler original,boolean eligible){
            if(!eligible)return original;
            var result=ready;if(result!=null)return result;
            if(!compiling.compareAndSet(false,true))return original;
            try{
                result=ready;
                if(result==null){result=compile(original);ready=result;published.increment();}
                return result;
            }finally{compiling.set(false);}
        }
    }
}

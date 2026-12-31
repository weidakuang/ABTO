package com.abto.minecraft.density;

import java.util.IdentityHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

/** Traversal-local reuse for NoiseChunk's idempotent wrapping visitor only.
 * No evaluation cache, global graph cache, or cross-chunk mutable wrapper sharing.
 */
public final class DensityMapping {
    private static final LongAdder nodes=new LongAdder(),reused=new LongAdder();
    private DensityMapping(){}
    public static long mappedNodes(){return nodes.sum();}
    public static long reusedNodes(){return reused.sum();}
    public static DensityFunction map(DensityFunction root,DensityFunction.Visitor wrapping){
        var walk=new Walk(wrapping);try{return walk.apply(root);}finally{walk.finish();}
    }
    public static NoiseRouter router(NoiseRouter input,DensityFunction.Visitor wrapping){
        var walk=new Walk(wrapping);
        try{return new NoiseRouter(walk.apply(input.barrierNoise()),walk.apply(input.fluidLevelFloodednessNoise()),
            walk.apply(input.fluidLevelSpreadNoise()),walk.apply(input.lavaNoise()),walk.apply(input.temperature()),
            walk.apply(input.vegetation()),walk.apply(input.continents()),walk.apply(input.erosion()),walk.apply(input.depth()),
            walk.apply(input.ridges()),walk.apply(input.preliminarySurfaceLevel()),walk.apply(input.finalDensity()),
            walk.apply(input.veinToggle()),walk.apply(input.veinRidged()),walk.apply(input.veinGap()));}
        finally{walk.finish();}
    }
    private static final class Walk implements DensityFunction.Visitor {
        private final DensityFunction.Visitor wrapping;
        private final IdentityHashMap<DensityFunction,DensityFunction> mapped=new IdentityHashMap<>();
        private long hits;
        Walk(DensityFunction.Visitor wrapping){this.wrapping=wrapping;}
        public DensityFunction apply(DensityFunction input){
            var known=mapped.get(input);if(known!=null){hits++;return known;}
            var result=wrapping.apply(input.mapChildren(this));mapped.put(input,result);return result;
        }
        public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder noise){return wrapping.visitNoise(noise);}
        void finish(){nodes.add(mapped.size());reused.add(hits);mapped.clear();}
    }
}

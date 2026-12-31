package com.abto.gametest;

import com.abto.minecraft.ChunkSnapshots;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.ChunkPos;

/** Adapter of native base lifetime and finite feature waves into whole targets.
 * All chaining is asynchronous; caller cancellation cannot retire native work.
 */
final class NativeFeaturePipeline implements NativeFeatureTargets.Factory {
    private final NativeFeatureBases bases;
    private final NativeFeatureSources sources;
    private final NativeFeatureDecorations decorations;
    private final NativeFeatureWorkExecutor generation;
    private final Executor encoding;
    private final boolean reserveSources;
    private final LongAdder mergeCpu=new LongAdder(),lightCpu=new LongAdder(),encodeCpu=new LongAdder(),mergeBodies=new LongAdder();
    long mergeCpu(){return mergeCpu.sum();}long lightCpu(){return lightCpu.sum();}long encodeCpu(){return encodeCpu.sum();}long mergeBodies(){return mergeBodies.sum();}
    NativeFeaturePipeline(NativeFeatureBases bases,NativeFeatureSources sources,Executor generation,Executor encoding){
        this(bases,sources,null,generation,encoding);
    }
    NativeFeaturePipeline(NativeFeatureBases bases,NativeFeatureSources sources,NativeFeatureDecorations decorations,Executor generation,Executor encoding){
        this(bases,sources,decorations,NativeFeatureWorkExecutor.of(generation),encoding);
    }
    NativeFeaturePipeline(NativeFeatureBases bases,NativeFeatureSources sources,NativeFeatureDecorations decorations,NativeFeatureWorkExecutor generation,Executor encoding){
        this(bases,sources,decorations,generation,encoding,true);
    }
    // Test-only control: compare dependency lifetime with the same rules and pools.
    NativeFeaturePipeline(NativeFeatureBases bases,NativeFeatureSources sources,NativeFeatureDecorations decorations,NativeFeatureWorkExecutor generation,Executor encoding,boolean reserveSources){
        sources.requireContext(bases.context());
        if(decorations!=null){decorations.requireContext(bases.context());decorations.requireSources(sources);}
        this.bases=bases;this.sources=sources;this.decorations=decorations;this.generation=generation;this.encoding=encoding;this.reserveSources=reserveSources;
    }
    @Override public NativeFeatureTargets.Work start(ChunkPos pos,int priority){return new Task(pos,priority);}
    private final class Task implements NativeFeatureTargets.Work {
        private final CompletableFuture<ChunkSnapshots.Installable> result=new CompletableFuture<>();
        private final CompletableFuture<Void> released=new CompletableFuture<>();
        private final AtomicInteger controlWip=new AtomicInteger();
        private volatile int priority;
        private volatile boolean cancelled;
        private volatile NativeFeatureWave wave;
        private volatile NativeFeatureBases.Lease baseLease;
        private final NativeFeatureSources.Lease reservation;
        Task(ChunkPos pos,int priority){
            this.priority=priority;
            var sourcePositions=positions(pos,1+sources.sourceHalo());var basePositions=positions(pos,2+sources.sourceHalo());
            reservation=reserveSources?sources.reserve(sourcePositions,priority):null;
            bases.acquire(basePositions,priority).whenComplete((lease,error)->{
                if(error!=null){releaseReservation();result.completeExceptionally(error);released.complete(null);return;}
                baseLease=lease;
                lease.ready().whenComplete((base,failure)->{
                    if(failure!=null){finish(lease,failure);return;}
                    try{
                        if(cancelled){finish(lease,new CancellationException("target cancelled before features"));return;}
                        var current=new NativeFeatureWave(base,List.of(pos),49,generation,encoding,sources,decorations,priority);wave=current;
                        // The wave now owns all source dependencies itself.
                        releaseReservation();
                        current.result(pos).whenComplete((value,problem)->{if(problem==null)result.complete(value);else result.completeExceptionally(problem);});
                        current.released().whenComplete((v,problem)->{
                            mergeCpu.add(current.mergeCpu());lightCpu.add(current.lightCpu());encodeCpu.add(current.encodeCpu());mergeBodies.add(current.mergeBodies());finish(lease,problem);
                        });
                        control();
                    }catch(Throwable problem){finish(lease,problem);}
                });
                control();
            });
        }
        private void finish(NativeFeatureBases.Lease lease,Throwable error){
            releaseReservation();
            if(error!=null)result.completeExceptionally(error);
            lease.release().thenCompose(v->lease.released()).whenComplete((v,problem)->{
                wave=null;baseLease=null;
                if(problem==null)released.complete(null);else released.completeExceptionally(problem);
            });
        }
        public CompletableFuture<ChunkSnapshots.Installable> result(){return result.thenApply(v->v);}
        // CompletableFuture dependents have no publication order guarantee:
        // wave drain may run before its result-forwarding callback. Both must
        // settle before the target manager can retire this work.
        public CompletableFuture<Void> released(){return result.handle((v,e)->null).thenCombine(released,(a,b)->null);}
        public void priority(int value){priority=value;control();}
        public void cancel(){cancelled=true;result.cancel(false);control();}
        private void releaseReservation(){if(reservation!=null)reservation.close();}
        private void control(){
            if(controlWip.getAndIncrement()!=0)return;int pending=1;
            do{
                if(cancelled)releaseReservation();else if(reservation!=null)reservation.priority(priority);
                var current=wave;
                var lease=baseLease;
                if(lease!=null){if(cancelled&&current==null)lease.release();else lease.priority(cancelled?Integer.MAX_VALUE:priority);}
                if(current!=null){current.priority(priority);if(cancelled)current.close();}
                pending=controlWip.addAndGet(-pending);
            }while(pending!=0);
        }
    }
    private static List<ChunkPos> positions(ChunkPos root,int radius){
        var positions=new ArrayList<ChunkPos>();
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){var p=new ChunkPos(Math.addExact(root.x(),x),Math.addExact(root.z(),z));if(!p.isValid())throw new IllegalArgumentException("base outside chunk range");positions.add(p);}
        return positions;
    }
}

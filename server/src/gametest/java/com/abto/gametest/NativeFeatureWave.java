package com.abto.gametest;

import com.abto.minecraft.ChunkSnapshots;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ProtoChunk;

/** Test-only finite DAG. Completed dependencies live only until this wave drains.
 * Independent waves never inherit source results. An explicit same-world scope
 * shares source proposals only across overlapping active waves. A caller cancel
 * cannot cancel a neighbor's dependency; retirement waits for running bodies.
 */
final class NativeFeatureWave implements AutoCloseable {
    private final Map<ChunkPos,CompletableFuture<ChunkSnapshots.Installable>> outputs=new LinkedHashMap<>();
    private final Map<ChunkPos,CompletableFuture<NativeFeaturesPrototype.Result>> sources=new LinkedHashMap<>();
    private final Map<ChunkPos,CompletableFuture<NativeFeaturesPrototype.Target>> decorated=new LinkedHashMap<>();
    private final AtomicBoolean closed=new AtomicBoolean();
    private final AtomicInteger started=new AtomicInteger(),running=new AtomicInteger(),peak=new AtomicInteger();
    private final LongAdder mergeCpu=new LongAdder(),lightCpu=new LongAdder(),encodeCpu=new LongAdder();
    private final AtomicInteger mergeBodies=new AtomicInteger();
    private final CompletableFuture<Void> released=new CompletableFuture<>();
    private volatile int liveEntries;
    private NativeFeatureSources.Lease sourceLease;
    private NativeFeatureDecorations.Lease decorationLease;
    private final NativeFeatureWorkExecutor generation;
    private volatile int priority;

    NativeFeatureWave(NativeFeaturesPrototype.Base base,long seed,List<ChunkPos> roots,int maxSources,Executor generation,Executor encoding){
        this(base,roots,maxSources,generation,encoding,p->NativeFeaturesPrototype.source(base,seed,p.x(),p.z()));
    }
    NativeFeatureWave(NativeFeaturesPrototype.Base base,List<ChunkPos> roots,int maxSources,Executor generation,Executor encoding,Function<ChunkPos,NativeFeaturesPrototype.Result> generate){
        this(base,roots,maxSources,generation,encoding,generate,null,null,0);
    }
    NativeFeatureWave(NativeFeaturesPrototype.Base base,List<ChunkPos> roots,int maxSources,Executor generation,Executor encoding,NativeFeatureSources shared,int priority){
        this(base,roots,maxSources,generation,encoding,null,shared,null,priority);
    }
    NativeFeatureWave(NativeFeaturesPrototype.Base base,List<ChunkPos> roots,int maxSources,Executor generation,Executor encoding,NativeFeatureSources shared,NativeFeatureDecorations merges,int priority){
        this(base,roots,maxSources,generation,encoding,null,shared,merges,priority);
    }
    private NativeFeatureWave(NativeFeaturesPrototype.Base base,List<ChunkPos> roots,int maxSources,Executor generation,Executor encoding,Function<ChunkPos,NativeFeaturesPrototype.Result> generate,NativeFeatureSources shared,NativeFeatureDecorations merges,int priority){
        this(base,roots,maxSources,NativeFeatureWorkExecutor.of(generation),encoding,generate,shared,merges,priority);
    }
    NativeFeatureWave(NativeFeaturesPrototype.Base base,List<ChunkPos> roots,int maxSources,NativeFeatureWorkExecutor generation,Executor encoding,NativeFeatureSources shared,NativeFeatureDecorations merges,int priority){
        this(base,roots,maxSources,generation,encoding,null,shared,merges,priority);
    }
    private NativeFeatureWave(NativeFeaturesPrototype.Base base,List<ChunkPos> roots,int maxSources,NativeFeatureWorkExecutor generation,Executor encoding,Function<ChunkPos,NativeFeaturesPrototype.Result> generate,NativeFeatureSources shared,NativeFeatureDecorations merges,int priority){
        this.generation=generation;this.priority=priority;
        if(shared!=null)shared.requireBase(base);
        if(merges!=null){if(shared==null)throw new IllegalArgumentException("shared decorations require source leases");merges.requireContext(base.context());merges.requireSources(shared);}
        var unique=new LinkedHashSet<>(roots);if(unique.isEmpty()||unique.size()!=roots.size())throw new IllegalArgumentException("empty or duplicate roots");
        for(var root:unique)outputs.put(root,new CompletableFuture<>());
        outputs.values().forEach(f->f.whenComplete((v,e)->{if(outputs.values().stream().allMatch(CompletableFuture::isCancelled)){closed.set(true);releaseSources();generation.refreshPriorities();}}));
        int sourceHalo=shared==null?2:shared.sourceHalo();
        var decorationPositions=expand(unique,1);var sourcePositions=expand(decorationPositions,sourceHalo);
        if(sourcePositions.size()>maxSources){
            var error=new RejectedExecutionException("finite-source wave limit");outputs.values().forEach(f->f.completeExceptionally(error));released.complete(null);return;
        }
        if(shared!=null)try{sourceLease=shared.acquire(base,sourcePositions,priority);}
        catch(RejectedExecutionException error){outputs.values().forEach(f->f.completeExceptionally(error));released.complete(null);return;}
        var tasks=new ArrayList<CompletableFuture<?>>();
        for(var pos:sourcePositions){
            var consumers=unique.stream().filter(root->Math.abs((long)root.x()-pos.x())<=3&&Math.abs((long)root.z()-pos.z())<=3).map(outputs::get).toList();
            var task=sourceLease!=null?sourceLease.result(pos):submitGeneration(()->{
                checkOpen();if(consumers.stream().allMatch(CompletableFuture::isCancelled))throw new CancellationException("source no longer requested");
                started.incrementAndGet();peak.accumulateAndGet(running.incrementAndGet(),Math::max);
                try{return generate.apply(pos);}finally{running.decrementAndGet();}
            });
            sources.put(pos,task);tasks.add(task);
        }
        Throwable mergeFailure=null;
        if(merges!=null)try{decorationLease=merges.acquire(base,decorationPositions,priority,Map.copyOf(sources),shared);}
        catch(RejectedExecutionException error){mergeFailure=error;releaseSources();}
        for(var pos:decorationPositions){
            var dependencies=neighbors(pos,sourceHalo).stream().map(sources::get).toList();
            var task=mergeFailure!=null?CompletableFuture.<NativeFeaturesPrototype.Target>failedFuture(mergeFailure):decorationLease!=null?decorationLease.result(pos):all(dependencies).thenCompose(v->submitGeneration(()->{
                checkOpen();mergeBodies.incrementAndGet();long start=NativeFeatureTiming.now();
                try{return NativeFeaturesPrototype.assemble(base,pos,dependencies.stream().map(CompletableFuture::join).toList());}finally{mergeCpu.add(NativeFeatureTiming.now()-start);}
            }));
            decorated.put(pos,task);tasks.add(task);
        }
        for(var root:unique){
            // Capture immutable dependency handles now; no worker reads mutable
            // bookkeeping maps during registration or after their retirement.
            var positions=neighbors(root,1);var dependencies=positions.stream().map(decorated::get).toList();
            var capture=all(dependencies).thenCompose(v->submitGeneration(()->{
                checkOpen();long start=NativeFeatureTiming.now();try{var chunks=new LinkedHashMap<Long,ProtoChunk>();
                for(int i=0;i<positions.size();i++)chunks.put(positions.get(i).pack(),NativeFeaturesPrototype.materialize(base,positions.get(i),dependencies.get(i).join()));
                var light=NativeFeatureLighting.light(chunks,positions,base.skylight(),false);
                checkOpen();return NativeFeaturePacketTest.capture(chunks.get(root.pack()),light);}finally{lightCpu.add(NativeFeatureTiming.now()-start);}
            }));
            var finished=capture.thenCompose(value->submit(encoding,()->{checkOpen();long start=NativeFeatureTiming.now();try{return value.installable(base.registries());}finally{encodeCpu.add(NativeFeatureTiming.now()-start);}}));
            tasks.add(finished);
            var output=outputs.get(root);finished.whenComplete((value,error)->{if(error==null)output.complete(value);else output.completeExceptionally(error);});
        }
        liveEntries=sources.size()+decorated.size();
        all(tasks).whenComplete((v,error)->{
            // Internal tasks represent actual body completion, unlike cancellable
            // public result views. Retirement must not race native computation.
            sources.clear();decorated.clear();liveEntries=0;releaseSources();released.complete(null);
        });
    }
    private void releaseSources(){var decoration=decorationLease;if(decoration!=null)decoration.close();var lease=sourceLease;if(lease!=null)lease.close();}
    void priority(int value){priority=value;var lease=sourceLease;if(lease!=null)lease.priority(value);var decoration=decorationLease;if(decoration!=null)decoration.priority(value);generation.refreshPriorities();}
    private void checkOpen(){if(closed.get())throw new CancellationException("finite-source wave closed");}
    private static <T> CompletableFuture<T> submit(Executor executor,Supplier<T> work){
        try{return CompletableFuture.supplyAsync(work,executor);}catch(RejectedExecutionException error){return CompletableFuture.failedFuture(error);}
    }
    private <T> CompletableFuture<T> submitGeneration(Supplier<T> work){return generation.submit(()->closed.get()?Integer.MAX_VALUE:priority,work);}
    private static CompletableFuture<Void> all(Collection<? extends CompletableFuture<?>> futures){return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));}
    private static List<ChunkPos> neighbors(ChunkPos p,int radius){
        var result=new ArrayList<ChunkPos>();for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)result.add(new ChunkPos(Math.addExact(p.x(),x),Math.addExact(p.z(),z)));return result;
    }
    private static Set<ChunkPos> expand(Collection<ChunkPos> positions,int radius){var all=new LinkedHashSet<ChunkPos>();for(var p:positions)all.addAll(neighbors(p,radius));return all;}
    CompletableFuture<ChunkSnapshots.Installable> result(ChunkPos pos){return Objects.requireNonNull(outputs.get(pos));}
    CompletableFuture<Void> released(){return released.thenApply(v->v);}
    int sourceBodies(){return started.get();}
    int peakSources(){return peak.get();}
    int mergeBodies(){return mergeBodies.get();}
    long mergeCpu(){return mergeCpu.sum();}long lightCpu(){return lightCpu.sum();}long encodeCpu(){return encodeCpu.sum();}
    int liveEntries(){return liveEntries;}
    @Override public void close(){closed.set(true);releaseSources();outputs.values().forEach(f->f.cancel(false));generation.refreshPriorities();}
}

package com.abto.minecraft;

import com.abto.core.RegionExecutor;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.*;

/**
 * C2ME 276cf8d scheduling policy port: position priority + footprint ownership.
 * Copyright (c) 2021-2026 ishland; MIT, see META-INF/LICENSE-C2ME.txt.
 * ABTO uses a conservative JDK scheduler rather than porting the entire C2ME chunk-system rewrite.
 */
public final class C2meGeneration {
    private static volatile java.util.function.BiFunction<net.minecraft.server.level.ServerLevel,ChunkAccess,CompletableFuture<Void>> pristineObserver;
    /** Server-only consumer; called before a newly completed pristine stage is published. */
    public static void pristineObserver(java.util.function.BiFunction<net.minecraft.server.level.ServerLevel,ChunkAccess,CompletableFuture<Void>> observer){pristineObserver=observer;}
    private static final boolean DEFER_LIGHT=!Boolean.getBoolean("abto.nativeCandidateLight");
    private static final Object SHARED_STRUCTURE_STATE=new Object();
    // The mutable pieces observed by Beardifier belong to this ServerLevel.
    // A separate token namespace avoids aliasing a structure scope with chunk (0,0).
    private record StructureScope(net.minecraft.server.level.ServerLevel level) {}
    private static volatile RegionExecutor executor;
    private static int users;
    private static final java.util.concurrent.ConcurrentHashMap<net.minecraft.server.MinecraftServer,Integer> inFlight=new java.util.concurrent.ConcurrentHashMap<>();
    public static int inFlight(net.minecraft.server.MinecraftServer server){return inFlight.getOrDefault(server,0);}
    private static void finished(net.minecraft.server.MinecraftServer server){inFlight.compute(server,(key,count)->count==1?null:count-1);}
    private static final java.util.concurrent.atomic.LongAdder submitted=new java.util.concurrent.atomic.LongAdder();
    private static final java.util.concurrent.atomic.LongAdder metadataReferences=new java.util.concurrent.atomic.LongAdder();
    public static long metadataReferenceTasks(){return metadataReferences.sum();}
    private static final java.util.concurrent.atomic.LongAdder naturalFeatures=new java.util.concurrent.atomic.LongAdder();
    private static final java.util.concurrent.ConcurrentHashMap<net.minecraft.server.level.ServerLevel,Integer> activeFeatures=new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicInteger peakFeatures=new java.util.concurrent.atomic.AtomicInteger();
    public static long naturalFeatureTasks(){return naturalFeatures.sum();}
    public static int peakNaturalFeatures(){return peakFeatures.get();}
    private static final java.util.concurrent.atomic.LongAdder loadingCallbacks=new java.util.concurrent.atomic.LongAdder();
    public static long nativeLoadingCallbacks(){return loadingCallbacks.sum();}
    private static final java.util.concurrent.atomic.LongAdder passThrough=new java.util.concurrent.atomic.LongAdder();
    public static long submittedTasks(){return submitted.sum();}
    public static long nativePassThroughTasks(){return passThrough.sum();}
    private C2meGeneration() {}
    public static synchronized void start() {
        users++;
        if(executor!=null)return;
        // Frozen baseline copies already have a separate capacity of 32. Keep at
        // most 32 live stage owners while allowing idle CPU slots to run work
        // that does not conflict with an asynchronously encoding snapshot.
        executor=new RegionExecutor(AbtoConfig.options().generationThreads(),32,"ABTO-worldgen");
        WorldgenPriorities.start();
    }
    public static void refreshPriorities(){var pool=executor;if(pool!=null)pool.refreshPriorities();}
    public static void concurrencyLimit(int limit){var pool=executor;if(pool!=null)pool.concurrencyLimit(limit);}
    public static int concurrencyLimit(){var pool=executor;return pool==null?0:pool.concurrencyLimit();}
    public static synchronized void stop(){if(users==0||--users>0)return;WorldgenPriorities.stop();if(executor!=null)executor.close();executor=null;}
    public static CompletableFuture<ChunkAccess> apply(ChunkStatusTask task,WorldGenContext context,ChunkStep step,
                                                      StaticCache2D<GenerationChunkHolder> cache,ChunkAccess chunk) {
        var server=context.level().getServer();inFlight.compute(server,(key,count)->count==null?1:count+1);
        long started=System.nanoTime();
        boolean pristine=step.targetStatus()==ChunkStatus.INITIALIZE_LIGHT
            &&chunk.getPersistedStatus().isBefore(ChunkStatus.INITIALIZE_LIGHT)
            &&context.generator() instanceof OrderedNoiseGenerator&&!chunk.isUpgrading();
        try {
            var result=OrderedGeneration.applies(context,step,chunk)
                ?OrderedGeneration.run(context,step,chunk,()->{Measurements.generationStage(context,step,"ordered_dependencies",started);return dispatch(task,context,step,cache,chunk,pristine);})
                :dispatch(task,context,step,cache,chunk,pristine);
            // Keep the accounting observer private: cancelling a caller's dependent future
            // must not skip its callback or declare still-running native stages finished.
            result.whenComplete((value,error)->finished(server));
            return result.thenApply(value->value);
        }catch(Throwable error){finished(server);throw error;}
    }
    private static CompletableFuture<ChunkAccess> dispatch(ChunkStatusTask task,WorldGenContext context,ChunkStep step,
                                                          StaticCache2D<GenerationChunkHolder> cache,ChunkAccess chunk,boolean pristine) {
        RegionExecutor pool=executor;
        if(pool==null||!AbtoConfig.options().parallelGeneration()||!(context.generator() instanceof OrderedNoiseGenerator))
            return observe(task.doWork(context,step,cache,chunk),context,pristine);
        var status=step.targetStatus();
        // 26.2's native loadStructureStarts only calls onStructureStartsAvailable,
        // which enqueues StructureCheck.onStructureLoad on the server owner. It
        // does not construct/mutate structure pieces on this calling thread.
        // Preserve that callback, including its native owner-thread dispatch, but
        // do not queue it behind world generation or acquire a global writer lock.
        if(step==ChunkPyramid.LOADING_PYRAMID.getStepTo(ChunkStatus.STRUCTURE_STARTS)
            &&task==step.task()&&chunk.getPersistedStatus().isOrAfter(ChunkStatus.STRUCTURE_STARTS)){
            loadingCallbacks.increment();return task.doWork(context,step,cache,chunk);
        }
        // These exact vanilla LOADING steps only return completedFuture(chunk).
        // Do not turn an already-complete stage into a queued spatial/global writer.
        // Structure callbacks, lighting, promotion and custom tasks stay protected.
        if(step==ChunkPyramid.LOADING_PYRAMID.getStepTo(status)&&task==step.task()
            &&chunk.getPersistedStatus().isOrAfter(status)
            &&(status==ChunkStatus.STRUCTURE_REFERENCES||status==ChunkStatus.BIOMES||status==ChunkStatus.NOISE
                ||status==ChunkStatus.SURFACE||status==ChunkStatus.CARVERS||status==ChunkStatus.FEATURES||status==ChunkStatus.SPAWN)){
            passThrough.increment();return task.doWork(context,step,cache,chunk);
        }
        var reads=new HashSet<RegionExecutor.Token>();var writes=new HashSet<RegionExecutor.Token>();
        int radius=step.directDependencies().getRadius();int writeRadius=Math.max(0,step.blockStateWriteRadius());
        boolean ordered=!chunk.isUpgrading();
        // STRUCTURE_STARTS dependencies at radius 8 are metadata dependencies, not
        // a 17x17 mutable block footprint. Keep shared structure ownership separately.
        // Keep the conservative footprint when upgrading existing terrain.
        if(ordered) {
            if(status==ChunkStatus.STRUCTURE_REFERENCES
                &&step==ChunkPyramid.GENERATION_PYRAMID.getStepTo(status)&&task==step.task()){
                // Native createReferences scans StructureStarts, not neighboring
                // blocks/biomes. Shared provider + world structure writer tokens
                // below still protect that metadata (including lazy bounding boxes).
                // Keep all 17x17 native stage dependencies, but do not exclude
                // unrelated NOISE/SURFACE block writers over this whole area.
                radius=0;metadataReferences.increment();
            } else if(status==ChunkStatus.BIOMES||status==ChunkStatus.NOISE||status==ChunkStatus.CARVERS)radius=0;
            else if(status==ChunkStatus.SURFACE||status==ChunkStatus.FEATURES)radius=1;
        }
        var pos=chunk.getPos();
        for(int dx=-Math.max(radius,writeRadius);dx<=Math.max(radius,writeRadius);dx++)for(int dz=-Math.max(radius,writeRadius);dz<=Math.max(radius,writeRadius);dz++) {
            var token=new RegionExecutor.Token(context.level(),ChunkPos.pack(pos.x()+dx,pos.z()+dz));
            if(Math.max(Math.abs(dx),Math.abs(dz))<=writeRadius)writes.add(token);else reads.add(token);
        }
        // Audited native decorations without structure references cannot enter a
        // StructureStart or its mutable pieces/selectors. The C2ME local-property
        // and template-palette fixes protect the remaining shared provider caches.
        // Retain the full 3x3 spatial ownership and ordered dependency graph.
        boolean naturalFeature=ordered&&status==ChunkStatus.FEATURES
            &&step==ChunkPyramid.GENERATION_PYRAMID.getStepTo(status)&&task==step.task()
            &&chunk.getAllReferences().isEmpty()&&!net.minecraft.SharedConstants.DEBUG_FEATURE_COUNT;
        if(naturalFeature)naturalFeatures.increment();
        // Structured stages still serialize until their shared mutable pieces and
        // static structure factories have separately verified thread-safety fixes.
        var sharedProviders=new RegionExecutor.Token(SHARED_STRUCTURE_STATE,0);
        var structures=new RegionExecutor.Token(new StructureScope(context.level()),0);
        if(status==ChunkStatus.NOISE||status==ChunkStatus.BIOMES||status==ChunkStatus.SURFACE||status==ChunkStatus.CARVERS) {
            // References are fixed before BIOMES. With no references, Beardifier
            // cannot touch any mutable structure piece. Retain the spatial locks,
            // carver-biome publication guard and all native dependency futures, but
            // do not wait for unrelated structure builders/features across the world.
            // Chunks referencing structures still wait for writers in their own
            // world. Other worlds cannot mutate their StructureStart/piece objects.
            if(ordered&&!chunk.getAllReferences().isEmpty())reads.add(structures);
        } else if(!naturalFeature&&status!=ChunkStatus.INITIALIZE_LIGHT&&status!=ChunkStatus.LIGHT&&status!=ChunkStatus.FULL) {
            writes.add(structures);
            // Retain global serialization between writers: vanilla providers and
            // structure factories can contain shared mutable/static state.
            writes.add(sharedProviders);
        }
        var holder=cache.get(pos.x(),pos.z());
        int initialPriority=holder.getQueueLevel();
        java.util.function.IntSupplier nativePriority=holder instanceof QueuedGenerationPriority queuedPriority
            ?queuedPriority::abto$queuePriority:()->initialPriority;
        java.util.function.IntSupplier priority=()->Math.min(nativePriority.getAsInt(),
            WorldgenPriorities.priority(context.level(),pos.x(),pos.z(),status));
        submitted.increment();long queued=System.nanoTime();
        return pool.submit(priority,reads,writes,()->{
            Measurements.generationStage(context,step,"scheduler_queue",queued);
            long started=System.nanoTime();
            if(naturalFeature)activeFeatures.compute(context.level(),(level,count)->{
                int active=count==null?1:count+1;peakFeatures.accumulateAndGet(active,Math::max);return active;
            });
            CompletableFuture<ChunkAccess> result;
            try{
                // Only the unlit, transient predictor can end here. All lower-ranked
                // neighbors and spatial leases have already been acquired as usual.
                if(DEFER_LIGHT&&pristine&&context.generator() instanceof ReliefGenerator
                        &&context.level().getServer() instanceof com.abto.minecraft.generation.MemoryServer memory&&memory.pristineOnly()
                        &&step==ChunkPyramid.GENERATION_PYRAMID.getStepTo(status)&&task==step.task()
                        &&chunk instanceof ProtoChunk proto&&!(chunk instanceof ImposterProtoChunk)){
                    proto.setLightEngine(context.lightEngine());
                    result=CompletableFuture.completedFuture(chunk);
                }else result=task.doWork(context,step,cache,chunk);
            }
            finally{if(naturalFeature)activeFeatures.compute(context.level(),(level,count)->count==1?null:count-1);}
            result.whenComplete((value,error)->Measurements.generationStage(context,step,"native_service",started));
            // Keep the admitted stage/footprint until its optional baseline bytes
            // are encoded. Codec futures progress independently; no thread waits.
            // Asynchronous ownership has its own bound. The CPU execution slot
            // can be reused without releasing the footprint or dropping a copy.
            return observe(result,context,pristine);
        });
    }
    private static CompletableFuture<ChunkAccess> observe(CompletableFuture<ChunkAccess> stage,WorldGenContext context,boolean pristine){
        if(!pristine)return stage;
        return stage.thenCompose(value->{
            var observer=pristineObserver;
            return observer==null?CompletableFuture.completedFuture(value):observer.apply(context.level(),value).thenApply(ignored->value);
        });
    }
    public static boolean compatible(){return executor!=null;}
}

package com.abto.gametest;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.ChunkSnapshots;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Exercise the real target -> pipeline -> wave -> queued light/capture path.
 * Source and decoration workers may finish while the capture worker is gated.
 * Changing a caller after both captures are queued must reorder those jobs. */
final class NativeFeaturePriorityTest {
    static void run(ServerLevel level){
        for(int mode=0;mode<4;mode++)scenario(level,mode);
        System.out.println("ABTO_NATIVE_FEATURE_STAGE_PRIORITY_PASS scenarios=4 promoted=true demoted=true urgent_subscriber_withdrawn=true cancelled_neighbor=true queued_capture_reordered=true compact_bases=true field_comparisons=7 remaining_owned_tickets=0");
    }
    private static void scenario(ServerLevel level,int mode){
        var a=new ChunkPos(98304+mode*16,98304);var b=new ChunkPos(a.x()+1,a.z());
        var bases=new NativeFeatureBases(level,56);var proceed=new CompletableFuture<Void>();var entered=new CompletableFuture<Void>();
        var results=new HashMap<ChunkPos,ChunkSnapshots.Installable>();
        try(var generation=new RegionExecutor(1,"abto-priority-capture");var sourceWorkers=new RegionExecutor(2,"abto-priority-source");var mergeWorkers=new RegionExecutor(1,"abto-priority-merge");var codec=Executors.newSingleThreadExecutor();
            var sources=new NativeFeatureSources(bases.context(),level.getSeed(),30,sourceWorkers,true);
            var merges=new NativeFeatureDecorations(bases.context(),sources,12,mergeWorkers)){
            var delegate=NativeFeatureWorkExecutor.of(generation);var queued=new CompletableFuture<Void>();var submitted=new AtomicInteger();
            var gate=delegate.submit(()->{entered.complete(null);await(proceed);return null;});await(entered);
            var monitored=new NativeFeatureWorkExecutor(){
                public <T>CompletableFuture<T> submit(IntSupplier priority,Supplier<T> work){
                    var future=delegate.submit(priority,work);if(submitted.incrementAndGet()==2)queued.complete(null);return future;
                }
                public void refreshPriorities(){delegate.refreshPriorities();}
            };
            try(var targets=new NativeFeatureTargets(2,new NativeFeaturePipeline(bases,sources,merges,monitored,codec))){
                var first=targets.request(a,mode==2?20:0);var second=targets.request(b,10);
                var urgent=mode==2?targets.request(a,-5):null;
                var completed=new LinkedBlockingQueue<ChunkPos>();
                first.result().thenAccept(v->completed.add(a));second.result().thenAccept(v->completed.add(b));
                try{
                    await(queued);
                    if(submitted.get()!=2||generation.pendingCount()!=2||first.result().isDone()||second.result().isDone())throw new AssertionError("capture fixture did not queue both targets");
                    switch(mode){
                        case 0 -> second.priority(-10);
                        case 1 -> first.priority(20);
                        case 2 -> urgent.close();
                        case 3 -> first.close();
                    }
                    proceed.complete(null);await(gate);
                    if(!b.equals(take(completed)))throw new AssertionError("already queued capture ignored updated priority, mode="+mode);
                    results.put(b,await(second.result()));
                    if(mode!=3)results.put(a,await(first.result()));
                    else if(!first.result().isCancelled())throw new AssertionError("cancelled subscriber completed");
                    await(first.released());await(second.released());
                    if(urgent!=null&&!urgent.result().isCancelled())throw new AssertionError("withdrawn urgent subscriber completed");
                    if(targets.starts()!=2||bases.requests()!=56||sources.sourceBodies()!=30||merges.mergeBodies()!=12||targets.liveEntries()!=0||bases.tickets()!=0||sources.liveEntries()!=0||merges.liveEntries()!=0)throw new AssertionError("stage priority changed dependency counts or leaked");
                }finally{
                    proceed.complete(null);targets.close();await(targets.drained());
                    merges.close();await(merges.drained());sources.close();await(sources.drained());await(bases.close());
                }
            }
        }finally{proceed.complete(null);await(bases.close());}
        // Compare actual installed fields to the original wider dependency path.
        for(var item:results.entrySet()){
            var original=new NativeFeatureBases(level,81);var positions=new ArrayList<ChunkPos>();
            for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)positions.add(new ChunkPos(item.getKey().x()+x,item.getKey().z()+z));
            var lease=await(original.acquire(positions));
            try(var workers=Executors.newFixedThreadPool(4)){
                var base=await(lease.ready());
                try(var reference=new NativeFeatureWave(base,level.getSeed(),List.of(item.getKey()),49,workers,workers)){
                    var expected=await(reference.result(item.getKey()));await(reference.released());
                    var report=DeterminismAuditTest.compare(expected.snapshot(),item.getValue().snapshot(),level.registryAccess(),level.getMinY()>>4,level.getHeight()>>4);
                    if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("stage priority corrupted fields "+report);
                }
            }finally{await(lease.release());await(lease.released());await(original.close());}
        }
    }
    private static ChunkPos take(BlockingQueue<ChunkPos> queue){try{var value=queue.poll(30,TimeUnit.SECONDS);if(value==null)throw new AssertionError("capture did not publish");return value;}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}}
    private static <T>T await(CompletableFuture<T> f){try{return f.get(60,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("stage priority future",e);}}
}

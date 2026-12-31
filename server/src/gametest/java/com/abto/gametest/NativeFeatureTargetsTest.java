package com.abto.gametest;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.ChunkSnapshots;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

final class NativeFeatureTargetsTest {
    private static final class Fake implements NativeFeatureTargets.Work {
        final CompletableFuture<ChunkSnapshots.Installable> result=new CompletableFuture<>();
        final CompletableFuture<Void> released=new CompletableFuture<>();
        volatile int priority;volatile boolean cancelled;
        public CompletableFuture<ChunkSnapshots.Installable> result(){return result;}
        public CompletableFuture<Void> released(){return released;}
        public void priority(int value){priority=value;}
        public void cancel(){cancelled=true;result.cancel(false);}
    }
    static void run(ServerLevel level){lifetime();nativePipeline(level);nativeCancellation(level);}
    private static void lifetime(){
        var work=new Fake();var pos=new ChunkPos(0,0);var factoryCalls=new AtomicInteger();
        var scope=new NativeFeatureTargets(1,(p,priority)->{factoryCalls.incrementAndGet();return work;});
        try(var callers=Executors.newFixedThreadPool(8)){
            var start=new CyclicBarrier(8);var futures=new ArrayList<Future<NativeFeatureTargets.Request>>();
            for(int i=0;i<8;i++){int rank=i;futures.add(callers.submit(()->{start.await(10,TimeUnit.SECONDS);return scope.request(pos,rank);}));}
            var requests=new ArrayList<NativeFeatureTargets.Request>();for(var f:futures)try{requests.add(f.get(10,TimeUnit.SECONDS));}catch(Exception e){throw new AssertionError(e);}
            if(scope.starts()!=1||factoryCalls.get()!=1||scope.liveEntries()!=1||work.priority!=0)throw new AssertionError("duplicate target or missing priority");
            reject(()->scope.request(new ChunkPos(1,0),1));
            requests.getFirst().result().cancel(false);
            if(requests.get(1).result().isDone()||work.cancelled||work.priority!=1)throw new AssertionError("individual cancellation poisoned shared work");
            for(int i=1;i<7;i++)requests.get(i).close();requests.getLast().priority(-4);
            if(work.priority!=-4)throw new AssertionError("target priority update lost");
            requests.getLast().priority(9);if(work.priority!=9)throw new AssertionError("priority withdrawal lost");
            var retired=requests.getLast().released();retired.cancel(false);requests.getLast().close();scope.close();
            if(!work.cancelled||scope.liveEntries()!=1||scope.drained().isDone()||requests.getLast().released().isDone())throw new AssertionError("cancelled target retired before work body");
            work.released.complete(null);await(scope.drained());await(requests.getLast().released());
            if(scope.liveEntries()!=0)throw new AssertionError("target leak");reject(()->scope.request(pos,0));
        }finally{work.released.complete(null);scope.close();}
        var works=new ArrayList<Fake>();
        try(var repeats=new NativeFeatureTargets(1,(p,priority)->{var f=new Fake();works.add(f);return f;})){
            var old=repeats.request(pos,4);works.getFirst().result.complete(null);works.getFirst().released.complete(null);await(old.result());await(old.released());
            var next=repeats.request(pos,3);if(repeats.starts()!=2)throw new AssertionError("completed target became history cache");old.close();
            if(works.getLast().cancelled||next.result().isDone())throw new AssertionError("stale request cancelled replacement");
            works.getLast().result.completeExceptionally(new IllegalStateException("injected target failure"));failed(next.result());
            reject(()->repeats.request(new ChunkPos(1,0),0));works.getLast().released.complete(null);await(next.released());
        }
        try(var broken=new NativeFeatureTargets(1,(p,priority)->{throw new RejectedExecutionException("injected dispatch failure");})){
            var r=broken.request(pos,0);failed(r.result());await(r.released());if(broken.liveEntries()!=0)throw new AssertionError("dispatch rejection retained capacity");
        }
        // Completing a result invokes user callbacks that may request another
        // target. There must be no manager monitor around these callbacks.
        var reentrant=new Fake();var second=new Fake();
        try(var callbacks=new NativeFeatureTargets(2,(p,rank)->p.x()==0?reentrant:second)){
            var a=callbacks.request(pos,0);var reentered=new CompletableFuture<NativeFeatureTargets.Request>();
            a.result().whenComplete((v,e)->{
                var task=CompletableFuture.supplyAsync(()->callbacks.request(new ChunkPos(1,0),0));
                reentered.complete(await(task));
            });
            reentrant.result.complete(null);var b=await(reentered);reentrant.released.complete(null);b.close();second.released.complete(null);
        }
        var entered=new CompletableFuture<Void>();var proceed=new CompletableFuture<Void>();var registering=new Fake();
        try(var caller=Executors.newSingleThreadExecutor();var closing=new NativeFeatureTargets(1,(p,rank)->{entered.complete(null);await(proceed);return registering;})){
            var request=CompletableFuture.supplyAsync(()->closing.request(pos,0),caller);await(entered);closing.close();
            if(closing.drained().isDone())throw new AssertionError("factory registration retired early");
            proceed.complete(null);var late=await(request);
            if(!registering.cancelled||!late.result().isCancelled()||closing.drained().isDone())throw new AssertionError("close during registration lost");
            registering.released.complete(null);await(closing.drained());await(late.released());
        }finally{proceed.complete(null);registering.released.complete(null);}
        System.out.println("ABTO_NATIVE_FEATURE_TARGET_LIFETIME_PASS concurrent_requests=8 pipelines=1 priority_inheritance=true cancel_one=true actual_drain_capacity=true release_view_isolated=true fresh_revisit=true stale_handle_isolated=true dispatch_failure=true callbacks_outside_lock=true close_during_registration=true");
    }
    private static void nativePipeline(ServerLevel level){
        var a=new ChunkPos(12288,12288);var b=new ChunkPos(12289,12288);var queue=new LinkedBlockingQueue<Runnable>();
        var bases=new NativeFeatureBases(level,90);
        try(var generation=new ThreadPoolExecutor(4,4,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(128));var codec=Executors.newFixedThreadPool(2);var scheduler=new RegionExecutor(4,"abto-target-sources");
            var sources=new NativeFeatureSources(bases.context(),level.getSeed(),56,scheduler);
            var merges=new NativeFeatureDecorations(bases.context(),sources,12,scheduler);
            var targets=new NativeFeatureTargets(2,new NativeFeaturePipeline(bases,sources,merges,generation,queue::add))){
            var a1=targets.request(a,20);var a2=targets.request(a,10);var a3=targets.request(a,0);var b1=targets.request(b,5);
            reject(()->targets.request(new ChunkPos(12290,12288),4));
            a1.result().cancel(false);a3.priority(-5);
            var first=take(queue);var second=take(queue);
            if(!queue.isEmpty()||targets.starts()!=2||sources.sourceBodies()!=56||bases.copies()!=90)throw new AssertionError("native duplicate pipeline/capacity");
            if(merges.mergeBodies()!=12)throw new AssertionError("target decoration sharing missing");
            // Queue order is not guaranteed by parallel generation. Complete both
            // encoders; compare object identity to prove one full target result.
            onOwner(level,first);onOwner(level,second);var resultA=await(a2.result());var resultB=await(b1.result());
            if(resultA!=await(a3.result())||!a1.result().isCancelled())throw new AssertionError("shared output not isolated");
            await(a2.released());await(b1.released());
            if(targets.liveEntries()!=0||bases.tickets()!=0||bases.liveEntries()!=0||sources.liveEntries()!=0||merges.liveEntries()!=0)throw new AssertionError("whole target did not release its dependencies");
            int previousSources=sources.sourceBodies(),previousCopies=bases.copies(),previousMerges=merges.mergeBodies();
            var revisit=targets.request(a,0);take(queue).run();var again=await(revisit.result());await(revisit.released());
            if(targets.starts()!=3||sources.sourceBodies()!=previousSources+49||bases.copies()!=previousCopies+81)throw new AssertionError("revisit used historical target data");
            if(merges.mergeBodies()!=previousMerges+9||merges.liveEntries()!=0)throw new AssertionError("revisit used historical decorations");
            a2.close();a3.close();b1.close();
            compare(level,resultA,again);
            for(var item:Map.of(a,resultA,b,resultB).entrySet()){
                var lease=await(bases.acquire(positions(item.getKey())));
                try{var base=await(lease.ready());try(var reference=new NativeFeatureWave(base,level.getSeed(),List.of(item.getKey()),49,generation,codec)){
                    compare(level,item.getValue(),await(reference.result(item.getKey())));await(reference.released());
                }}finally{await(lease.release());await(lease.released());}
            }
            var cancelling=targets.request(a,0);var heldEncoding=take(queue);cancelling.close();targets.close();
            if(targets.liveEntries()!=1||cancelling.released().isDone()||bases.tickets()!=81)throw new AssertionError("queued encoding retired early");
            reject(()->targets.request(b,0));onOwner(level,heldEncoding);await(cancelling.released());await(targets.drained());
            try(var wrong=new NativeFeatureSources(new Object(),level.getSeed(),49,scheduler)){
                try{new NativeFeaturePipeline(bases,wrong,generation,codec);throw new AssertionError("different world pipeline accepted");}catch(IllegalArgumentException expected){}
            }
            try(var rejected=new NativeFeatureTargets(1,new NativeFeaturePipeline(bases,sources,r->{throw new RejectedExecutionException("injected merge rejection");},codec))){
                var failure=rejected.request(a,0);failed(failure.result());await(failure.released());
                if(rejected.liveEntries()!=0||bases.tickets()!=0||sources.liveEntries()!=0)throw new AssertionError("rejected merge retained resources");
            }
            sources.close();await(sources.drained());await(bases.close());
            merges.close();await(merges.drained());
            if(bases.tickets()!=0||bases.liveEntries()!=0)throw new AssertionError("native target ticket leak");
            System.out.println("ABTO_NATIVE_FEATURE_TARGET_PIPELINE_PASS callers=4 initial_targets=2 initial_encodes=2 initial_sources=56 initial_base_copies=90 field_comparisons=3 revisit_sources=49 revisit_base_copies=81 remaining_targets=0 remaining_tickets=0 no_history=true owner_completion_order=true queued_encoding_cancel=true wrong_world_rejected=true merge_rejection_cleared=true");
            System.out.println("ABTO_NATIVE_DECORATION_TARGET_PASS targets=2 independent_merges=18 shared_merges=12 revisit_fresh_merges=9 remaining_decorations=0");
        }finally{await(bases.close());}
    }
    private static void nativeCancellation(ServerLevel level){
        var pending=new CompletableFuture<net.minecraft.server.level.ChunkResult<net.minecraft.world.level.chunk.ChunkAccess>>();
        var bases=new NativeFeatureBases(level,81,p->pending);
        try(var generation=Executors.newFixedThreadPool(1);var scheduler=new RegionExecutor(1,"abto-target-cancel");
            var sources=new NativeFeatureSources(bases.context(),level.getSeed(),49,scheduler);
            var targets=new NativeFeatureTargets(1,new NativeFeaturePipeline(bases,sources,generation,generation))){
            var r=targets.request(new ChunkPos(20000,20000),0);
            var barrier=new CompletableFuture<Void>();level.getServer().execute(()->barrier.complete(null));await(barrier);
            if(bases.tickets()!=81)throw new AssertionError("native cancellation fixture did not start");
            r.close();targets.close();var finalBarrier=new CompletableFuture<Void>();level.getServer().execute(()->finalBarrier.complete(null));await(finalBarrier);
            if(targets.drained().isDone()||r.released().isDone()||bases.tickets()!=81)throw new AssertionError("native work abandoned too early");
            pending.completeExceptionally(new IllegalStateException("cancelled native completion"));await(targets.drained());await(r.released());await(bases.close());
            if(bases.tickets()!=0||bases.copies()!=0||sources.sourceBodies()!=0)throw new AssertionError("cancelled target leaked or generated");
        }finally{pending.completeExceptionally(new IllegalStateException("test cleanup"));await(bases.close());}
        System.out.println("ABTO_NATIVE_FEATURE_TARGET_CANCEL_PASS retained_native_tickets=81 waits_for_actual_completion=true cancelled_copies=0 cancelled_sources=0");
    }
    private static void compare(ServerLevel level,ChunkSnapshots.Installable a,ChunkSnapshots.Installable b){var report=DeterminismAuditTest.compare(a.snapshot(),b.snapshot(),level.registryAccess(),level.getMinY()>>4,level.getHeight()>>4);if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("target fields differ "+report);}
    private static void onOwner(ServerLevel level,Runnable action){var f=new CompletableFuture<Void>();level.getServer().execute(()->{try{action.run();f.complete(null);}catch(Throwable e){f.completeExceptionally(e);}});await(f);}
    private static List<ChunkPos> positions(ChunkPos p){var all=new ArrayList<ChunkPos>();for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)all.add(new ChunkPos(p.x()+x,p.z()+z));return all;}
    private static <T>T await(CompletableFuture<T> f){try{return f.get(60,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("target test future",e);}}
    private static void failed(CompletableFuture<?> f){try{f.get(10,TimeUnit.SECONDS);throw new AssertionError("failure swallowed");}catch(ExecutionException|CancellationException expected){}catch(Exception e){throw new AssertionError(e);}}
    private static void reject(Runnable action){try{action.run();throw new AssertionError("capacity accepted");}catch(RejectedExecutionException expected){}}
    private static Runnable take(BlockingQueue<Runnable> q){try{var r=q.poll(30,TimeUnit.SECONDS);if(r==null)throw new AssertionError("encoding not queued");return r;}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}}
}

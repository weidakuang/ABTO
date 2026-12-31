package com.abto.gametest;

import com.abto.core.RegionExecutor;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import net.minecraft.world.level.ChunkPos;

final class NativeFeatureDecorationsTest {
    private static final ChunkPos A=new ChunkPos(0,0),B=new ChunkPos(1,0);
    private static NativeFeaturesPrototype.Target empty(){return new NativeFeaturesPrototype.Target(Map.of(),List.of());}
    private static NativeFeatureDecorations.Prepared ready(Supplier<NativeFeaturesPrototype.Target> work){return new NativeFeatureDecorations.Prepared(CompletableFuture.completedFuture(null),work);}
    static void run(){
        var context=new Object();var order=Collections.synchronizedList(new ArrayList<ChunkPos>());
        for(boolean withdraw:new boolean[]{false,true})try(var scheduler=new RegionExecutor(1,"abto-decoration-priority");var scope=new NativeFeatureDecorations(context,2,scheduler)){
            var gate=new CompletableFuture<Void>();var entered=new CountDownLatch(1);
            var blocker=scheduler.submit(0,Set.of(),Set.of(),()->{entered.countDown();return gate;});latch(entered);order.clear();
            try(var far=scope.acquire(context,Map.of(A,ready(()->{order.add(A);return empty();})),50);
                var middle=scope.acquire(context,Map.of(B,ready(()->{order.add(B);return empty();})),20);
                var near=scope.acquire(context,Map.of(A,ready(()->{throw new AssertionError("duplicate merge");})),0)){
                var a=far.result(A);var b=middle.result(B);var cancelled=near.result(A);cancelled.cancel(false);
                if(a.isDone())throw new AssertionError("cancelled result view poisoned merge");
                if(withdraw)near.close();else near.priority(-10);
                gate.complete(null);await(blocker);await(a);await(b);
                if(!order.equals(withdraw?List.of(B,A):List.of(A,B)))throw new AssertionError("decoration priority order "+order);
                if(scope.mergeBodies()!=2)throw new AssertionError("shared merge ran twice");
            }finally{gate.complete(null);}
            scope.close();await(scope.drained());if(scope.liveEntries()!=0)throw new AssertionError("priority lease retained");
        }
        try(var scheduler=new RegionExecutor(1,"abto-decoration-dependencies");var scope=new NativeFeatureDecorations(context,1,scheduler)){
            var dependency=new CompletableFuture<Void>();var calls=new AtomicInteger();
            var lease=scope.acquire(context,Map.of(A,new NativeFeatureDecorations.Prepared(dependency,()->{calls.incrementAndGet();return empty();})),0);var result=lease.result(A);
            await(scheduler.submit(0,Set.of(),Set.of(),()->CompletableFuture.completedFuture(null)));
            if(result.isDone()||scope.mergeBodies()!=0)throw new AssertionError("dependency wait executed body");
            reject(()->scope.acquire(context,Map.of(A,ready(NativeFeatureDecorationsTest::empty),B,ready(NativeFeatureDecorationsTest::empty)),0));
            if(scope.liveEntries()!=1)throw new AssertionError("partial capacity admission");
            lease.close();reject(()->scope.acquire(context,Map.of(A,ready(NativeFeatureDecorationsTest::empty)),0));
            if(scope.liveEntries()!=1)throw new AssertionError("dependency wait retired early");
            dependency.complete(null);failed(result);
            if(scope.liveEntries()!=0||calls.get()!=0)throw new AssertionError("abandoned merge executed/retained");
            try(var fresh=scope.acquire(context,Map.of(A,ready(()->{calls.incrementAndGet();return empty();})),0)){await(fresh.result(A));}
            if(calls.get()!=1||scope.liveEntries()!=0)throw new AssertionError("fresh merge not regenerated");
            try{scope.acquire(new Object(),Map.of(A,ready(NativeFeatureDecorationsTest::empty)),0);throw new AssertionError("world scope mixed");}catch(IllegalArgumentException expected){}
        }
        var entered=new CountDownLatch(1);var unblock=new CountDownLatch(1);
        try(var scheduler=new RegionExecutor(1,"abto-decoration-running");var scope=new NativeFeatureDecorations(context,1,scheduler)){
            var lease=scope.acquire(context,Map.of(A,ready(()->{entered.countDown();latch(unblock);return empty();})),0);var result=lease.result(A);latch(entered);
            lease.close();scope.close();scope.drained().cancel(false);
            try{if(scope.drained().isDone()||scope.liveEntries()!=1)throw new AssertionError("running merge retired early");}finally{unblock.countDown();}
            await(result);await(scope.drained());if(scope.liveEntries()!=0)throw new AssertionError("running merge retained");
        }finally{unblock.countDown();}
        try(var scheduler=new RegionExecutor(1,"abto-decoration-failure");var scope=new NativeFeatureDecorations(context,1,scheduler)){
            var dependency=CompletableFuture.<Void>failedFuture(new IllegalStateException("dependency failed"));
            try(var lease=scope.acquire(context,Map.of(A,new NativeFeatureDecorations.Prepared(dependency,()->{throw new AssertionError("failed dependency evaluated");})),0)){failed(lease.result(A));}
            if(scope.mergeBodies()!=0||scope.liveEntries()!=0)throw new AssertionError("dependency failure leaked");
            try(var lease=scope.acquire(context,Map.of(A,ready(()->{throw new IllegalStateException("merge failed");})),0)){failed(lease.result(A));}
            scheduler.close();try(var lease=scope.acquire(context,Map.of(A,ready(NativeFeatureDecorationsTest::empty)),0)){failed(lease.result(A));}
            scope.close();await(scope.drained());if(scope.liveEntries()!=0)throw new AssertionError("merge failure/rejection retained");
        }
        var registered=new CountDownLatch(8);var dependency=new CompletableFuture<Void>();
        try(var scheduler=new RegionExecutor(2,"abto-decoration-concurrent");var callers=Executors.newFixedThreadPool(8);var scope=new NativeFeatureDecorations(context,1,scheduler)){
            var tasks=new ArrayList<CompletableFuture<Void>>();
            for(int i=0;i<8;i++){int rank=i;tasks.add(CompletableFuture.runAsync(()->{
                try(var lease=scope.acquire(context,Map.of(A,new NativeFeatureDecorations.Prepared(dependency,NativeFeatureDecorationsTest::empty)),rank)){
                    lease.priority(7-rank);registered.countDown();await(lease.result(A));
                }
            },callers));}
            try{latch(registered);}finally{dependency.complete(null);}
            tasks.forEach(NativeFeatureDecorationsTest::await);
            if(scope.mergeBodies()!=1||scope.liveEntries()!=0)throw new AssertionError("concurrent decorations duplicated/retained");
        }finally{dependency.complete(null);}
        System.out.println("ABTO_NATIVE_DECORATION_LIFETIME_PASS dynamic_priority=true urgent_withdrawal=true result_cancel_isolated=true dependency_wait_worker_free=true capacity_atomic=true abandoned_rejoin_rejected=true fresh_revisit=true actual_body_retirement=true world_scope=true dependency_failure=true merge_failure=true executor_rejection=true concurrent_acquire=8");
    }
    static void cancelNeighbor(NativeFeaturesPrototype.Base base,int x,int z,long seed){
        var a=new ChunkPos(x,z);var b=new ChunkPos(x+1,z);var gate=new CompletableFuture<Void>();var entered=new CountDownLatch(1);
        try(var generation=new ThreadPoolExecutor(4,4,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(128));var codec=Executors.newFixedThreadPool(2);
            var scheduler=new RegionExecutor(1,"abto-decoration-neighbor");
            var sources=new NativeFeatureSources(base,seed,56,scheduler);var merges=new NativeFeatureDecorations(base.context(),sources,12,scheduler)){
            var blocker=scheduler.submit(0,Set.of(),Set.of(),()->{entered.countDown();return gate;});latch(entered);
            try(var wa=new NativeFeatureWave(base,List.of(a),49,generation,codec,sources,merges,20);
                var wb=new NativeFeatureWave(base,List.of(b),49,generation,codec,sources,merges,10)){
                wa.close();if(wa.released().isDone())throw new AssertionError("cancelled neighbor retired before dependencies");
                gate.complete(null);await(blocker);failed(wa.result(a));var actual=await(wb.result(b));await(wa.released());await(wb.released());
                if(merges.mergeBodies()!=9||sources.sourceBodies()!=49||merges.liveEntries()!=0||sources.liveEntries()!=0)throw new AssertionError("cancelled neighbor damaged/duplicated shared dependencies "+merges.mergeBodies()+"/"+sources.sourceBodies());
                try(var reference=new NativeFeatureWave(base,seed,List.of(b),49,generation,codec)){
                    var expected=await(reference.result(b));await(reference.released());
                    var report=DeterminismAuditTest.compare(expected.snapshot(),actual.snapshot(),base.registries(),base.minY()>>4,base.height()>>4);
                    if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("surviving neighbor fields changed "+report);
                }
            }
            try(var limited=new NativeFeatureDecorations(base.context(),sources,8,scheduler);
                var rejected=new NativeFeatureWave(base,List.of(a),49,generation,codec,sources,limited,0)){
                failed(rejected.result(a));await(rejected.released());
                if(limited.mergeBodies()!=0||limited.liveEntries()!=0||sources.liveEntries()!=0)throw new AssertionError("decoration admission failure leaked source leases");
            }
            try(var wrongSeed=new NativeFeatureSources(base,seed^1,49,scheduler)){
                try{new NativeFeatureWave(base,List.of(a),49,generation,codec,wrongSeed,merges,0);throw new AssertionError("different source generator shared decorations");}catch(IllegalArgumentException expected){}
                if(wrongSeed.sourceBodies()!=0||wrongSeed.liveEntries()!=0)throw new AssertionError("wrong source generator did work before rejection");
            }
        }finally{gate.complete(null);}
        System.out.println("ABTO_NATIVE_DECORATION_NEIGHBOR_PASS cancelled_before_sources=true surviving_sources=49 surviving_merges=9 independent_fields=true decoration_capacity_rejection_cleared=true source_generator_identity=true");
    }
    private static void reject(Runnable action){try{action.run();throw new AssertionError("capacity accepted");}catch(RejectedExecutionException expected){}}
    private static <T>T await(CompletableFuture<T> f){try{return f.get(30,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("decoration completion",e);}}
    private static void failed(CompletableFuture<?> f){try{f.get(30,TimeUnit.SECONDS);throw new AssertionError("failure swallowed");}catch(ExecutionException|CancellationException expected){}catch(Exception e){throw new AssertionError(e);}}
    private static void latch(CountDownLatch latch){try{if(!latch.await(15,TimeUnit.SECONDS))throw new AssertionError("latch timeout");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}}
}

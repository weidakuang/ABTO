package com.abto.gametest;

import com.abto.core.RegionExecutor;
import com.abto.core.Snapshot;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.level.ChunkPos;

/** Overlapping real feature requests, with reference-counted retirement and
 * queued priority inheritance. Field comparisons use the independent decoder.
 */
final class NativeFeatureRollingTest {
    static void run(NativeFeaturesPrototype.Base base,int cx,int cz,long seed){
        var roots=List.of(new ChunkPos(cx-1,cz),new ChunkPos(cx,cz),new ChunkPos(cx+1,cz));
        var reference=new HashMap<ChunkPos,Snapshot>();
        try(var gen=new ThreadPoolExecutor(4,4,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(128));
            var codec=new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(16));
            var sourceWorkers=new RegionExecutor(4,"abto-rolling-sources");
            var scope=new NativeFeatureSources(base,seed,56,sourceWorkers)){
            var alien=new NativeFeaturesPrototype.Base(base.chunks(),base.minY(),base.height(),base.registries(),base.skylight());
            try{new NativeFeatureWave(alien,List.of(roots.getFirst()),49,gen,codec,scope,0);throw new AssertionError("cross-world source scope accepted");}
            catch(IllegalArgumentException expected){}
            if(scope.sourceBodies()!=0||scope.liveEntries()!=0)throw new AssertionError("cross-world rejection admitted work");
            int independent=0;
            for(var root:roots)try(var wave=new NativeFeatureWave(base,seed,List.of(root),49,gen,codec)){
                reference.put(root,await(wave.result(root)).snapshot());await(wave.released());independent+=wave.sourceBodies();
            }
            var encoding=new LinkedBlockingQueue<Runnable>();Executor held=encoding::add;
            try(var a=new NativeFeatureWave(base,List.of(roots.get(0)),49,gen,held,scope,40)){
                Runnable finishA=take(encoding);
                a.released().cancel(false);
                if(a.released().isDone())throw new AssertionError("consumer cancellation forged retirement");
                if(scope.liveEntries()!=49)throw new AssertionError("first active wave residency");
                try(var b=new NativeFeatureWave(base,List.of(roots.get(1)),49,gen,held,scope,20)){
                    Runnable finishB=take(encoding);finishA.run();
                    compare(base,reference.get(roots.get(0)),await(a.result(roots.get(0))).snapshot());await(a.released());
                    if(scope.liveEntries()!=49)throw new AssertionError("retired fringe survived first wave");
                    try(var c=new NativeFeatureWave(base,List.of(roots.get(2)),49,gen,held,scope,0)){
                        Runnable finishC=take(encoding);finishB.run();
                        compare(base,reference.get(roots.get(1)),await(b.result(roots.get(1))).snapshot());await(b.released());
                        if(scope.liveEntries()!=49)throw new AssertionError("retired fringe survived second wave");
                        finishC.run();compare(base,reference.get(roots.get(2)),await(c.result(roots.get(2))).snapshot());await(c.released());
                    }
                }
            }
            if(independent!=147||scope.sourceBodies()!=63||scope.liveEntries()!=0)throw new AssertionError("rolling work count or retirement: "+independent+"/"+scope.sourceBodies()+"/"+scope.liveEntries());
            // After the last request retires, revisiting the same root must do
            // fresh work. No secretly retained completed-result history.
            try(var revisit=new NativeFeatureWave(base,List.of(roots.getFirst()),49,gen,codec,scope,0)){
                compare(base,reference.get(roots.getFirst()),await(revisit.result(roots.getFirst())).snapshot());await(revisit.released());
            }
            if(scope.sourceBodies()!=112||scope.liveEntries()!=0)throw new AssertionError("history retained or new request leaked");
            scope.close();await(scope.drained());
        }
        lifecycle();
        System.out.println("ABTO_NATIVE_FEATURE_ROLLING_PASS targets=3 independent_sources=147 rolling_sources=63 max_live_sources=56 field_comparisons=4 world_scope_isolated=true revisit_fresh_sources=49 released_entries=0 excludes_base_generation_network_render=true");
    }
    private static void lifecycle(){
        var a=new ChunkPos(1,1);var b=new ChunkPos(2,1);var c=new ChunkPos(3,1);
        var order=new CopyOnWriteArrayList<ChunkPos>();
        // Hold the only ownership slot, so priority updates happen while both
        // jobs are queued. Shared urgent users must reprioritize the old job.
        try(var scheduler=new RegionExecutor(1,"abto-rolling-priority");var scope=new NativeFeatureSources(2,scheduler,p->{order.add(p);return empty();})){
            var gate=new CompletableFuture<Void>();var admitted=new CountDownLatch(1);
            var blocker=scheduler.submit(0,Set.of(),Set.of(),()->{admitted.countDown();return gate;});latch(admitted);
            try(var far=scope.acquire(List.of(a),50);var middle=scope.acquire(List.of(b),20);var near=scope.acquire(List.of(a),40)){
                var fa=far.result(a);var fb=middle.result(b);var cancelledView=near.result(a);cancelledView.cancel(false);
                near.priority(0);
                try{scope.acquire(List.of(a,c),0);throw new AssertionError("capacity admitted partial batch");}catch(RejectedExecutionException expected){}
                if(scope.liveEntries()!=2||scope.sourceBodies()!=0)throw new AssertionError("queued/limit mutation");
                gate.complete(null);await(blocker);await(fa);await(fb);
                if(!order.equals(List.of(a,b))||scope.sourceBodies()!=2)throw new AssertionError("priority or shared cancellation: "+order);
            }finally{gate.complete(null);}
            if(scope.liveEntries()!=0)throw new AssertionError("shared leases retained");scope.close();await(scope.drained());
        }
        // Dropping the urgent subscriber restores the remaining low priority.
        order.clear();
        try(var scheduler=new RegionExecutor(1,"abto-rolling-withdraw");var scope=new NativeFeatureSources(2,scheduler,p->{order.add(p);return empty();})){
            var gate=new CompletableFuture<Void>();var entered=new CountDownLatch(1);
            var blocker=scheduler.submit(0,Set.of(),Set.of(),()->{entered.countDown();return gate;});latch(entered);
            try(var far=scope.acquire(List.of(a),50);var middle=scope.acquire(List.of(b),20);var near=scope.acquire(List.of(a),0)){
                var fa=far.result(a);var fb=middle.result(b);near.close();gate.complete(null);await(blocker);await(fa);await(fb);
                if(!order.equals(List.of(b,a)))throw new AssertionError("priority did not recover after urgent user left");
            }finally{gate.complete(null);}
            scope.close();await(scope.drained());
        }
        // Last subscriber leaves before the queued body starts. The result
        // view settles, but no native source function should run.
        try(var scheduler=new RegionExecutor(1,"abto-rolling-cancel");var scope=new NativeFeatureSources(1,scheduler,p->{throw new AssertionError("abandoned source body ran");})){
            var gate=new CompletableFuture<Void>();var entered=new CountDownLatch(1);
            var blocker=scheduler.submit(0,Set.of(),Set.of(),()->{entered.countDown();return gate;});latch(entered);
            var lease=scope.acquire(List.of(a),0);var f=lease.result(a);lease.close();scope.close();
            if(scope.drained().isDone())throw new AssertionError("queued body retired before scheduler settled");
            gate.complete(null);await(blocker);failed(f);await(scope.drained());
            if(scope.liveEntries()!=0||scope.sourceBodies()!=0)throw new AssertionError("abandoned source retained/generated");
        }
        // Reacquisition while an ownerless native body is running must share
        // that body. Close cannot publish drained before the body actually exits.
        var entered=new CountDownLatch(1);var unblock=new CountDownLatch(1);var calls=new AtomicInteger();
        try(var scheduler=new RegionExecutor(1,"abto-rolling-running");var scope=new NativeFeatureSources(1,scheduler,p->{calls.incrementAndGet();entered.countDown();latch(unblock);return empty();})){
            var first=scope.acquire(List.of(a),20);var f1=first.result(a);latch(entered);first.close();
            var second=scope.acquire(List.of(a),0);var f2=second.result(a);second.close();scope.close();
            try{if(scope.drained().isDone())throw new AssertionError("running source released early");}finally{unblock.countDown();}
            await(f1);await(f2);await(scope.drained());
            if(calls.get()!=1||scope.liveEntries()!=0)throw new AssertionError("running source duplicated/leaked");
        }finally{unblock.countDown();}
        try(var scheduler=new RegionExecutor(1,"abto-rolling-failure");var scope=new NativeFeatureSources(1,scheduler,p->{throw new IllegalStateException("injected source error");})){
            try(var one=scope.acquire(List.of(a),0);var two=scope.acquire(List.of(a),0)){failed(one.result(a));failed(two.result(a));}
            if(scope.liveEntries()!=0||scope.sourceBodies()!=1)throw new AssertionError("shared failure leaked/duplicated");
            scheduler.close();try(var rejected=scope.acquire(List.of(a),0)){failed(rejected.result(a));}
            scope.close();await(scope.drained());if(scope.liveEntries()!=0)throw new AssertionError("scheduler rejection leaked");
        }
        // Concurrent request registration must create only one native body.
        var registered=new CountDownLatch(8);var nativeStarted=new CountDownLatch(1);var nativeExit=new CountDownLatch(1);
        try(var scheduler=new RegionExecutor(2,"abto-rolling-concurrent");
            var callers=Executors.newFixedThreadPool(8);
            var scope=new NativeFeatureSources(1,scheduler,p->{nativeStarted.countDown();latch(nativeExit);return empty();})){
            var requests=new ArrayList<CompletableFuture<Void>>();
            for(int i=0;i<8;i++){int priority=i;requests.add(CompletableFuture.runAsync(()->{
                try(var lease=scope.acquire(List.of(a),priority)){
                    var result=lease.result(a);lease.priority(7-priority);registered.countDown();await(result);
                }
            },callers));}
            try{latch(registered);latch(nativeStarted);if(scope.sourceBodies()!=1)throw new AssertionError("concurrent acquire duplicated source");}
            finally{nativeExit.countDown();}
            requests.forEach(NativeFeatureRollingTest::await);
            scope.drained().cancel(false);scope.close();await(scope.drained());
            if(scope.sourceBodies()!=1||scope.liveEntries()!=0)throw new AssertionError("concurrent lifetime leak");
        }finally{nativeExit.countDown();}
        System.out.println("ABTO_NATIVE_FEATURE_ROLLING_LIFETIME_PASS shared_priority=true urgent_withdrawal=true capacity_atomic=true cancel_view_isolated=true abandoned_skipped=true reacquire_running=true source_failure=true executor_rejection=true actual_completion_retirement=true concurrent_acquire=true release_view_isolated=true");
    }
    private static NativeFeaturesPrototype.Result empty(){return new NativeFeaturesPrototype.Result(Map.of(),List.of(),0,0,0,0);}
    private static void compare(NativeFeaturesPrototype.Base base,Snapshot a,Snapshot b){
        var report=DeterminismAuditTest.compare(a,b,base.registries(),base.minY()>>4,base.height()>>4);
        if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("rolling fields changed: "+report);
    }
    private static Runnable take(BlockingQueue<Runnable> queue){try{var r=queue.poll(30,TimeUnit.SECONDS);if(r==null)throw new AssertionError("encoding not reached");return r;}catch(InterruptedException error){Thread.currentThread().interrupt();throw new AssertionError(error);}}
    private static <T>T await(CompletableFuture<T> future){try{return future.get(60,TimeUnit.SECONDS);}catch(Exception error){throw new AssertionError("rolling completion",error);}}
    private static void failed(CompletableFuture<?> future){try{future.get(30,TimeUnit.SECONDS);throw new AssertionError("failure swallowed");}catch(ExecutionException|CancellationException expected){}catch(Exception error){throw new AssertionError(error);}}
    private static void latch(CountDownLatch latch){try{if(!latch.await(15,TimeUnit.SECONDS))throw new AssertionError("latch timeout");}catch(InterruptedException error){Thread.currentThread().interrupt();throw new AssertionError(error);}}
}

package com.abto.gametest;

import com.abto.core.RegionExecutor;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.level.ChunkPos;

/** Pending native bases must not make another active target's source expire. */
final class NativeFeatureReservationTest {
    private static NativeFeaturesPrototype.Result value(){return new NativeFeaturesPrototype.Result(Map.of(),List.of(),0,0,0,0);}
    static void run(){
        var p=new ChunkPos(1,1);var bodies=new AtomicInteger();
        try(var scheduler=new RegionExecutor(2,"abto-reservation-lifetime");var sources=new NativeFeatureSources(1,scheduler,pos->{bodies.incrementAndGet();return value();})){
            var pending=sources.reserve(List.of(p),0);var observed=pending.result(p);
            if(observed.isDone()||sources.sourceBodies()!=0||scheduler.pendingCount()!=0||scheduler.activeCount()!=0)throw new AssertionError("reservation generated or took a CPU/ownership slot");
            reject(()->sources.reserve(List.of(new ChunkPos(2,2)),0));
            NativeFeaturesPrototype.Result original;
            try(var ready=sources.acquire(List.of(p),10)){original=await(ready.result(p));}
            if(await(observed)!=original||sources.liveEntries()!=1)throw new AssertionError("pending target did not retain completed dependency");
            try(var callers=Executors.newFixedThreadPool(8)){
                var jobs=new ArrayList<CompletableFuture<?>>();
                for(int i=0;i<8;i++)jobs.add(CompletableFuture.runAsync(()->{try(var ready=sources.acquire(List.of(p),10)){if(await(ready.result(p))!=original)throw new AssertionError("source was recomputed across pending base gap");}},callers));
                await(CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new)));
            }
            if(bodies.get()!=1)throw new AssertionError("reservation duplicate source work");
            pending.close();if(sources.liveEntries()!=0)throw new AssertionError("last target retained history");
            try(var revisit=sources.acquire(List.of(p),0)){await(revisit.result(p));}
            if(bodies.get()!=2||sources.liveEntries()!=0)throw new AssertionError("revisit did not start fresh");
            var neverReady=sources.reserve(List.of(p),0);var cancelled=neverReady.result(p);sources.close();
            if(sources.drained().isDone())throw new AssertionError("closed live reservation prematurely drained");
            neverReady.close();failed(cancelled);await(sources.drained());
            if(sources.sourceBodies()!=2||sources.liveEntries()!=0)throw new AssertionError("unstarted reservation leaked or ran");
        }
        priority(false);priority(true);
        System.out.println("ABTO_NATIVE_FEATURE_RESERVATION_PASS pending_base_gap_shared=true concurrent_callers=8 no_worker_while_pending=true capacity_bounded=true priority_and_withdrawal=true unstarted_cancel_drained=true no_history=true");
    }
    private static void priority(boolean withdraw){
        var gate=new CompletableFuture<Void>();var entered=new CompletableFuture<Void>();var order=new CopyOnWriteArrayList<ChunkPos>();
        var a=new ChunkPos(3,3);var b=new ChunkPos(4,4);
        try(var scheduler=new RegionExecutor(1,"abto-reservation-priority");var sources=new NativeFeatureSources(2,scheduler,p->{order.add(p);return value();})){
            scheduler.submit(0,Set.of(),Set.of(),()->{entered.complete(null);return gate;});await(entered);
            try(var intent=sources.reserve(List.of(a),-100);var readyA=sources.acquire(List.of(a),50);var readyB=sources.acquire(List.of(b),0)){
                if(withdraw)intent.close();gate.complete(null);await(readyA.result(a));await(readyB.result(b));
                if(!order.equals(withdraw?List.of(b,a):List.of(a,b)))throw new AssertionError("reservation priority not inherited/withdrawn "+order);
            }
            if(sources.liveEntries()!=0)throw new AssertionError("reservation priority scope leaked");
        }finally{gate.complete(null);}
    }
    private static void reject(Runnable action){try{action.run();throw new AssertionError("reservation capacity exceeded");}catch(RejectedExecutionException expected){}}
    private static void failed(CompletableFuture<?> f){try{f.get(10,TimeUnit.SECONDS);throw new AssertionError("cancelled reservation succeeded");}catch(ExecutionException|CancellationException expected){}catch(Exception e){throw new AssertionError(e);}}
    private static <T>T await(CompletableFuture<T> f){try{return f.get(10,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError(e);}}
}

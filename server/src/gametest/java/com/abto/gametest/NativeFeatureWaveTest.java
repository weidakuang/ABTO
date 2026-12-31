package com.abto.gametest;

import com.abto.core.Snapshot;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.level.ChunkPos;

/** Same-rule work-count/timing comparison, plus controlled retirement failures. */
final class NativeFeatureWaveTest {
    private record Run(Map<ChunkPos,Snapshot> snapshots,int bodies,int peak,long nanos){}
    private static ThreadPoolExecutor pool(int threads,int capacity,String name){
        return new ThreadPoolExecutor(threads,threads,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(capacity),r->new Thread(r,name));
    }
    static void run(NativeFeaturesPrototype.Base base,int cx,int cz,long seed){
        var roots=new ArrayList<ChunkPos>();for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)roots.add(new ChunkPos(cx+x,cz+z));
        roots.sort(Comparator.comparingInt(p->Math.abs(p.x()-cx)+Math.abs(p.z()-cz)));
        long[] independent=new long[3],shared=new long[3];int comparisons=0,peak=0;
        try(var generation=pool(4,128,"abto-feature-wave-generation");var encoding=pool(2,16,"abto-feature-wave-encoding")){
            // Fixture preparation warmed native features, but warm this DAG and
            // encoding once before the alternating measurements as well.
            execute(base,seed,roots,generation,encoding,true);
            for(int round=0;round<3;round++){
                Run a,b;
                if((round&1)==0){a=execute(base,seed,roots,generation,encoding,false);b=execute(base,seed,roots,generation,encoding,true);}
                else{b=execute(base,seed,roots,generation,encoding,true);a=execute(base,seed,roots,generation,encoding,false);}
                if(a.bodies()!=441||b.bodies()!=81)throw new AssertionError("source body count independent="+a.bodies()+" shared="+b.bodies());
                independent[round]=a.nanos();shared[round]=b.nanos();peak=Math.max(peak,b.peak());
                for(var root:roots){
                    var report=DeterminismAuditTest.compare(a.snapshots().get(root),b.snapshots().get(root),base.registries(),base.minY()>>4,base.height()>>4);
                    if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("shared wave changed fields: "+report);comparisons++;
                }
            }
            if(peak<2||peak>4)throw new AssertionError("generation executor concurrency not exercised: "+peak);
            lifecycle(base,roots,generation,encoding);
        }
        Arrays.sort(independent);Arrays.sort(shared);
        System.out.println("ABTO_NATIVE_FEATURE_WAVE_PASS roots=9 independent_sources=441 shared_sources=81 rounds=3 field_comparisons="+comparisons+" generation_peak="+peak+" independent_median_ms="+independent[1]/1e6+" shared_median_ms="+shared[1]/1e6+" same_feature_rules=true temporary_wave_only=true");
    }
    private static Run execute(NativeFeaturesPrototype.Base base,long seed,List<ChunkPos> roots,Executor gen,Executor codec,boolean shared){
        long start=System.nanoTime();int bodies=0,peak=0;var snapshots=new LinkedHashMap<ChunkPos,Snapshot>();
        var groups=shared?List.of(roots):roots.stream().map(List::of).toList();
        for(var group:groups)try(var wave=new NativeFeatureWave(base,seed,group,81,gen,codec)){
            for(var p:group)snapshots.put(p,await(wave.result(p)).snapshot());
            await(wave.released());if(wave.liveEntries()!=0)throw new AssertionError("completed dependencies retained");
            bodies+=wave.sourceBodies();peak=Math.max(peak,wave.peakSources());
        }
        return new Run(snapshots,bodies,peak,System.nanoTime()-start);
    }
    private static NativeFeaturesPrototype.Result empty(){return new NativeFeaturesPrototype.Result(Map.of(),List.of(),0,0,0,0);}
    private static void lifecycle(NativeFeaturesPrototype.Base base,List<ChunkPos> roots,Executor gen,Executor codec){
        // Limit rejection must happen before any native source body is admitted.
        var calls=new AtomicInteger();
        try(var limited=new NativeFeatureWave(base,roots,80,gen,codec,p->{calls.incrementAndGet();return empty();})){
            failed(limited.result(roots.getFirst()));await(limited.released());if(calls.get()!=0||limited.liveEntries()!=0)throw new AssertionError("limit admitted work");
        }
        // Deterministic queued cancellation: public views are separate from the
        // internal task completion handles. Queued tasks still drain to release.
        var pending=new ArrayDeque<Runnable>();Executor manual=pending::addLast;
        try(var cancelled=new NativeFeatureWave(base,roots,81,manual,manual,p->{calls.incrementAndGet();return empty();})){
            for(var p:roots)cancelled.result(p).cancel(false);
            if(cancelled.released().isDone())throw new AssertionError("queued work released before drain");
            while(!pending.isEmpty())pending.removeFirst().run();await(cancelled.released());
            if(cancelled.sourceBodies()!=0||cancelled.liveEntries()!=0)throw new AssertionError("cancelled wave generated or retained sources");
        }
        // One cancelled consumer must not poison shared dependencies needed by
        // its neighbors. No native generation is needed for this ownership test.
        pending.clear();
        try(var isolated=new NativeFeatureWave(base,roots,81,manual,manual,p->empty())){
            isolated.result(roots.getFirst()).cancel(false);
            while(!pending.isEmpty())pending.removeFirst().run();
            for(var p:roots.subList(1,roots.size()))await(isolated.result(p));await(isolated.released());
            if(isolated.liveEntries()!=0)throw new AssertionError("isolated cancellation retained dependencies");
        }
        // Close while a real worker is inside its body: retirement cannot be
        // reported until that body exits, even though public views cancel now.
        var entered=new CountDownLatch(1);var unblock=new CountDownLatch(1);
        try(var blocked=pool(1,128,"abto-feature-wave-retirement");var wave=new NativeFeatureWave(base,roots,81,blocked,codec,p->{
            entered.countDown();latch(unblock);return empty();
        })){
            try{latch(entered);wave.close();if(wave.released().isDone())throw new AssertionError("running body released early");}
            finally{unblock.countDown();}
            await(wave.released());if(wave.liveEntries()!=0||wave.sourceBodies()!=1)throw new AssertionError("close did not drain queued work");
        }
        try(var failure=new NativeFeatureWave(base,roots,81,gen,codec,p->{throw new IllegalStateException("injected source failure");})){
            for(var p:roots)failed(failure.result(p));await(failure.released());if(failure.liveEntries()!=0)throw new AssertionError("failed sources retained");
        }
        // Hold all encoding actions without occupying a generation worker. The
        // generation pool must still accept and finish another calculation.
        var encodeQueue=new ConcurrentLinkedQueue<Runnable>();var encoded=new CountDownLatch(roots.size());
        Executor heldEncoding=r->{encodeQueue.add(r);encoded.countDown();};
        try(var held=new NativeFeatureWave(base,roots,81,gen,heldEncoding,p->empty())){
            try{
                latch(encoded);
                if(held.released().isDone())throw new AssertionError("encoding lifetime ended before encoding");
                if(!await(CompletableFuture.supplyAsync(()->true,gen)))throw new AssertionError("generation workers blocked by encoding");
            }finally{Runnable action;while((action=encodeQueue.poll())!=null)action.run();}
            for(var p:roots)await(held.result(p));await(held.released());
            if(held.liveEntries()!=0)throw new AssertionError("encoding completion retained dependencies");
        }
        Executor rejected=r->{throw new RejectedExecutionException("injected executor refusal");};
        try(var refusal=new NativeFeatureWave(base,roots,81,gen,rejected,p->empty())){
            for(var p:roots)failed(refusal.result(p));await(refusal.released());if(refusal.liveEntries()!=0)throw new AssertionError("codec rejection retained sources");
        }
        try(var refusal=new NativeFeatureWave(base,roots,81,rejected,codec,p->empty())){
            for(var p:roots)failed(refusal.result(p));await(refusal.released());if(refusal.liveEntries()!=0)throw new AssertionError("generation rejection retained sources");
        }
        System.out.println("ABTO_NATIVE_FEATURE_WAVE_LIFETIME_PASS limit=true cancel_one=true cancel_all=true close_running=true source_failure=true executor_rejection=true encoding_does_not_block_generation=true released_entries=0");
    }
    private static <T>T await(CompletableFuture<T> future){try{return future.get(60,TimeUnit.SECONDS);}catch(Exception error){throw new AssertionError("wave completion",error);}}
    private static void failed(CompletableFuture<?> future){try{future.get(60,TimeUnit.SECONDS);throw new AssertionError("injected failure was swallowed");}catch(ExecutionException|CancellationException expected){}catch(Exception error){throw new AssertionError("failure did not settle",error);}}
    private static void latch(CountDownLatch latch){try{if(!latch.await(15,TimeUnit.SECONDS))throw new AssertionError("latch timeout");}catch(InterruptedException error){Thread.currentThread().interrupt();throw new AssertionError(error);}}
}

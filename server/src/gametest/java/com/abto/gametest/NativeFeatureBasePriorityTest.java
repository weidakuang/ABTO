package com.abto.gametest;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.C2meGeneration;
import com.abto.minecraft.WorldgenPriorities;
import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Advisory priority publication and actual production queue refresh, then the
 * target/lease lifetime while native base futures remain deliberately pending. */
final class NativeFeatureBasePriorityTest {
    static void run(ServerLevel level){advisoryQueue(level);leases(level);pipeline(level);}
    private static void advisoryQueue(ServerLevel level){
        var scope=new Object();var a=new ChunkPos(131072,131072);var b=new ChunkPos(131136,131072);
        var gate=new CompletableFuture<Void>();var entered=new CompletableFuture<Void>();
        var token=new RegionExecutor.Token(new Object(),0);var order=new CopyOnWriteArrayList<String>();
        try{
            clean(level,List.of(a,b));
            WorldgenPriorities.updatePrerequisites(scope,level,Map.of(a.pack(),0,b.pack(),10),ChunkStatus.CARVERS);
            await(waitFor(()->score(level,a)==0&&score(level,b)==10));
            if(WorldgenPriorities.priority(level,a.x(),a.z(),ChunkStatus.FEATURES)!=Integer.MAX_VALUE)throw new AssertionError("CARVERS priority advanced to decorations");
            var pool=productionPool();
            var holding=pool.submit(-100,Set.of(),Set.of(token),()->{entered.complete(null);return gate;});await(entered);
            var first=pool.submit(()->score(level,a),Set.of(),Set.of(token),()->{order.add("a");return CompletableFuture.completedFuture(null);});
            var second=pool.submit(()->score(level,b),Set.of(),Set.of(token),()->{order.add("b");return CompletableFuture.completedFuture(null);});
            if(first.isDone()||second.isDone())throw new AssertionError("priority test jobs were not queued");
            WorldgenPriorities.updatePrerequisites(scope,level,Map.of(a.pack(),0,b.pack(),-20),ChunkStatus.CARVERS);
            // Publication precedes the scheduler callback. Inspect its rebuilt
            // cached queue key under the scheduler monitor before opening the gate.
            await(waitFor(()->score(level,b)==-20&&queuedMinimum(pool,token)==-20));
            gate.complete(null);await(holding);await(first);await(second);
            if(!order.equals(List.of("b","a")))throw new AssertionError("native prerequisite change did not reorder production queue "+order);
            var tooMany=new HashMap<Long,Integer>();for(int i=0;i<257;i++)tooMany.put(ChunkPos.pack(i,0),0);
            reject(()->WorldgenPriorities.updatePrerequisites(scope,level,tooMany,ChunkStatus.CARVERS));
            reject(()->WorldgenPriorities.updatePrerequisites(scope,level,Map.of(a.pack(),0),ChunkStatus.EMPTY));
            reject(()->WorldgenPriorities.updatePrerequisites(scope,level,Map.of(ChunkPos.pack(Integer.MAX_VALUE,0),0),ChunkStatus.CARVERS));
            if(score(level,b)!=-20)throw new AssertionError("invalid advisory input changed published scope");
            WorldgenPriorities.remove(scope);await(waitFor(()->score(level,a)==Integer.MAX_VALUE&&score(level,b)==Integer.MAX_VALUE));clean(level,List.of(a,b));
            System.out.println("ABTO_NATIVE_BASE_PRIORITY_QUEUE_PASS carvers_to_noise=true queued_production_jobs_reordered=true no_features_advanced=true no_tickets=true invalid_input_preserves_scope=true");
        }finally{gate.complete(null);WorldgenPriorities.remove(scope);}
    }
    private static void leases(ServerLevel level){
        var pending=new CompletableFuture<ChunkResult<ChunkAccess>>();var bases=new NativeFeatureBases(level,3,p->pending);
        var a=new ChunkPos(132096,132096);var shared=new ChunkPos(132160,132096);var b=new ChunkPos(132224,132096);
        try{
            var first=await(bases.acquire(List.of(a,shared),0));var second=await(bases.acquire(List.of(shared,b),20));
            await(waitFor(()->score(level,a)==0&&score(level,shared)==0&&score(level,b)==20));
            await(first.priority(30));await(waitFor(()->score(level,a)==30&&score(level,shared)==20));
            await(second.release());await(waitFor(()->score(level,shared)==30&&score(level,b)==Integer.MAX_VALUE));
            await(second.priority(-100));if(score(level,shared)!=30)throw new AssertionError("released lease changed shared priority");
            var closing=bases.close();await(waitFor(()->score(level,a)==Integer.MAX_VALUE&&score(level,shared)==Integer.MAX_VALUE));
            if(closing.isDone()||bases.tickets()!=3||first.released().isDone())throw new AssertionError("priority removal retired pending native work");
            pending.completeExceptionally(new IllegalStateException("injected native completion"));await(closing);await(first.released());await(second.released());
            if(bases.tickets()!=0||bases.liveEntries()!=0||bases.copies()!=0)throw new AssertionError("base priority lifetime leaked");
            System.out.println("ABTO_NATIVE_BASE_PRIORITY_LEASE_PASS shared_minimum=true promotion_and_withdrawal=true stale_lease_ignored=true close_removes_priority_before_native_completion=true tickets_wait_for_completion=true remaining=0");
        }finally{pending.completeExceptionally(new IllegalStateException("priority fixture cleanup"));await(bases.close());}
    }
    private static void pipeline(ServerLevel level){
        var pending=new CompletableFuture<ChunkResult<ChunkAccess>>();var bases=new NativeFeatureBases(level,49,p->pending);var root=new ChunkPos(133120,-133120);
        try(var workers=Executors.newFixedThreadPool(2);var scheduler=new RegionExecutor(2,"abto-base-priority-source");
            var sources=new NativeFeatureSources(bases.context(),level.getSeed(),25,scheduler,true);
            var targets=new NativeFeatureTargets(1,new NativeFeaturePipeline(bases,sources,workers,workers))){
            var normal=targets.request(root,20);var urgent=targets.request(root,-5);
            await(waitFor(()->score(level,root)==-5));urgent.close();await(waitFor(()->score(level,root)==20));
            normal.priority(-30);await(waitFor(()->score(level,root)==-30));normal.close();
            await(waitFor(()->score(level,root)==Integer.MAX_VALUE));targets.close();
            if(targets.drained().isDone()||normal.released().isDone()||bases.tickets()!=49)throw new AssertionError("cancelled base pipeline retired before native futures");
            pending.completeExceptionally(new IllegalStateException("cancelled native completion"));await(targets.drained());await(normal.released());await(urgent.released());
            if(targets.starts()!=1||bases.requests()!=49||bases.copies()!=0||sources.sourceBodies()!=0||bases.tickets()!=0)throw new AssertionError("base priority pipeline duplicated or leaked");
            System.out.println("ABTO_NATIVE_BASE_PRIORITY_PIPELINE_PASS duplicate_subscribers=2 native_requests=49 inherited_updates=true cancelled_priority_removed=true no_feature_bodies=true actual_release=true");
        }finally{pending.completeExceptionally(new IllegalStateException("priority pipeline cleanup"));await(bases.close());}
    }
    private static int score(ServerLevel level,ChunkPos p){return WorldgenPriorities.priority(level,p.x(),p.z(),ChunkStatus.NOISE);}
    private static RegionExecutor productionPool(){try{var f=C2meGeneration.class.getDeclaredField("executor");f.setAccessible(true);return Objects.requireNonNull((RegionExecutor)f.get(null));}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    private static int queuedMinimum(RegionExecutor pool,RegionExecutor.Token token){
        try{synchronized(pool){var pending=RegionExecutor.class.getDeclaredField("pending");pending.setAccessible(true);int best=Integer.MAX_VALUE;
            for(var job:(Collection<?>)pending.get(pool)){var writes=job.getClass().getDeclaredField("writes");writes.setAccessible(true);var footprint=writes.get(job);
                var members=footprint.getClass().getDeclaredField("members");members.setAccessible(true);
                var tokens=footprint.getClass().getDeclaredField("tokens");tokens.setAccessible(true);
                var set=(Set<?>)members.get(footprint);if(!set.equals(new HashSet<>(Arrays.asList((Object[])tokens.get(footprint)))))throw new AssertionError("scheduler footprint representations differ");
                if(!set.contains(token))continue;
                var priority=job.getClass().getDeclaredField("priority");priority.setAccessible(true);best=Math.min(best,priority.getInt(job));}return best;}
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static void clean(ServerLevel level,List<ChunkPos> positions){var f=new CompletableFuture<Void>();level.getServer().execute(()->{try{
        var access=(GenerationRequests)level.getChunkSource();for(var p:positions)if(access.abto$visible(p.pack())!=null||!access.abto$tickets().getTickets(p.pack()).isEmpty())throw new AssertionError("advisory priority loaded a chunk");f.complete(null);
    }catch(Throwable e){f.completeExceptionally(e);}});await(f);}
    private static void reject(Runnable action){try{action.run();throw new AssertionError("invalid priority request accepted");}catch(IllegalArgumentException expected){}}
    private static CompletableFuture<Void> waitFor(BooleanSupplier condition){var f=new CompletableFuture<Void>();poll(condition,f,System.nanoTime()+TimeUnit.SECONDS.toNanos(10));return f;}
    private static void poll(BooleanSupplier condition,CompletableFuture<Void> f,long deadline){try{if(condition.getAsBoolean()){f.complete(null);return;}if(System.nanoTime()>deadline){f.completeExceptionally(new AssertionError("base priority timeout"));return;}CompletableFuture.delayedExecutor(10,TimeUnit.MILLISECONDS).execute(()->poll(condition,f,deadline));}catch(Throwable e){f.completeExceptionally(e);}}
    private static <T>T await(CompletableFuture<T> f){try{return f.get(60,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("base priority future",e);}}
}

package com.abto.gametest;

import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.core.*;
import com.abto.minecraft.OrderedGeneration;
import com.mojang.serialization.JsonOps;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

public final class OrderedCancellationTest {
    public static void run(GameTestHelper test) {
        var owner=test.getLevel().getServer();var registry=owner.registryAccess();
        var dims=registry.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions();
        var encoded=WorldGenSettings.CODEC.encodeStart(registry.createSerializationContext(JsonOps.INSTANCE),new WorldGenSettings(new WorldOptions(0,true,false),dims)).getOrThrow();
        for(var dim:encoded.getAsJsonObject().getAsJsonObject("dimensions").asMap().values())
            dim.getAsJsonObject().getAsJsonObject("generator").addProperty("type",OrderTestRules.codec());
        var engine=new MemoryGeneration(encoded.toString(),owner,true,true);
        var requests=new ArrayList<ActiveBatch.Submission<Snapshot>>();
        var done=engine.warmUp().thenCompose(ignored->{
            for(int i=0;i<4;i++)requests.add(engine.request("minecraft:overworld",8+i%2,-8+i/2));
            return waitForDependencies(engine,owner,System.nanoTime()+TimeUnit.SECONDS.toNanos(30));
        }).thenCompose(ignored->{
            for(var request:requests)if(!request.result().cancel(false))throw new AssertionError("ordered fixture did not cancel active work");
            engine.close();
            var releases=requests.stream().map(ActiveBatch.Submission::released).toArray(CompletableFuture[]::new);
            return CompletableFuture.allOf(releases).thenCombine(engine.terminated(),(a,b)->(Void)null);
        }).orTimeout(60,TimeUnit.SECONDS);
        var handled=new java.util.concurrent.atomic.AtomicBoolean();
        test.onEachTick(()->{
            if(!done.isDone()||!handled.compareAndSet(false,true))return;
            try {
                done.join();
                if(OrderedGeneration.activeDependencyPositions()!=0)throw new AssertionError("ordered cancellation leaked dependency tickets");
                if(requests.size()!=4||requests.stream().anyMatch(r->!r.result().isCancelled()))throw new AssertionError("late candidate after cancellation");
                System.out.println("ABTO_ORDERED_CANCEL_PASS requests=4 leases=0");test.succeed();
            }catch(Throwable e){e.printStackTrace();test.fail("ABTO ordered cancellation: "+e);}
            finally{engine.close();}
        });
    }
    private static CompletableFuture<Void> waitForDependencies(MemoryGeneration engine,Executor owner,long deadline) {
        if(engine.worldsOpened()>0&&OrderedGeneration.activeDependencyPositions()>0)return CompletableFuture.completedFuture(null);
        if(System.nanoTime()>deadline)return CompletableFuture.failedFuture(new TimeoutException("fixture never entered ordered generation"));
        return CompletableFuture.runAsync(()->{},CompletableFuture.delayedExecutor(1,TimeUnit.MILLISECONDS,owner))
            .thenCompose(ignored->waitForDependencies(engine,owner,deadline));
    }
}

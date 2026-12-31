package com.abto.gametest;

import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.minecraft.*;
import com.abto.core.Snapshot;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.gametest.framework.GameTestHelper;

public final class BatchGenerationTest {
    public static void run(GameTestHelper test) {
        var level=test.getLevel();var owner=level.getServer();
        var engine=new MemoryGeneration(com.abto.minecraft.AuthorityDescriptor.of(owner),owner);
        var singles=new ArrayList<Snapshot>();var times=new long[3];
        var done=engine.warmUp().thenCompose(v->{
            times[0]=System.nanoTime();
            CompletableFuture<Void> chain=CompletableFuture.completedFuture(null);
            for(int x=7000;x<7004;x++){final int coordinate=x;chain=chain.thenCompose(n->NoiseGenerationTest.generateReleased(engine,"minecraft:overworld",coordinate,7000).thenAccept(singles::add));}
            return chain;
        }).thenCompose(v->{
            times[1]=System.nanoTime();
            if(engine.worldsOpened()!=4)throw new AssertionError("single requests retained a world");
            var together=new ArrayList<CompletableFuture<Snapshot>>();
            for(int x=7000;x<7004;x++)together.add(NoiseGenerationTest.generateReleased(engine,"minecraft:overworld",x,7000));
            return CompletableFuture.allOf(together.toArray(CompletableFuture[]::new)).thenRun(()->{
                times[2]=System.nanoTime();
                if(engine.worldsOpened()!=5)throw new AssertionError("four simultaneous requests did not share one world");
                for(int i=0;i<4;i++)try {
                    var expected=ChunkSnapshots.packet(singles.get(i),level.registryAccess(),7000+i,7000,level.getMinSectionY(),level.getSectionsCount());
                    var actual=ChunkSnapshots.packet(together.get(i).join(),level.registryAccess(),7000+i,7000,level.getMinSectionY(),level.getSectionsCount());
                    NoiseGenerationTest.comparePackets(expected,actual,level.registryAccess(),level.getSectionsCount());
                }catch(Exception e){throw new CompletionException(e);}
            });
        }).thenCompose(v->NoiseGenerationTest.generateReleased(engine,"minecraft:overworld",7000,7000)).thenAccept(v->{
            if(engine.worldsOpened()!=6)throw new AssertionError("batch retained an unloaded chunk cache");
            System.out.println("ABTO_BATCH_GENERATION_PASS individual_worlds=4 batch_worlds=1 individual_ms="+(times[1]-times[0])/1_000_000+" batch_ms="+(times[2]-times[1])/1_000_000);
        }).orTimeout(120,TimeUnit.SECONDS);
        var handled=new java.util.concurrent.atomic.AtomicBoolean();
        test.onEachTick(()->{
            if(!done.isDone()||!handled.compareAndSet(false,true))return;
            try{done.join();test.succeed();}catch(Throwable e){e.printStackTrace();test.fail("ABTO batch generation: "+e);}finally{engine.close();}
        });
    }
}

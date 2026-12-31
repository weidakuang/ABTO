package com.abto.gametest;

import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.core.Snapshot;
import com.abto.minecraft.*;
import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Compare an ordinary ticking/saving server's generation to an isolated client context. */
public final class AuthorityDeterminismTest {
    private static final TicketType HOLD=new TicketType(TicketType.NO_TIMEOUT,TicketType.FLAG_LOADING);
    private static final int HOLD_LEVEL=ChunkLevel.byStatus(FullChunkStatus.BLOCK_TICKING);
    public static void run(GameTestHelper test) {
        var owner=test.getLevel().getServer();
        boolean catchup=Boolean.getBoolean("abto.auditCatchup");
        var engine=new MemoryGeneration(com.abto.minecraft.AuthorityDescriptor.of(owner),owner,true,catchup);
        CompletableFuture<Void> chain=CompletableFuture.completedFuture(null);
        var count=new java.util.concurrent.atomic.AtomicInteger();
        var failures=new ArrayList<String>();
        boolean spawn=Boolean.getBoolean("abto.auditSpawn");
        for(var level:owner.getAllLevels()) {
            if(spawn&&level!=owner.overworld())continue;
            if(!(level.getChunkSource().getGenerator() instanceof OrderedNoiseGenerator))throw new AssertionError("authority world did not opt in");
            String dimension=level.dimension().identifier().toString();
            for(var coordinate:spawn?List.of(new int[]{-5,0},new int[]{-2,0}):List.of(new int[]{8,-8},new int[]{9,-8},new int[]{8,-7},new int[]{16,-16},new int[]{-5,0},new int[]{-2,0})) {
            int x=coordinate[0],z=coordinate[1];
            chain=chain.thenCompose(ignored->{
                var candidate=NoiseGenerationTest.generateReleased(engine,dimension,x,z);
                return authority(level,x,z).thenCombine(candidate,(server,client)->{
                    var updated=client;
                    if(catchup)try{
                        byte[] changes=com.abto.minecraft.AuthorityChanges.between(client,server,level.registryAccess());
                        updated=InitialChanges.apply(client,changes,level.registryAccess());
                        System.out.println("ABTO_CATCHUP_BYTES dimension="+dimension+" pos="+x+","+z+" raw="+changes.length+" compressed="+com.abto.core.Compression.compress(changes).length);
                        try{InitialChanges.apply(client,java.util.Arrays.copyOf(changes,changes.length-1),level.registryAccess());throw new AssertionError("truncated update accepted");}catch(java.io.IOException expected){}
                        var tampered=changes.clone();tampered[32]^=1;try{InitialChanges.apply(client,tampered,level.registryAccess());throw new AssertionError("wrong target accepted");}catch(java.io.IOException expected){}
                    }catch(java.io.IOException e){throw new CompletionException(e);}
                    var result=DeterminismAuditTest.compare(server,updated,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                    result.put("dimension",dimension);result.put("chunk_x",x);result.put("chunk_z",z);result.put("scenario","authority_vs_isolated");
                    if(x==8&&z==-8)AuditFields.write("authority-"+dimension.replace(':','_'),server,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                    System.out.println("ABTO_AUTHORITY_DETERMINISM_CASE "+new com.google.gson.Gson().toJson(result));
                    if(!Boolean.TRUE.equals(result.get("equal")))failures.add(dimension+"/"+x+","+z);
                    count.incrementAndGet();return (Void)null;
                });
            });
            }
        }
        var done=chain.orTimeout(240,TimeUnit.SECONDS);var handled=new java.util.concurrent.atomic.AtomicBoolean();
        test.onEachTick(()->{
            if(!done.isDone()||!handled.compareAndSet(false,true))return;
            try {done.join();if(count.get()!=(spawn?2:18))throw new AssertionError("incomplete authority dimension matrix");
                if(!failures.isEmpty())throw new AssertionError("authority differs: "+failures);
                System.out.println("ABTO_AUTHORITY_DETERMINISM_PASS comparisons="+count.get());test.succeed();}
            catch(Throwable e){e.printStackTrace();test.fail("ABTO authority determinism: "+e);}
            finally{engine.close();}
        });
    }
    public static CompletableFuture<Snapshot> authority(ServerLevel level,int x,int z) {
        var owner=level.getServer();var source=level.getChunkSource();var access=(GenerationRequests)source;
        var held=new ArrayList<ChunkPos>();
        return CompletableFuture.supplyAsync(()->{
            var requests=new ArrayList<CompletableFuture<?>>();
            // Reverse coordinate order compared with MemoryGeneration; this is an independent history.
            for(int dx=1;dx>=-1;dx--)for(int dz=1;dz>=-1;dz--) {
                var pos=new ChunkPos(x+dx,z+dz);held.add(pos);source.addTicket(new Ticket(HOLD,HOLD_LEVEL),pos);
                requests.add(access.abto$generate(pos.x(),pos.z(),ChunkStatus.FULL,true).thenAccept(result->{
                    if(!result.isSuccess())throw new AssertionError("authority request unloaded");
                }));
            }
            return CompletableFuture.allOf(requests.toArray(CompletableFuture[]::new));
        },owner).thenCompose(future->future).thenCompose(ignored->waitForReady(level,held,System.nanoTime()+TimeUnit.SECONDS.toNanos(30))).thenCompose(ignored->CompletableFuture.supplyAsync(()->{
            // Native prepareTickingChunk has finalized every neighbor, as in a real player's view.
            var light=source.getLightEngine();light.tryScheduleUpdate();return light.waitForPendingTasks(x,z);
        },owner).thenCompose(future->future)).thenCompose(ignored->CompletableFuture.supplyAsync(()->{
            var chunk=(LevelChunk)source.getChunk(x,z,ChunkStatus.FULL,true);
            return ChunkSnapshots.capture(chunk,source.getLightEngine()).canonical(level.registryAccess());
        },owner)).whenCompleteAsync((result,error)->{
            for(var pos:held)access.abto$tickets().removeTicket(new Ticket(HOLD,HOLD_LEVEL),pos);
        },owner);
    }
    private static CompletableFuture<Void> waitForReady(ServerLevel level,List<ChunkPos> positions,long deadline) {
        return CompletableFuture.supplyAsync(()->{
            if(positions.stream().allMatch(pos->level.getChunkSource().chunkMap.getChunkToSend(pos.pack())!=null))return CompletableFuture.<Void>completedFuture(null);
            if(System.nanoTime()>deadline)return CompletableFuture.<Void>failedFuture(new TimeoutException("authority send readiness"));
            return CompletableFuture.runAsync(()->{},CompletableFuture.delayedExecutor(1,TimeUnit.MILLISECONDS,level.getServer()))
                .thenCompose(ignored->waitForReady(level,positions,deadline));
        },level.getServer()).thenCompose(future->future);
    }
}

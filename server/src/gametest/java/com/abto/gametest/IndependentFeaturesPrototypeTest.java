package com.abto.gametest;

import com.abto.minecraft.WorldgenRules;
import com.abto.minecraft.mixin.CandidateChunkRequests;
import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Real untouched native terrain, then finite-source proposals in forward/reverse/parallel order. */
public final class IndependentFeaturesPrototypeTest {
    private record Base(Map<Long,LevelChunkSection[]> sections,int minY,int maxY) implements IndependentFeaturesPrototype.Base {
        public BlockState get(int x,int y,int z){
            if(y<minY||y>=maxY)throw new AssertionError("prototype vertical bounds");
            var chunk=sections.get(ChunkPos.pack(Math.floorDiv(x,16),Math.floorDiv(z,16)));
            if(chunk==null)throw new AssertionError("prototype exceeded finite base halo");
            return chunk[(y-minY)>>4].getBlockState(x&15,y&15,z&15);
        }
    }
    public static void run(GameTestHelper test){
        var level=test.getLevel();var owner=level.getServer();var source=level.getChunkSource();
        var request=(CandidateChunkRequests)source;var base=new HashMap<Long,LevelChunkSection[]>();
        var held=new ArrayList<ChunkPos>();var ready=new ArrayList<CompletableFuture<?>>();
        int cx=4096,cz=4096;long started=System.nanoTime();
        var ticket=new Ticket(WorldgenRules.dependencyTicket(),ChunkLevel.byStatus(ChunkStatus.CARVERS));
        for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++){
            var position=new ChunkPos(cx+dx,cz+dz);held.add(position);source.addTicket(ticket,position);
            ready.add(request.abto$request(position.x(),position.z(),ChunkStatus.CARVERS,true).thenAcceptAsync(result->{
                var chunk=result.orElse(null);if(chunk==null)throw new AssertionError("base generation unloaded");
                if(chunk.getPersistedStatus().isAfter(ChunkStatus.CARVERS))throw new AssertionError("fixture was already decorated");
                base.put(position.pack(),Arrays.stream(chunk.getSections()).map(LevelChunkSection::copy).toArray(LevelChunkSection[]::new));
            },owner));
        }
        var completed=CompletableFuture.allOf(ready.toArray(CompletableFuture[]::new)).thenRunAsync(()->{
            var frozen=new Base(Map.copyOf(base),level.getMinY(),level.getMinY()+level.getSectionsCount()*16);
            verify(frozen,cx,cz);
            System.out.println("ABTO_INDEPENDENT_FEATURES_TIMING base_and_checks_ms="+(System.nanoTime()-started)/1e6);
        },owner).whenCompleteAsync((v,error)->{
            for(var position:held)((GenerationRequests)source).abto$tickets().removeTicket(ticket,position);
        },owner).orTimeout(120,TimeUnit.SECONDS);
        boolean[] handled={false};test.onEachTick(()->{
            if(!completed.isDone()||handled[0])return;handled[0]=true;
            try{completed.join();test.succeed();}catch(Throwable error){error.printStackTrace();test.fail("independent feature prototype: "+error);}
        });
    }
    private static void verify(Base base,int cx,int cz){
        var targets=new ArrayList<ChunkPos>();for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++)targets.add(new ChunkPos(cx+dx,cz+dz));
        long checks=0,cross=0;long start=System.nanoTime();
        try(var workers=Executors.newFixedThreadPool(4)){
            for(long seed:new long[]{0,42,Long.MIN_VALUE,Long.MAX_VALUE}){
                // Reference paints all sources into a global proposal map. Chunk requests
                // independently gather only their 3x3 source halo and must match it.
                var oracle=new HashMap<BlockPos,IndependentFeaturesPrototype.Write>();
                for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++)IndependentFeaturesPrototype.source(base,seed,cx+dx,cz+dz,(p,w)->oracle.merge(p,w,IndependentFeaturesPrototype::winner));
                for(var entry:oracle.entrySet())if(Math.floorDiv(entry.getKey().getX(),16)!=entry.getValue().sourceX()||Math.floorDiv(entry.getKey().getZ(),16)!=entry.getValue().sourceZ())cross++;
                var expected=new HashMap<Long,Map<BlockPos,IndependentFeaturesPrototype.Write>>();
                for(var target:targets){
                    var field=new HashMap<BlockPos,IndependentFeaturesPrototype.Write>();
                    oracle.forEach((p,w)->{if(Math.floorDiv(p.getX(),16)==target.x()&&Math.floorDiv(p.getZ(),16)==target.z())field.put(p,w);});
                    expected.put(target.pack(),field);
                }
                for(var order:List.of(targets,targets.reversed()))for(var p:order){
                    var actual=IndependentFeaturesPrototype.target(base,seed,p.x(),p.z());
                    if(!actual.equals(expected.get(p.pack())))throw new AssertionError("finite halo missed feature writes");
                    checks+=fields(base,p,expected.get(p.pack()),actual);
                }
                var jobs=new ArrayList<Future<?>>();
                for(var p:targets)jobs.add(workers.submit(()->{
                    if(!IndependentFeaturesPrototype.target(base,seed,p.x(),p.z()).equals(expected.get(p.pack())))throw new AssertionError("parallel proposal mismatch");
                }));
                for(var job:jobs)try{job.get(30,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("parallel prototype",e);}
            }
        }
        if(cross==0)throw new AssertionError("no cross-chunk tree coverage in fixture");
        System.out.println("ABTO_INDEPENDENT_FEATURES_PASS targets=49 base_requests=81 seeds=4 workers=4 source_halo=1 recursive_features=0 field_checks="+checks+" cross_source_writes="+cross+" prototype_only=true feature_and_checks_ms="+(System.nanoTime()-start)/1e6);
    }
    private static long fields(Base base,ChunkPos chunk,Map<BlockPos,IndependentFeaturesPrototype.Write> expected,Map<BlockPos,IndependentFeaturesPrototype.Write> actual){
        long count=0;
        for(int x=chunk.getMinBlockX();x<=chunk.getMaxBlockX();x++)for(int z=chunk.getMinBlockZ();z<=chunk.getMaxBlockZ();z++)for(int y=base.minY;y<base.maxY;y++){
            var p=new BlockPos(x,y,z);var before=base.get(x,y,z);
            var e=expected.containsKey(p)?IndependentFeaturesPrototype.apply(base,p,expected.get(p)):before;
            var a=actual.containsKey(p)?IndependentFeaturesPrototype.apply(base,p,actual.get(p)):before;
            if(a!=e)throw new AssertionError("field differs "+p);count++;
        }
        return count;
    }
}

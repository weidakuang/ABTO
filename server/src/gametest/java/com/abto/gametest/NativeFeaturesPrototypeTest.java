package com.abto.gametest;

import com.abto.minecraft.WorldgenRules;
import com.abto.minecraft.mixin.CandidateChunkRequests;
import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Finite-source native oak/birch/iron experiment; never installed in a production world. */
public final class NativeFeaturesPrototypeTest {
    public static void run(GameTestHelper test){
        if(Boolean.getBoolean("abto.featureColdViewBenchmark")){
            var level=test.getLevel();var coordinator=Executors.newSingleThreadExecutor();
            var done=CompletableFuture.runAsync(()->NativeFeatureViewBenchmark.runCold(level),coordinator).whenComplete((v,e)->coordinator.shutdown()).orTimeout(180,TimeUnit.SECONDS);
            await(test,done,"cold overworld view");
            return;
        }
        var level=test.getLevel();var owner=level.getServer();var source=level.getChunkSource();
        var access=(CandidateChunkRequests)source;var originals=new HashMap<Long,ChunkAccess>();
        var held=new ArrayList<ChunkPos>();var ready=new ArrayList<CompletableFuture<?>>();
        var coordinator=Executors.newSingleThreadExecutor();
        int cx=4096,cz=4096;long started=System.nanoTime();var fixturePos=test.absolutePos(BlockPos.ZERO);var decoratedFixture=new ChunkPos(fixturePos.getX()>>4,fixturePos.getZ()>>4);
        var ticket=new Ticket(WorldgenRules.dependencyTicket(),ChunkLevel.byStatus(ChunkStatus.CARVERS));
        for(int dx=-5;dx<=5;dx++)for(int dz=-5;dz<=5;dz++){
            var pos=new ChunkPos(cx+dx,cz+dz);held.add(pos);source.addTicket(ticket,pos);
            ready.add(access.abto$request(pos.x(),pos.z(),ChunkStatus.CARVERS,true).thenAcceptAsync(result->{
                NativeFeatureOwner.requireLive(owner);
                var chunk=result.orElse(null);if(chunk==null)throw new AssertionError("base unloaded");originals.put(pos.pack(),chunk);
            },owner));
        }
        var frozen=CompletableFuture.allOf(ready.toArray(CompletableFuture[]::new)).thenApplyAsync(v->{
            NativeFeatureOwner.requireLive(owner);
            var copies=new HashMap<Long,LevelChunkSection[]>();
            originals.forEach((pos,chunk)->{
                if(chunk.getPersistedStatus().isAfter(ChunkStatus.CARVERS))throw new AssertionError("base was already decorated");
                copies.put(pos,Arrays.stream(chunk.getSections()).map(LevelChunkSection::copy).toArray(LevelChunkSection[]::new));
            });
            return new NativeFeaturesPrototype.Base(Map.copyOf(copies),level.getMinY(),level.getHeight(),level.registryAccess(),level.dimensionType().hasSkyLight());
        },owner);
        var done=frozen.thenAcceptAsync(base->verify(base,cx,cz,level.getSeed()),coordinator)
            .thenRunAsync(()->{NativeFeatureOwnerTest.run(level);NativeServerBudgetTest.run(level);NativeFeatureReservationTest.run();NativeFeatureAdmissionTest.run();NativeFeatureWorkExecutorTest.run();NativeFeatureDecorationsTest.run();NativeFeatureDecorationsTest.cancelNeighbor(frozen.join(),cx,cz,level.getSeed());},coordinator)
            .thenRunAsync(()->NativeFeatureBasePipelineTest.run(level,decoratedFixture),coordinator)
            .thenRunAsync(()->NativeFeatureTargetsTest.run(level),coordinator)
            .thenRunAsync(()->NativeFeatureBasePriorityTest.run(level),coordinator)
            .thenRunAsync(()->NativeFeaturePriorityTest.run(level),coordinator)
            .thenRunAsync(()->NativeFeatureDimensionTest.run(level),coordinator)
            .thenRunAsync(()->NativeFeatureFootprintTest.run(level,frozen.join(),cx,cz),coordinator)
            .thenRunAsync(()->{if(Boolean.getBoolean("abto.featureViewBenchmark")||Boolean.getBoolean("abto.featureFootprintBenchmark")||Boolean.getBoolean("abto.featureBasePriorityBenchmark"))NativeFeatureViewBenchmark.run(level);},coordinator).thenRunAsync(()->{
            NativeFeatureOwner.requireLive(owner);var base=frozen.join();long fields=0;
            for(var item:originals.entrySet()){
                var chunk=item.getValue();if(chunk.getPersistedStatus().isAfter(ChunkStatus.CARVERS))throw new AssertionError("prototype requested decorated neighbor");
                var sections=base.chunks().get(item.getKey());
                for(int s=0;s<sections.length;s++)for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                    if(sections[s].getBlockState(x,y,z)!=chunk.getSection(s).getBlockState(x,y,z))throw new AssertionError("authority terrain mutated");fields++;
                }
            }
            System.out.println("ABTO_NATIVE_FEATURE_BASE_UNCHANGED blocks="+fields+" native_world_seed="+level.getSeed()+" requested_status=carvers elapsed_ms="+(System.nanoTime()-started)/1e6);
        },owner).whenCompleteAsync((v,error)->{
            try{NativeFeatureOwner.requireLive(owner);for(var pos:held)((GenerationRequests)source).abto$tickets().removeTicket(ticket,pos);}
            finally{coordinator.shutdown();}
        },owner).orTimeout(180,TimeUnit.SECONDS);
        await(test,done,"native independent features");
    }
    private static void await(GameTestHelper test,CompletableFuture<?> done,String label){
        // onEachTick registers one task for EVERY remaining timeout tick; this
        // long-running fixture would scan nearly a million entries every tick.
        // A sequence holds a single pending assertion and observes completion
        // on the server owner without blocking it or hiding exceptional futures.
        test.startSequence().thenWaitUntil(()->test.assertTrue(done.isDone(),label+" pending"))
            .thenExecute(()->{try{done.join();}catch(Throwable error){error.printStackTrace();test.fail(label+": "+error);}}).thenSucceed();
    }
    private static NativeFeaturesPrototype.Target target(NativeFeaturesPrototype.Base base,long seed,ChunkPos target,Map<Long,List<NativeFeaturesPrototype.TickIntent>> expectedTicks){
        // Restrict the backing base itself: a request cannot accidentally rely on
        // a distant chunk merely because the larger oracle fixture loaded it.
        var bounded=new HashMap<Long,LevelChunkSection[]>();
        for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++)bounded.put(ChunkPos.pack(target.x()+dx,target.z()+dz),base.sections(target.x()+dx,target.z()+dz));
        var local=new NativeFeaturesPrototype.Base(Map.copyOf(bounded),base.minY(),base.height(),base.registries(),base.skylight());
        var sources=new ArrayList<NativeFeaturesPrototype.Result>();
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
            var source=NativeFeaturesPrototype.source(local,seed,target.x()+dx,target.z()+dz);
            if(!source.ticks().equals(expectedTicks.get(ChunkPos.pack(target.x()+dx,target.z()+dz))))throw new AssertionError("private tick intents depend on request order or fixture extent");
            sources.add(source);
        }
        return NativeFeaturesPrototype.assemble(local,target,sources);
    }
    private static void verify(NativeFeaturesPrototype.Base base,int cx,int cz,long worldSeed){
        var targets=new ArrayList<ChunkPos>();for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)targets.add(new ChunkPos(cx+dx,cz+dz));
        long checks=0,cross=0,trees=0,ores=0,oreBlocks=0,leafBlocks=0,conflicts=0,ticks=0,repaired=0;long started=System.nanoTime();
        // Sparse leaf repair requires undecorated bases. Fail explicitly if the
        // fixture ever includes earlier structure/feature wood or foliage.
        for(var sections:base.chunks().values())for(var section:sections)for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            var state=section.getBlockState(x,y,z);
            if(state.is(BlockTags.PREVENTS_NEARBY_LEAF_DECAY)||state.hasProperty(LeavesBlock.DISTANCE))throw new AssertionError("prototype base contains preexisting wood/foliage");
        }
        NativeFeatureDiffTest.run(base);NativeFeatureLookupTest.run(base,cx,cz,worldSeed);NativeFeatureLookupCost.run(base,cx,cz,worldSeed);NativeFeatureMergeTest.run(base,cx,cz);
        // The scratch facade must fail closed, never reveal the actual authority.
        var guard=new NativeFeaturesPrototype.Scratch(base,worldSeed,cx,cz);
        try{guard.view.getLevel();throw new AssertionError("authority escaped");}catch(IllegalStateException required){}
        try{guard.view.getBlockState(new BlockPos((cx+2)*16,0,cz*16));throw new AssertionError("halo guard failed");}catch(IllegalStateException required){}
        try(var workers=Executors.newFixedThreadPool(4)){
            for(long seed:new long[]{worldSeed,worldSeed^0x597ba742L}){
                var proposals=new ArrayList<Map.Entry<BlockPos,NativeFeaturesPrototype.Write>>();
                var expectedTicks=new HashMap<Long,List<NativeFeaturesPrototype.TickIntent>>();
                var allTicks=new ArrayList<NativeFeaturesPrototype.TickIntent>();
                for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++){
                    var result=NativeFeaturesPrototype.source(base,seed,cx+dx,cz+dz);
                    expectedTicks.put(ChunkPos.pack(cx+dx,cz+dz),result.ticks());ticks+=result.ticks().size();
                    allTicks.addAll(result.ticks());
                    trees+=result.successfulTrees();ores+=result.successfulOres();
                    for(var entry:result.writes().entrySet()){
                        var w=entry.getValue();var p=entry.getKey();proposals.add(entry);
                        if(p.getX()>>4!=w.sourceX()||p.getZ()>>4!=w.sourceZ())cross++;
                        if(w.state().is(Blocks.IRON_ORE)||w.state().is(Blocks.DEEPSLATE_IRON_ORE))oreBlocks++;
                        if(w.state().is(BlockTags.LEAVES))leafBlocks++;
                    }
                }
                // Independent oracle: sort every global proposal then paint it.
                // Target implementation gathers a local halo and reduces pairwise.
                proposals.sort(Comparator.<Map.Entry<BlockPos,NativeFeaturesPrototype.Write>>comparingInt(e->e.getValue().state().is(BlockTags.LOGS)?2:e.getValue().state().is(BlockTags.LEAVES)?1:0)
                    .thenComparingInt(e->e.getValue().sourceX()).thenComparingInt(e->e.getValue().sourceZ()));
                var oracle=new HashMap<BlockPos,NativeFeaturesPrototype.Write>();
                for(var entry:proposals)if(oracle.put(entry.getKey(),entry.getValue())!=null)conflicts++;
                repaired+=repairOracle(oracle);
                for(var order:List.of(targets,targets.reversed()))for(var pos:order){
                    var actual=target(base,seed,pos,expectedTicks);compare(base,pos,oracle,actual);NativeFeatureMergeTest.compareTicks(base,pos,oracle,allTicks,actual);checks+=(long)base.height()*256;
                }
                var jobs=new ArrayList<Future<?>>();
                for(var pos:targets)jobs.add(workers.submit(()->{var actual=target(base,seed,pos,expectedTicks);compare(base,pos,oracle,actual);NativeFeatureMergeTest.compareTicks(base,pos,oracle,allTicks,actual);}));
                for(var job:jobs)try{job.get(60,TimeUnit.SECONDS);}catch(Exception error){throw new AssertionError("parallel native prototype",error);}
                checks+=(long)targets.size()*base.height()*256;
            }
        }
        if(trees==0||ores==0||cross==0||oreBlocks==0||leafBlocks==0||ticks==0||conflicts==0)throw new AssertionError("native features did not exercise tree/ore/seams/ticks/conflicts: trees="+trees+" ores="+ores+" cross="+cross+" ticks="+ticks+" conflicts="+conflicts);
        if(repaired==0)throw new AssertionError("fixture never exercised merged leaf-distance repair");
        NativeFeatureLightingTest.run(base,cx,cz,worldSeed);
        NativeFeatureWaveTest.run(base,cx,cz,worldSeed);
        NativeFeatureRollingTest.run(base,cx,cz,worldSeed);
        System.out.println("ABTO_NATIVE_FEATURES_PASS targets=9 base_requests=121 seeds=2 workers=4 source_halo=2 base_halo=3 recursive_features=0 field_checks="+checks+" trees="+trees+" ores="+ores+" cross_source_writes="+cross+" conflicts="+conflicts+" ore_blocks="+oreBlocks+" leaf_blocks="+leafBlocks+" private_tick_intents="+ticks+" repaired_leaf_distances="+repaired+" feature_and_checks_ms="+(System.nanoTime()-started)/1e6+" prototype_only=true");
    }
    // Independent fixed-point solver: six simultaneous relaxation passes from
    // distance seven, rather than the implementation's multi-source BFS.
    private static long repairOracle(Map<BlockPos,NativeFeaturesPrototype.Write> oracle){
        var original=Map.copyOf(oracle);var leaves=new HashMap<BlockPos,Integer>();
        oracle.forEach((p,w)->{if(w.state().hasProperty(LeavesBlock.DISTANCE))leaves.put(p,7);});
        for(int pass=0;pass<6;pass++){
            var next=new HashMap<BlockPos,Integer>();
            leaves.forEach((p,old)->{
                int value=7;
                for(var d:Direction.values()){
                    var n=p.relative(d);var w=oracle.get(n);
                    if(w!=null&&w.state().is(BlockTags.PREVENTS_NEARBY_LEAF_DECAY))value=1;
                    else value=Math.min(value,leaves.getOrDefault(n,7)+1);
                }
                next.put(p,value);
            });
            leaves.clear();leaves.putAll(next);
        }
        long changed=0;
        for(var e:leaves.entrySet()){
            var p=e.getKey();var w=oracle.get(p);var state=w.state().setValue(LeavesBlock.DISTANCE,e.getValue());
            if(state!=original.get(p).state())changed++;
            oracle.put(p,new NativeFeaturesPrototype.Write(w.sourceX(),w.sourceZ(),state));
        }
        return changed;
    }
    private static void compare(NativeFeaturesPrototype.Base base,ChunkPos pos,Map<BlockPos,NativeFeaturesPrototype.Write> oracle,NativeFeaturesPrototype.Target actual){
        var materialized=NativeFeaturesPrototype.materialize(base,pos,actual);
        var probe=new BlockPos.MutableBlockPos();
        for(int y=base.minY();y<base.minY()+base.height();y++)for(int z=pos.getMinBlockZ();z<=pos.getMaxBlockZ();z++)for(int x=pos.getMinBlockX();x<=pos.getMaxBlockX();x++){
            probe.set(x,y,z);var a=oracle.get(probe);var b=actual.writes().get(probe);var before=base.get(probe);
            if((a==null?before:a.state())!=(b==null?before:b.state()))throw new AssertionError("native target seam/order mismatch "+probe);
            if((a==null?before:a.state())!=materialized.getBlockState(probe))throw new AssertionError("private chunk materialization mismatch "+probe);
            if(b!=null&&b.state().hasProperty(LeavesBlock.DISTANCE)){
                int stable=7;
                for(var direction:Direction.values()){
                    var neighbor=probe.relative(direction);var w=oracle.get(neighbor);var state=w==null?base.get(neighbor):w.state();
                    stable=Math.min(stable,LeavesBlock.getOptionalDistanceAt(state).orElse(7)+1);
                }
                if(stable!=b.state().getValue(LeavesBlock.DISTANCE))throw new AssertionError("native leaf update would change assembled result "+probe);
            }
        }
    }
}

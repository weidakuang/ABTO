package com.abto.gametest;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.ChunkSnapshots;
import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.ticks.TickPriority;

/** Compact dependencies must reproduce the wider, unbounded source oracle.
 * Synthetic out-of-contract writes must fail, never be trimmed or published. */
final class NativeFeatureFootprintTest {
    static void run(ServerLevel level,NativeFeaturesPrototype.Base fixture,int cx,int cz){
        guards();ruleGuards(fixture);int comparisons=0;
        try(var generation=new RegionExecutor(2,"abto-footprint-merge-light");var scheduler=new RegionExecutor(2,"abto-footprint-sources");var codec=Executors.newFixedThreadPool(2)){
            for(long seed:new long[]{level.getSeed(),level.getSeed()^0x597ba742L}){
                for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                    var root=new ChunkPos(cx+dx,cz+dz);var reduced=new HashMap<Long,LevelChunkSection[]>();
                    for(var p:positions(root,3))reduced.put(p.pack(),fixture.sections(p.x(),p.z()));
                    var bounded=new NativeFeaturesPrototype.Base(Map.copyOf(reduced),fixture.minY(),fixture.height(),fixture.registries(),fixture.skylight());
                    try(var sources=new NativeFeatureSources(bounded.context(),seed,25,scheduler,true);
                        var merges=new NativeFeatureDecorations(bounded.context(),sources,9,generation);
                        var wave=new NativeFeatureWave(bounded,List.of(root),25,NativeFeatureWorkExecutor.of(generation),codec,sources,merges,0);
                        var reference=new NativeFeatureWave(fixture,seed,List.of(root),49,codec,codec)){
                        var result=await(wave.result(root));var expected=await(reference.result(root));await(wave.released());await(reference.released());
                        compare(level,result,expected);comparisons++;
                        if(sources.sourceBodies()!=25||merges.mergeBodies()!=9||sources.liveEntries()!=0||merges.liveEntries()!=0)throw new AssertionError("compact extent/lifetime incorrect");
                    }
                }
            }
        }
        nativePipeline(level);
        System.out.println("ABTO_NATIVE_FEATURE_FOOTPRINT_PASS fixture_comparisons="+comparisons+" source_halo=1 source_read_halo=1 write_reach_blocks=8 leaf_support_blocks=6 light_halo=1 per_target_sources=25 per_target_bases=49 wide_reference_sources=49 wide_reference_bases=81 no_clipping=true");
    }
    private static void nativePipeline(ServerLevel level){
        var root=new ChunkPos(65536,-65536);var bases=new NativeFeatureBases(level,49);ChunkSnapshots.Installable actual;
        var cold=new CompletableFuture<Void>();level.getServer().execute(()->{
            try{for(var p:positions(root,3))if(((GenerationRequests)level.getChunkSource()).abto$visible(p.pack())!=null)throw new AssertionError("compact cold fixture already loaded");cold.complete(null);}
            catch(Throwable e){cold.completeExceptionally(e);}
        });await(cold);
        long start=System.nanoTime();
        try(var generation=new RegionExecutor(2,"abto-footprint-native-light");var scheduler=new RegionExecutor(2,"abto-footprint-native-source");var codec=Executors.newFixedThreadPool(2);
            var sources=new NativeFeatureSources(bases.context(),level.getSeed(),25,scheduler,true);
            var merges=new NativeFeatureDecorations(bases.context(),sources,9,generation);
            var targets=new NativeFeatureTargets(1,new NativeFeaturePipeline(bases,sources,merges,NativeFeatureWorkExecutor.of(generation),codec))){
            var request=targets.request(root,0);actual=await(request.result());await(request.released());
            if(bases.requests()!=49||bases.copies()!=49||sources.sourceBodies()!=25||merges.mergeBodies()!=9)throw new AssertionError("compact pipeline requested old halo");
            if(bases.liveEntries()!=0||bases.tickets()!=0||sources.liveEntries()!=0||merges.liveEntries()!=0||targets.liveEntries()!=0)throw new AssertionError("compact pipeline leaked");
            System.out.println("ABTO_NATIVE_FEATURE_FOOTPRINT_COLD roots=1 base_requests=49 sources=25 encoded_ms="+(System.nanoTime()-start)/1e6+" includes_native_base=true not_vanilla_comparison=true");
        }finally{await(bases.close());}
        var referenceBases=new NativeFeatureBases(level,81);var lease=await(referenceBases.acquire(positions(root,4)));
        try(var gen=Executors.newFixedThreadPool(4);var codec=Executors.newFixedThreadPool(2)){
            var base=await(lease.ready());
            try(var reference=new NativeFeatureWave(base,level.getSeed(),List.of(root),49,gen,codec)){
                compare(level,actual,await(reference.result(root)));await(reference.released());
            }
        }finally{await(lease.release());await(lease.released());await(referenceBases.close());}
        System.out.println("ABTO_NATIVE_FEATURE_FOOTPRINT_NATIVE_PASS field_comparisons=1 actual_base_requests=49 wide_reference_requests=81 remaining_owned_tickets=0");
    }
    private static void guards(){
        int checks=0;
        for(var source:List.of(new ChunkPos(0,0),new ChunkPos(-1,-1),new ChunkPos(-500,400))){
            int x=source.getMinBlockX(),z=source.getMinBlockZ();
            for(int dx:new int[]{-8,0,15,23})for(int dz:new int[]{-8,0,15,23}){
                var p=new BlockPos(x+dx,64,z+dz);NativeFeaturesPrototype.validateFootprint(proposal(p,source),source.x(),source.z());checks++;
            }
            for(var p:List.of(new BlockPos(x-9,64,z),new BlockPos(x+24,64,z),new BlockPos(x,64,z-9),new BlockPos(x,64,z+24))){
                reject(()->NativeFeaturesPrototype.validateFootprint(proposal(p,source),source.x(),source.z()));
                var ticks=new NativeFeaturesPrototype.Result(Map.of(),List.of(new NativeFeaturesPrototype.TickIntent(p,Blocks.OAK_LEAVES,1,TickPriority.NORMAL)),0,0,0,0);
                reject(()->NativeFeaturesPrototype.validateFootprint(ticks,source.x(),source.z()));checks+=2;
            }
        }
        // All sources outside the retained 3x3 lie beyond the target's six-block
        // support band, even at their nearest permitted write corner. Check both
        // signs and corners explicitly, independently of the planner helpers.
        for(int sx=-4;sx<=4;sx++)for(int sz=-4;sz<=4;sz++)if(Math.max(Math.abs(sx),Math.abs(sz))>=2){
            int loX=sx*16-8,hiX=sx*16+23,loZ=sz*16-8,hiZ=sz*16+23;
            if(!(hiX < -6||loX > 21||hiZ < -6||loZ > 21))throw new AssertionError("excluded source can influence target support");checks++;
        }
        System.out.println("ABTO_NATIVE_FEATURE_FOOTPRINT_GUARD_PASS checks="+checks+" negative_coordinates=true write_and_tick_overflow_rejected=true excluded_support_disjoint=true");
    }
    private static NativeFeaturesPrototype.Result proposal(BlockPos p,ChunkPos source){return new NativeFeaturesPrototype.Result(Map.of(p,new NativeFeaturesPrototype.Write(source.x(),source.z(),Blocks.OAK_LOG.defaultBlockState())),List.of(),0,0,0,0);}
    private static void ruleGuards(NativeFeaturesPrototype.Base base){
        NativeFeatureFootprintRules.validate(base);NativeFeatureFootprintRules.base(base);
        var registry=base.registries().lookupOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE);
        var oak=registry.getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE,net.minecraft.resources.Identifier.withDefaultNamespace("oak"))).value();
        var original=(net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration)oak.config();
        var changed=new net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration.TreeConfigurationBuilder(original.trunkProvider,original.trunkPlacer,original.foliageProvider,
            new net.minecraft.world.level.levelgen.feature.foliageplacers.BlobFoliagePlacer(net.minecraft.util.valueproviders.ConstantInt.of(4),net.minecraft.util.valueproviders.ConstantInt.of(0),3),original.minimumSize,original.belowTrunkProvider).ignoreVines().build();
        rejectRules(()->NativeFeatureFootprintRules.tree(base,new net.minecraft.world.level.levelgen.feature.ConfiguredFeature<>(net.minecraft.world.level.levelgen.feature.Feature.TREE,changed),false));
        var ore=registry.getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE,net.minecraft.resources.Identifier.withDefaultNamespace("ore_iron"))).value();
        var oreConfig=(net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration)ore.config();
        var largeOre=new net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration(oreConfig.targetStates,10);
        rejectRules(()->NativeFeatureFootprintRules.ore(new net.minecraft.world.level.levelgen.feature.ConfiguredFeature<>(net.minecraft.world.level.levelgen.feature.Feature.ORE,largeOre)));
        var entry=base.chunks().entrySet().iterator().next();var sections=Arrays.stream(entry.getValue()).map(LevelChunkSection::copy).toArray(LevelChunkSection[]::new);
        sections[0].setBlockState(0,0,0,Blocks.OAK_LOG.defaultBlockState());
        var dirty=new NativeFeaturesPrototype.Base(Map.of(entry.getKey(),sections),base.minY(),base.height(),base.registries(),base.skylight());
        rejectRules(()->NativeFeatureFootprintRules.base(dirty));
        System.out.println("ABTO_NATIVE_FEATURE_FOOTPRINT_RULES_PASS native_profile=true changed_foliage_rejected=true large_ore_rejected=true dirty_base_rejected=true");
    }
    private static void rejectRules(Runnable action){try{action.run();throw new AssertionError("unsupported compact rule accepted");}catch(IllegalArgumentException expected){}}
    private static void reject(Runnable action){try{action.run();throw new AssertionError("out-of-contract proposal accepted");}catch(IllegalStateException expected){}}
    private static void compare(ServerLevel level,ChunkSnapshots.Installable a,ChunkSnapshots.Installable b){var report=DeterminismAuditTest.compare(a.snapshot(),b.snapshot(),level.registryAccess(),level.getMinY()>>4,level.getHeight()>>4);if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("compact fields differ "+report);}
    private static List<ChunkPos> positions(ChunkPos root,int radius){var out=new ArrayList<ChunkPos>();for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)out.add(new ChunkPos(root.x()+x,root.z()+z));return out;}
    private static <T>T await(CompletableFuture<T> f){try{return f.get(60,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("footprint future",e);}}
}

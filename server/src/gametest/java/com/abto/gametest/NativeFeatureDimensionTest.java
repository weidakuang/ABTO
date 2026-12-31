package com.abto.gametest;

import com.abto.core.RegionExecutor;
import com.abto.minecraft.ChunkSnapshots;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.*;

/** Native dimension metadata and an independent manual lighting oracle.
 * The oak/birch/iron prototype is deliberately not a full Nether/End ruleset. */
final class NativeFeatureDimensionTest {
    static void run(ServerLevel overworld){
        var server=overworld.getServer();
        var levels=new CompletableFuture<List<ServerLevel>>();
        server.execute(()->{try{levels.complete(List.of(Objects.requireNonNull(server.getLevel(Level.OVERWORLD)),Objects.requireNonNull(server.getLevel(Level.NETHER)),Objects.requireNonNull(server.getLevel(Level.END))));}catch(Throwable e){levels.completeExceptionally(e);}});
        var contexts=Collections.newSetFromMap(new IdentityHashMap<Object,Boolean>());
        var fixtures=new ArrayList<NativeFeaturesPrototype.Base>();
        for(var level:await(levels)){
            var root=new ChunkPos(147456,-147456);var bases=new NativeFeatureBases(level,49);
            if(!contexts.add(bases.context()))throw new AssertionError("dimensions share base context");
            ChunkSnapshots.Installable actual;long started=System.nanoTime();
            try(var work=new RegionExecutor(2,"abto-dimension-light");var sourceWork=new RegionExecutor(2,"abto-dimension-source");var codec=Executors.newFixedThreadPool(2);
                var sources=new NativeFeatureSources(bases.context(),level.getSeed(),25,sourceWork,true);
                var merges=new NativeFeatureDecorations(bases.context(),sources,9,work);
                var targets=new NativeFeatureTargets(1,new NativeFeaturePipeline(bases,sources,merges,NativeFeatureWorkExecutor.of(work),codec))){
                var request=targets.request(root,0);actual=await(request.result());await(request.released());
                if(bases.requests()!=49||bases.copies()!=49||sources.sourceBodies()!=25||merges.mergeBodies()!=9)throw new AssertionError("dimension compact dependency counts");
                if(bases.liveEntries()!=0||bases.tickets()!=0||sources.liveEntries()!=0||merges.liveEntries()!=0||targets.liveEntries()!=0)throw new AssertionError("dimension pipeline leaked");
            }finally{await(bases.close());}
            double elapsed=(System.nanoTime()-started)/1e6;
            var referenceBases=new NativeFeatureBases(level,81);var lease=await(referenceBases.acquire(positions(root,4)));
            try{
                var base=await(lease.ready());
                if(base.skylight()!=level.dimensionType().hasSkyLight()||base.minY()!=level.getMinY()||base.height()!=level.getHeight())throw new AssertionError("dimension metadata lost");
                var proposals=new ArrayList<NativeFeaturesPrototype.Result>();
                for(var pos:positions(root,3))proposals.add(NativeFeaturesPrototype.source(base,level.getSeed(),pos.x(),pos.z()));
                var chunks=new LinkedHashMap<Long,ProtoChunk>();
                for(var pos:positions(root,1))chunks.put(pos.pack(),NativeFeaturesPrototype.materialize(base,pos,NativeFeaturesPrototype.assemble(base,pos,proposals)));
                // Do not take the sky flag from Wave or the frozen Base oracle.
                var light=NativeFeatureLighting.light(chunks,positions(root,1).reversed(),level.dimensionType().hasSkyLight(),true);
                var expected=NativeFeaturePacketTest.capture(chunks.get(root.pack()),light).installable(base.registries());
                compare(base,expected,actual);
                checkPacketSky(base,actual,level.dimensionType().hasSkyLight());
                fixtures.add(synthetic(level,root));
                System.out.println("ABTO_NATIVE_FEATURE_DIMENSION_PASS dimension="+level.dimension().identifier()+" skylight="+base.skylight()+" min_y="+base.minY()+" height="+base.height()+" compact_bases=49 reference_bases=81 cold_encoded_ms="+elapsed+" full_rules=false");
            }finally{await(lease.release());await(lease.released());await(referenceBases.close());}
        }
        int rejected=0;
        try(var scheduler=new RegionExecutor(1,"abto-dimension-isolation")){
            for(var own:fixtures)try(var sources=new NativeFeatureSources(own.context(),0,49,scheduler)){
                sources.requireBase(own);
                for(var other:fixtures)if(own!=other){
                    try{sources.requireBase(other);throw new AssertionError("cross-dimension base accepted");}catch(IllegalArgumentException expected){rejected++;}
                }
                if(sources.sourceBodies()!=0||sources.liveEntries()!=0)throw new AssertionError("rejected dimension started work");
            }
        }
        if(rejected!=6)throw new AssertionError("dimension isolation matrix incomplete");
        System.out.println("ABTO_NATIVE_FEATURE_DIMENSIONS_PASS dimensions=3 native_field_comparisons=3 synthetic_field_comparisons=3 rejected_cross_dimension=6 remaining_owned_tickets=0 network_packets=0");
    }
    private static NativeFeaturesPrototype.Base synthetic(ServerLevel level,ChunkPos root){
        var sections=new HashMap<Long,LevelChunkSection[]>();var factory=PalettedContainerFactory.create(level.registryAccess());
        for(var pos:positions(root,3)){
            var array=new LevelChunkSection[level.getHeight()/16];for(int i=0;i<array.length;i++)array[i]=new LevelChunkSection(factory);sections.put(pos.pack(),array);
        }
        int y=level.getMinY()+32;var emitter=new BlockPos(root.getMinBlockX()+8,y,root.getMinBlockZ()+8);
        sections.get(root.pack())[(y-level.getMinY())>>4].setBlockState(8,y&15,8,Blocks.GLOWSTONE.defaultBlockState());
        var base=new NativeFeaturesPrototype.Base(Map.copyOf(sections),level.getMinY(),level.getHeight(),level.registryAccess(),level.dimensionType().hasSkyLight());
        var empty=new NativeFeaturesPrototype.Target(Map.of(),List.of());var chunks=new LinkedHashMap<Long,ProtoChunk>();
        for(var pos:positions(root,1))chunks.put(pos.pack(),NativeFeaturesPrototype.materialize(base,pos,empty));
        var light=NativeFeatureLighting.light(chunks,positions(root,1),level.dimensionType().hasSkyLight(),false);
        var point=new BlockPos.MutableBlockPos();long checked=0;
        for(int yy=base.minY();yy<base.minY()+base.height();yy++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            point.set(root.getMinBlockX()+x,yy,root.getMinBlockZ()+z);
            int expected=Math.max(0,15-Math.abs(x-8)-Math.abs(yy-y)-Math.abs(z-8));
            if(light.getLayerListener(LightLayer.BLOCK).getLightValue(point)!=expected)throw new AssertionError("analytical dimension block light");checked++;
            if(!level.dimensionType().hasSkyLight()){
                if(light.getLayerListener(LightLayer.SKY).getLightValue(point)!=0)throw new AssertionError("dark dimension gained sky light");checked++;
            }
        }
        int sky=light.getLayerListener(LightLayer.SKY).getLightValue(new BlockPos(emitter.getX(),base.minY()+base.height()-1,emitter.getZ()));
        if(sky!=(level.dimensionType().hasSkyLight()?15:0))throw new AssertionError("dimension analytical open sky");
        try(var work=Executors.newFixedThreadPool(2);var codec=Executors.newSingleThreadExecutor();
            var wave=new NativeFeatureWave(base,List.of(root),49,work,codec,p->new NativeFeaturesPrototype.Result(Map.of(),List.of(),0,0,0,0))){
            var actual=await(wave.result(root));await(wave.released());
            compare(base,NativeFeaturePacketTest.capture(chunks.get(root.pack()),light).installable(base.registries()),actual);
            checkPacketSky(base,actual,level.dimensionType().hasSkyLight());
        }
        System.out.println("ABTO_NATIVE_FEATURE_DIMENSION_ANALYTICAL_PASS dimension="+level.dimension().identifier()+" values="+(checked+1)+" empty_terrain_with_emitter=true");
        return base;
    }
    private static void checkPacketSky(NativeFeaturesPrototype.Base base,ChunkSnapshots.Installable actual,boolean sky){
        try{
            var data=ChunkSnapshots.packet(actual.snapshot(),base.registries(),147456,-147456,base.minY()>>4,base.height()>>4,actual).getLightData();
            if(!sky&&(!data.getSkyYMask().isEmpty()||!data.getEmptySkyYMask().isEmpty()||!data.getSkyUpdates().isEmpty()))throw new AssertionError("disabled sky was serialized");
        }catch(java.io.IOException e){throw new AssertionError(e);}
    }
    private static void compare(NativeFeaturesPrototype.Base base,ChunkSnapshots.Installable expected,ChunkSnapshots.Installable actual){
        var report=DeterminismAuditTest.compare(expected.snapshot(),actual.snapshot(),base.registries(),base.minY()>>4,base.height()>>4);
        if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("dimension fields differ "+report);
    }
    private static List<ChunkPos> positions(ChunkPos root,int radius){var out=new ArrayList<ChunkPos>();for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)out.add(new ChunkPos(root.x()+x,root.z()+z));return out;}
    private static <T>T await(CompletableFuture<T> f){try{return f.get(60,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("dimension future",e);}}
}

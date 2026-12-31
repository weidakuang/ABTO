package com.abto.gametest;

import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.core.Snapshot;
import com.abto.minecraft.ChunkSnapshots;
import com.google.gson.Gson;
import com.mojang.serialization.JsonOps;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Release prerequisite for hash-only work. No repair, fallback, digest-only assertion or shared live result. */
public final class DeterminismAuditTest {
    private static final int X=8,Z=-8;
    private static final Gson JSON=new Gson();
    public static void run(GameTestHelper test) {
        var owner=test.getLevel().getServer();var registry=owner.registryAccess();
        var dimensions=registry.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions();
        var engines=new ArrayList<MemoryGeneration>();
        var failures=new ArrayList<String>();
        var comparisons=new java.util.concurrent.atomic.AtomicInteger();
        CompletableFuture<Void> chain=CompletableFuture.completedFuture(null);
        for(long seed:new long[]{0,42}) {
            var encoded=WorldGenSettings.CODEC.encodeStart(registry.createSerializationContext(JsonOps.INSTANCE),new WorldGenSettings(new WorldOptions(seed,true,false),dimensions)).getOrThrow();
            if(Boolean.getBoolean("abto.auditOrdered"))for(var dimension:encoded.getAsJsonObject().getAsJsonObject("dimensions").asMap().values())
                dimension.getAsJsonObject().getAsJsonObject("generator").addProperty("type",OrderTestRules.codec());
            String descriptor=encoded.toString();
            var engine=new MemoryGeneration(descriptor,owner);engines.add(engine);
            for(String dimension:List.of("minecraft:overworld","minecraft:the_nether","minecraft:the_end")) {
                var level=owner.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(dimension)));
                chain=chain.thenCompose(v->NoiseGenerationTest.generateReleased(engine,dimension,X,Z).thenCompose(first->{
                    AuditFields.write(seed+"-"+dimension.replace(':','_'),first,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                    CompletableFuture<Void> cases=CompletableFuture.completedFuture(null);
                    for(String scenario:List.of("repeat_single","center_then_east","east_then_center")) {
                        cases=cases.thenCompose(ignored->{
                            long before=engine.worldsOpened();
                            CompletableFuture<Snapshot> center,adjacent=CompletableFuture.completedFuture(null);
                            if(scenario.equals("east_then_center"))adjacent=NoiseGenerationTest.generateReleased(engine,dimension,X+1,Z);
                            center=NoiseGenerationTest.generateReleased(engine,dimension,X,Z);
                            if(scenario.equals("center_then_east"))adjacent=NoiseGenerationTest.generateReleased(engine,dimension,X+1,Z);
                            var selected=center;
                            return CompletableFuture.allOf(center,adjacent).thenRun(()->{
                                if(engine.worldsOpened()<=before)throw new AssertionError("audit reused a live generation result");
                                var report=compare(first,selected.join(),level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                                report.put("seed",seed);report.put("dimension",dimension);report.put("scenario",scenario);
                                report.put("chunk_x",X);report.put("chunk_z",Z);
                                report.put("rules",Boolean.getBoolean("abto.auditOrdered")?OrderTestRules.codec():"minecraft:noise");
                                report.put("worlds_opened",engine.worldsOpened()-before);
                                comparisons.incrementAndGet();
                                System.out.println("ABTO_DETERMINISM_CASE "+JSON.toJson(report));
                                if(!Boolean.TRUE.equals(report.get("equal")))failures.add(seed+"/"+dimension+"/"+scenario);
                            });
                        });
                    }
                    return cases;
                }));
            }
        }
        var done=chain.orTimeout(240,TimeUnit.SECONDS);
        var handled=new java.util.concurrent.atomic.AtomicBoolean();
        test.onEachTick(()->{
            if(!done.isDone()||!handled.compareAndSet(false,true))return;
            try {
                done.join();
                if(comparisons.get()!=18)throw new AssertionError("incomplete audit: "+comparisons.get());
                if(com.abto.minecraft.OrderedGeneration.activeDependencyPositions()!=0)throw new AssertionError("generation dependency ticket leak");
                if(!failures.isEmpty())throw new AssertionError("hash-only prerequisite failed: "+failures);
                System.out.println("ABTO_DETERMINISM_AUDIT_PASS comparisons="+comparisons.get());test.succeed();
            }catch(Throwable e){e.printStackTrace();test.fail("ABTO determinism audit: "+e);}
            finally{engines.forEach(MemoryGeneration::close);}
        });
    }

    /** Decode each field independently of the production SHA-256 implementation. */
    public static Map<String,Object> compare(Snapshot first,Snapshot second,RegistryAccess registry,int min,int sections) {
        try {
            var coordinate=com.abto.core.Binary.input(first.part(0));int X=coordinate.readInt(),Z=coordinate.readInt();
            var a=ChunkSnapshots.packet(first,registry,X,Z,min,sections);
            var b=ChunkSnapshots.packet(second,registry,X,Z,min,sections);
            var report=new LinkedHashMap<String,Object>();
            long blocks=0,biomes=0;var examples=new ArrayList<String>();
            var aa=a.getChunkData().getReadBuffer();var bb=b.getChunkData().getReadBuffer();
            try {
                var factory=PalettedContainerFactory.create(registry);
                for(int s=0;s<sections;s++) {
                    var x=new LevelChunkSection(factory);var y=new LevelChunkSection(factory);x.read(aa);y.read(bb);
                    for(int by=0;by<16;by++)for(int bz=0;bz<16;bz++)for(int bx=0;bx<16;bx++) {
                        var left=x.getBlockState(bx,by,bz);var right=y.getBlockState(bx,by,bz);
                        if(left!=right){blocks++;if(examples.size()<8)examples.add((X*16+bx)+","+((min+s)*16+by)+","+(Z*16+bz)+": "+left+" / "+right);}
                    }
                    for(int by=0;by<4;by++)for(int bz=0;bz<4;bz++)for(int bx=0;bx<4;bx++)
                        if(!x.getNoiseBiome(bx,by,bz).unwrapKey().equals(y.getNoiseBiome(bx,by,bz).unwrapKey()))biomes++;
                }
                if(aa.isReadable()||bb.isReadable())throw new AssertionError("unread section fields");
            }finally{aa.release();bb.release();}
            var ah=a.getChunkData().getHeightmaps();var bh=b.getChunkData().getHeightmaps();
            var heights=new HashSet<>(ah.keySet());heights.addAll(bh.keySet());
            long heightmaps=heights.stream().filter(key->!Arrays.equals(ah.get(key),bh.get(key))).count();
            var al=a.getLightData();var bl=b.getLightData();
            boolean masks=al.getSkyYMask().equals(bl.getSkyYMask())&&al.getBlockYMask().equals(bl.getBlockYMask())
                &&al.getEmptySkyYMask().equals(bl.getEmptySkyYMask())&&al.getEmptyBlockYMask().equals(bl.getEmptyBlockYMask());
            boolean light=masks&&lightEquals(al.getSkyUpdates(),bl.getSkyUpdates())&&lightEquals(al.getBlockUpdates(),bl.getBlockUpdates());
            var at=new HashMap<net.minecraft.core.BlockPos,List<Object>>();var bt=new HashMap<net.minecraft.core.BlockPos,List<Object>>();
            a.getChunkData().getBlockEntitiesTagsConsumer(X,Z).accept((pos,type,tag)->at.put(pos.immutable(),Arrays.asList(type,tag)));
            b.getChunkData().getBlockEntitiesTagsConsumer(X,Z).accept((pos,type,tag)->bt.put(pos.immutable(),Arrays.asList(type,tag)));
            var keys=new TreeSet<>(first.keys());keys.addAll(second.keys());var differentParts=new ArrayList<Integer>();
            for(int key:keys)if(!Arrays.equals(first.part(key),second.part(key)))differentParts.add(key);
            boolean equal=blocks==0&&biomes==0&&heightmaps==0&&light&&at.equals(bt)&&differentParts.isEmpty();
            report.put("equal",equal);report.put("different_blocks",blocks);report.put("different_biomes",biomes);
            report.put("different_heightmaps",heightmaps);report.put("light_equal",light);report.put("block_entities_equal",at.equals(bt));
            report.put("different_canonical_parts",differentParts);report.put("examples",examples);
            if(!light){report.put("sky_details",lightDetails(al.getSkyYMask(),al.getEmptySkyYMask(),al.getSkyUpdates(),bl.getSkyYMask(),bl.getEmptySkyYMask(),bl.getSkyUpdates(),X,Z,min));report.put("block_light_details",lightDetails(al.getBlockYMask(),al.getEmptyBlockYMask(),al.getBlockUpdates(),bl.getBlockYMask(),bl.getEmptyBlockYMask(),bl.getBlockUpdates(),X,Z,min));}
            report.put("digest_equal",first.hasDigest(second.digest()));
            if(!equal&&first.hasDigest(second.digest()))throw new AssertionError("digest accepted different fields");
            return report;
        }catch(Exception e){throw new CompletionException(e);}
    }
    private static Map<String,Object> lightDetails(BitSet am,BitSet ae,List<byte[]> a,BitSet bm,BitSet be,List<byte[]> b,int x,int z,int min) {
        var result=new LinkedHashMap<String,Object>();result.put("masks",List.of(am.toString(),ae.toString(),bm.toString(),be.toString()));
        var av=new HashMap<Integer,byte[]>();var bv=new HashMap<Integer,byte[]>();int index=0;
        for(int s=am.nextSetBit(0);s>=0;s=am.nextSetBit(s+1))av.put(s,a.get(index++));index=0;
        for(int s=bm.nextSetBit(0);s>=0;s=bm.nextSetBit(s+1))bv.put(s,b.get(index++));
        var sections=new TreeSet<Integer>();sections.addAll(av.keySet());sections.addAll(bv.keySet());
        long count=0;var examples=new ArrayList<String>();
        for(int s:sections){var aa=av.getOrDefault(s,new byte[2048]);var bb=bv.getOrDefault(s,new byte[2048]);
            for(int i=0;i<4096;i++){int left=(aa[i/2]>>>((i&1)*4))&15,right=(bb[i/2]>>>((i&1)*4))&15;
                if(left!=right){count++;if(examples.size()<12)examples.add((x*16+(i&15))+","+((s+min-1)*16+(i>>8))+","+(z*16+((i>>4)&15))+": "+left+" / "+right);}}
        }
        result.put("different_nibbles",count);result.put("examples",examples);return result;
    }
    private static boolean lightEquals(List<byte[]> a,List<byte[]> b) {
        if(a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++)if(!Arrays.equals(a.get(i),b.get(i)))return false;
        return true;
    }
}

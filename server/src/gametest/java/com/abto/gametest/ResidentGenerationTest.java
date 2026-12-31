package com.abto.gametest;

import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.minecraft.*;
import com.mojang.serialization.JsonOps;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** A fresh independent world is the oracle; sequential retained neighbors must not change output. */
public final class ResidentGenerationTest {
    public static void run(GameTestHelper test) {
        var owner=test.getLevel().getServer();var registry=owner.registryAccess();
        var dimensions=registry.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions();
        var engines=new ArrayList<MemoryGeneration>();var cases=new java.util.concurrent.atomic.AtomicInteger();
        CompletableFuture<Void> chain=CompletableFuture.completedFuture(null);
        for(long seed:new long[]{0,42}) {
            var encoded=WorldGenSettings.CODEC.encodeStart(registry.createSerializationContext(JsonOps.INSTANCE),new WorldGenSettings(new WorldOptions(seed,true,false),dimensions)).getOrThrow();
            for(var dimension:encoded.getAsJsonObject().getAsJsonObject("dimensions").asMap().values())dimension.getAsJsonObject().getAsJsonObject("generator").addProperty("type",OrderTestRules.codec());
            var fresh=new MemoryGeneration(encoded.toString(),owner);var resident=new MemoryGeneration(encoded.toString(),owner,true);engines.add(fresh);engines.add(resident);
            for(String dimension:List.of("minecraft:overworld","minecraft:the_nether","minecraft:the_end")) {
                var level=owner.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(dimension)));
                chain=chain.thenCompose(v->NoiseGenerationTest.generateReleased(fresh,dimension,8,-8).thenCompose(baseline->{
                    long started=System.nanoTime();
                    return timed(resident,dimension,9,-8)
                        .thenCompose(ignored->timed(resident,dimension,8,-8))
                        .thenCompose(first->{
                            checkEqual(baseline,first,level,"neighbor_before",seed);cases.incrementAndGet();
                            return timed(resident,dimension,7,-8);
                        }).thenCompose(ignored->timed(resident,dimension,8,-8))
                        .thenAccept(second->{
                            checkEqual(baseline,second,level,"neighbor_after_repeat",seed);cases.incrementAndGet();
                            if(resident.worldsOpened()!=1)throw new AssertionError("RAM world was not reused");
                            System.out.println("ABTO_RESIDENT_CASE seed="+seed+" dimension="+dimension+" sequence_ms="+(System.nanoTime()-started)/1_000_000);
                            resident.clearResident();
                        });
                }));
            }
        }
        var done=chain.orTimeout(240,TimeUnit.SECONDS);boolean[] handled={false};
        test.onEachTick(()->{if(!done.isDone()||handled[0])return;handled[0]=true;
            engines.forEach(MemoryGeneration::close);
            CompletableFuture.allOf(engines.stream().map(MemoryGeneration::terminated).toArray(CompletableFuture[]::new)).whenComplete((v,error)->owner.execute(()->{
                try{done.join();if(error!=null)throw new CompletionException(error);if(cases.get()!=12||OrderedGeneration.activeDependencyPositions()!=0)throw new AssertionError("resident audit count/lease cleanup");System.out.println("ABTO_RESIDENT_GENERATION_PASS comparisons=12");test.succeed();}
                catch(Throwable e){e.printStackTrace();test.fail("resident generation: "+e);}
            }));
        });
    }
    private static CompletableFuture<com.abto.core.Snapshot> timed(MemoryGeneration engine,String dimension,int x,int z){
        long started=System.nanoTime();return NoiseGenerationTest.generateReleased(engine,dimension,x,z).thenApply(snapshot->{System.out.println("ABTO_RESIDENT_LATENCY dimension="+dimension+" x="+x+" z="+z+" ms="+(System.nanoTime()-started)/1_000_000);return snapshot;});
    }
    private static void checkEqual(com.abto.core.Snapshot a,com.abto.core.Snapshot b,net.minecraft.server.level.ServerLevel level,String scenario,long seed){
        var report=DeterminismAuditTest.compare(a,b,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
        if(!Boolean.TRUE.equals(report.get("equal")))throw new AssertionError("resident mismatch "+seed+"/"+level.dimension().identifier()+"/"+scenario+" "+report);
    }
}

package com.abto.gametest;

import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.core.Snapshot;
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Compare independent worlds with different batching, histories and residency. */
public final class PristineGenerationTest {
    public static void run(GameTestHelper test) {
        var owner=test.getLevel().getServer();var registry=owner.registryAccess();
        var dimensions=registry.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions();
        var engines=new ArrayList<MemoryGeneration>();var failures=new ArrayList<String>();int[] count={0},lightCount={0};
        CompletableFuture<Void> chain=CompletableFuture.completedFuture(null);
        for(long seed:new long[]{0,42}) {
            var encoded=WorldGenSettings.CODEC.encodeStart(registry.createSerializationContext(JsonOps.INSTANCE),new WorldGenSettings(new WorldOptions(seed,true,false),dimensions)).getOrThrow();
            for(var value:encoded.getAsJsonObject().getAsJsonObject("dimensions").asMap().values())value.getAsJsonObject().getAsJsonObject("generator").addProperty("type",OrderTestRules.codec());
            var fresh=new MemoryGeneration(encoded.toString(),owner,false,true);var resident=new MemoryGeneration(encoded.toString(),owner,true,true);engines.add(fresh);engines.add(resident);
            var litReference=new MemoryGeneration(encoded.toString(),owner,false,false);engines.add(litReference);
            for(String dimension:List.of("minecraft:overworld","minecraft:the_nether","minecraft:the_end")) {
                var level=owner.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(dimension)));
                // Prime a different neighborhood first, then request the two failure coordinates in reverse order.
                chain=chain.thenCompose(v->NoiseGenerationTest.generateReleased(resident,dimension,-3,1).thenCompose(unused->{
                    var right=NoiseGenerationTest.generateReleased(resident,dimension,-2,0);
                    var left=NoiseGenerationTest.generateReleased(resident,dimension,-5,0);
                    return CompletableFuture.allOf(left,right).thenCompose(done->{
                        CompletableFuture<Void> cases=CompletableFuture.completedFuture(null);
                        for(int x:new int[]{-5,-2}){
                            var expected=x==-5?left:right;
                            cases=cases.thenCompose(ignored->NoiseGenerationTest.generateReleased(fresh,dimension,x,0).thenAccept(single->{
                                var result=DeterminismAuditTest.compare(single,expected.join(),level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                                result.put("seed",seed);result.put("dimension",dimension);result.put("x",x);result.put("z",0);
                                System.out.println("ABTO_PRISTINE_CASE "+new Gson().toJson(result));count[0]++;
                                if(!Boolean.TRUE.equals(result.get("equal")))failures.add(seed+"/"+dimension+"/"+x);
                            }));
                        }
                        return cases;
                    });
                }));
                if(seed==0)chain=chain.thenCompose(v->NoiseGenerationTest.generateReleased(resident,dimension,-5,0).thenCompose(baseline->
                    NoiseGenerationTest.generateReleased(litReference,dimension,-5,0).thenAccept(authority->{
                        try {
                            var bytes=com.abto.minecraft.AuthorityChanges.between(baseline,authority,level.registryAccess());
                            var installed=com.abto.minecraft.InitialChanges.apply(baseline,bytes,level.registryAccess());
                            var result=DeterminismAuditTest.compare(authority,installed,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                            System.out.println("ABTO_DEFERRED_LIGHT_CASE "+dimension+" "+new Gson().toJson(result));
                            if(!Boolean.TRUE.equals(result.get("equal")))throw new AssertionError("authoritative lighting catch-up: "+dimension);
                            lightCount[0]++;
                        }catch(java.io.IOException e){throw new CompletionException(e);}
                    })));
                if(seed==0&&dimension.equals("minecraft:overworld"))for(int z:new int[]{514,515}){
                    chain=chain.thenCompose(v->NoiseGenerationTest.generateReleased(resident,dimension,512,z-1).thenCompose(prime->
                        NoiseGenerationTest.generateReleased(resident,dimension,511,z).thenCompose(reused->
                            NoiseGenerationTest.generateReleased(fresh,dimension,511,z).thenAccept(single->{
                                var result=DeterminismAuditTest.compare(single,reused,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                                result.put("seed",seed);result.put("dimension",dimension);result.put("x",511);result.put("z",z);
                                System.out.println("ABTO_PRISTINE_CASE "+new Gson().toJson(result));count[0]++;
                                if(!Boolean.TRUE.equals(result.get("equal")))failures.add("far mushroom regression/"+z);
                            }))));
                }
            }
        }
        var done=chain.orTimeout(300,TimeUnit.SECONDS);boolean[] handled={false};
        test.onEachTick(()->{if(!done.isDone()||handled[0])return;handled[0]=true;
            try{done.join();if(count[0]!=14||lightCount[0]!=3||!failures.isEmpty())throw new AssertionError("pristine matrix: "+count[0]+" failures="+failures);
                System.out.println("ABTO_DEFERRED_LIGHT_PASS comparisons=3");
                System.out.println("ABTO_PRISTINE_PASS comparisons=14");test.succeed();}
            catch(Throwable e){e.printStackTrace();test.fail("Pristine generation: "+e);}finally{engines.forEach(MemoryGeneration::close);}
        });
    }
}

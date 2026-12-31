package com.abto.gametest;

import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.core.*;
import com.mojang.serialization.JsonOps;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Native login work overlaps all 64 play slots; independently decoded cold-world fields must match. */
public final class PrewarmRegionTest {
    private static final Map<MemoryGeneration,PhaseProbe> probes=new ConcurrentHashMap<>();
    private static final class PhaseProbe {
        final boolean cancelRing;CompletableFuture<?> center;int calls;
        PhaseProbe(boolean cancelRing){this.cancelRing=cancelRing;}
    }
    /** Called only by the disposable GameTest mixin, never present in release jars. */
    public static void observe(MemoryGeneration engine,int size,CompletableFuture<?> result,boolean prewarm){
        var p=probes.get(engine);if(!prewarm||p==null)return;
        p.calls++;
        if(p.calls==1){if(size!=1)throw new AssertionError("first prewarm admitted the ring");p.center=result;}
        else if(p.calls==2){
            if(size!=48||!p.center.isDone()||p.center.isCompletedExceptionally())throw new AssertionError("ring began before center completed");
            if(p.cancelRing)engine.close();
        }else throw new AssertionError("unexpected prewarm phase count "+p.calls);
    }
    public static void run(GameTestHelper test) {
        var owner=test.getLevel().getServer();
        var registry=owner.registryAccess();
        var dimensions=registry.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions();
        var json=WorldGenSettings.CODEC.encodeStart(registry.createSerializationContext(JsonOps.INSTANCE),new WorldGenSettings(new WorldOptions(42,true,false),dimensions)).getOrThrow();
        for(var value:json.getAsJsonObject().getAsJsonObject("dimensions").asMap().values())
            value.getAsJsonObject().getAsJsonObject("generator").addProperty("type",OrderTestRules.codec());
        var engines=new ArrayList<MemoryGeneration>();int[] comparisons={0};
        CompletableFuture<Void> chain=CompletableFuture.completedFuture(null);
        for(var dimension:List.of("minecraft:overworld","minecraft:the_nether","minecraft:the_end")) {
            chain=chain.thenCompose(unused->{
                var engine=new MemoryGeneration(json.toString(),owner,true,true);engines.add(engine);
                var cold=new MemoryGeneration(json.toString(),owner,false,true);engines.add(cold);
                boolean staged=Boolean.getBoolean("abto.experimentalStagedPrewarm");
                if(staged)probes.put(engine,new PhaseProbe(false));
                var prewarm=engine.prewarmRegion(dimension,-2,-2,3,staged);
                try{engine.prewarmRegion(dimension,0,0,3);throw new AssertionError("repeated prewarm accepted");}
                catch(IllegalStateException expected){}
                var requests=new ArrayList<ActiveBatch.Submission<Snapshot>>();
                // Submit every play slot before prewarm has finished (native resource
                // setup still needs the server owner currently executing this callback).
                if(prewarm.isDone())throw new AssertionError("overlap fixture completed too early");
                for(int dx=-3;dx<=4;dx++)for(int dz=-3;dz<=4;dz++)requests.add(engine.request(dimension,-2+dx,-2+dz));
                var ready=CompletableFuture.allOf(requests.stream().map(ActiveBatch.Submission::result).toArray(CompletableFuture[]::new));
                return ready.thenCompose(v->prewarm).thenCompose(v->CompletableFuture.allOf(requests.stream().map(ActiveBatch.Submission::released).toArray(CompletableFuture[]::new)))
                    .thenCompose(v->{
                        if(engine.worldsOpened()!=1)throw new AssertionError("adoption replaced native world");
                        if(staged&&probes.get(engine).calls!=2)throw new AssertionError("phase observer inactive");
                        CompletableFuture<Void> audit=CompletableFuture.completedFuture(null);
                        for(int index:new int[]{0,27,63}){
                            int x=-5+index/8,z=-5+index%8;
                            audit=audit.thenCompose(ignored->NoiseGenerationTest.generateReleased(cold,dimension,x,z).thenAccept(expected->{
                                var level=owner.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(dimension)));
                                var fields=DeterminismAuditTest.compare(expected,requests.get(index).result().join(),level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                                if(!Boolean.TRUE.equals(fields.get("equal")))throw new AssertionError("prewarm changed "+dimension+" "+x+","+z+": "+fields);
                                comparisons[0]++;
                            }));
                        }
                        return audit;
                    }).thenCompose(v->{probes.remove(engine);engine.close();cold.close();return CompletableFuture.allOf(engine.terminated(),cold.terminated());});
            });
        }
        if(Boolean.getBoolean("abto.experimentalStagedPrewarm"))chain=chain.thenCompose(v->{
            var engine=new MemoryGeneration(json.toString(),owner,true,true);engines.add(engine);
            var probe=new PhaseProbe(true);probes.put(engine,probe);
            return engine.prewarmRegion("minecraft:overworld",-2,-2,3,true).handle((unused,error)->{
                if(error==null||probe.calls!=2)throw new AssertionError("between-phase disconnect did not cancel expansion");
                return null;
            }).thenCompose(unused->engine.terminated()).thenRun(()->{
                if(engine.worldsOpened()!=1)throw new AssertionError("cancelled ring reopened world");
                probes.remove(engine);
                System.out.println("ABTO_PREWARM_STAGED_CANCEL_PASS center_ready=true ring_not_admitted=true retired=true");
            });
        });
        var done=chain.orTimeout(240,TimeUnit.SECONDS);boolean[] handled={false};
        test.onEachTick(()->{if(!done.isDone()||handled[0])return;handled[0]=true;
            try{done.join();if(comparisons[0]!=9)throw new AssertionError("missing field comparisons");
                if(Boolean.getBoolean("abto.experimentalStagedPrewarm"))System.out.println("ABTO_PREWARM_STAGED_PASS dimensions=3 comparisons=9 retired=true");
                System.out.println("ABTO_PREWARM_REGION_PASS dimensions=3 comparisons=9 play_slots=64 native_roots=49 one_world=true retired=true");test.succeed();}
            catch(Throwable error){error.printStackTrace();test.fail("prewarm region: "+error);}
            finally{engines.forEach(engine->{probes.remove(engine);engine.close();});}
        });
    }
}

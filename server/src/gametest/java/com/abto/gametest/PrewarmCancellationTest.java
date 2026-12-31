package com.abto.gametest;

import com.abto.minecraft.GenerationDescriptor;
import com.abto.minecraft.generation.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;

/** A login can end while the owner-side resource commit waits for native registries. */
public final class PrewarmCancellationTest {
    public static void run(GameTestHelper test){
        var gate=new CompletableFuture<Void>();
        var engine=new MemoryGeneration(com.abto.minecraft.AuthorityDescriptor.of(test.getLevel().getServer()),test.getLevel().getServer(),true,true,gate);
        var before=tags();var load=engine.warmUp();var region=engine.prewarmRegion("minecraft:overworld",0,0,3,Boolean.getBoolean("abto.experimentalStagedPrewarm"));var released=new AtomicBoolean();var handled=new AtomicBoolean();
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
        test.onEachTick(()->{
            if(handled.get())return;
            try{
                if(!released.get()&&engine.resourcesPrepared().isDone()){
                    engine.resourcesPrepared().join();
                    if(load.isDone()||engine.worldsOpened()!=0||!tags().equals(before))throw new AssertionError("resources did not prepare independently of the native registry gate");
                    engine.close();released.set(true);
                    if(gate.isDone())throw new AssertionError("private close changed the external readiness signal");
                }
                if(released.get()&&engine.terminated().isDone()){
                    engine.terminated().join();
                    if(!load.isCompletedExceptionally()||!region.isCompletedExceptionally())throw new AssertionError("cancelled resource load succeeded");
                    if(engine.worldsOpened()!=0||CandidateReloadScope.active()||!tags().equals(before))throw new AssertionError("cancelled prewarm changed static tags or leaked its scope/world");
                    handled.set(true);System.out.println("ABTO_PREWARM_CANCEL_PASS worlds=0 tags_unchanged=true scope_released=true prepared_before_gate=true");test.succeed();
                }else if(System.nanoTime()>deadline)throw new AssertionError("prewarm cancellation waited for resource timeout");
            }catch(Throwable error){handled.set(true);engine.close();error.printStackTrace();test.fail("prewarm cancellation: "+error);}
        });
    }
    private static Map<String,List<?>> tags(){
        var result=new TreeMap<String,List<?>>();
        BuiltInRegistries.BLOCK.getTags().forEach(t->result.put("block/"+t.key().location(),t.stream().toList()));
        BuiltInRegistries.ITEM.getTags().forEach(t->result.put("item/"+t.key().location(),t.stream().toList()));
        return result;
    }
}

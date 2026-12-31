package com.abto.gametest;

import com.abto.core.GenerationGovernor;
import com.abto.minecraft.AbtoConfig;
import com.abto.minecraft.C2meGeneration;
import com.abto.server.ServerRuntime;
import java.util.concurrent.*;
import net.minecraft.server.level.ServerLevel;

/** Exercise the production tick adapter without burning CPU or sleeping a tick.
 * Restore the real governor and pool limit before returning to world ticking. */
final class NativeServerBudgetTest {
    static void run(ServerLevel level){
        var done=new CompletableFuture<Void>();level.getServer().execute(()->{
            try{
                var governor=ServerRuntime.class.getDeclaredField("governor");governor.setAccessible(true);
                var update=ServerRuntime.class.getDeclaredMethod("updateGenerationBudget",long.class,long.class);update.setAccessible(true);
                var previous=governor.get(null);int previousLimit=C2meGeneration.concurrencyLimit();
                int maximum=AbtoConfig.options().generationThreads();
                if(previousLimit<1||maximum>com.abto.server.DedicatedSettings.limits().generationCeiling()||AbtoConfig.options().codecThreads()>com.abto.server.DedicatedSettings.limits().codecCeiling())throw new AssertionError("dedicated ceilings not applied");
                try{
                    governor.set(null,new GenerationGovernor(maximum,35));C2meGeneration.concurrencyLimit(maximum);long now=System.nanoTime();
                    update.invoke(null,40_000_000L,now);
                    if(C2meGeneration.concurrencyLimit()!=Math.max(1,maximum/2))throw new AssertionError("load did not reach actual generation queue");
                    update.invoke(null,20_000_000L,now+1_000_000_000L);
                    if(C2meGeneration.concurrencyLimit()!=Math.max(1,maximum/2))throw new AssertionError("load recovery too early");
                    update.invoke(null,20_000_000L,now+6_000_000_000L);
                    if(C2meGeneration.concurrencyLimit()!=Math.min(maximum,Math.max(1,maximum/2)+1))throw new AssertionError("healthy recovery did not reach actual queue");
                    governor.set(null,null);int unchanged=C2meGeneration.concurrencyLimit();update.invoke(null,100_000_000L,now+8_000_000_000L);
                    if(C2meGeneration.concurrencyLimit()!=unchanged)throw new AssertionError("disabled adaptation changed queue");
                }finally{governor.set(null,previous);C2meGeneration.concurrencyLimit(previousLimit);}
                System.out.println("ABTO_NATIVE_SERVER_BUDGET_PASS max_generation="+maximum+" max_codec="+AbtoConfig.options().codecThreads()+" production_tick_adapter=true pressure_and_recovery=true disabled_preserves_queue=true no_tick_sleep=true restored=true");
                done.complete(null);
            }catch(Throwable error){done.completeExceptionally(error);}
        });
        try{done.get(10,TimeUnit.SECONDS);}catch(Exception error){throw new AssertionError("server budget adapter",error);}
    }
}

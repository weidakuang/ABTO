package com.abto.gametest;

import java.util.concurrent.*;
import java.util.function.*;
import net.minecraft.server.MinecraftServer;

/** Test prototype owner handoff. MinecraftServer.execute can inline on the
 * calling worker after stop; check again INSIDE the dispatched callback too. */
final class NativeFeatureOwner {
    private final Executor dispatch;
    private final BooleanSupplier accepting,isOwner;
    NativeFeatureOwner(MinecraftServer server){this(server::executeIfPossible,()->!server.isStopped(),server::isSameThread);}
    static void requireLive(MinecraftServer server){
        if(server.isStopped()||!server.isSameThread())throw new RejectedExecutionException("native feature owner unavailable");
    }
    NativeFeatureOwner(Executor dispatch,BooleanSupplier accepting,BooleanSupplier isOwner){this.dispatch=dispatch;this.accepting=accepting;this.isOwner=isOwner;}
    <T>CompletableFuture<T> call(Supplier<T> action){
        var result=new CompletableFuture<T>();
        try{
            if(!accepting.getAsBoolean())throw new RejectedExecutionException("native feature owner stopped");
            dispatch.execute(()->{
                if(result.isCancelled())return;
                try{
                    if(!accepting.getAsBoolean())throw new RejectedExecutionException("native feature owner stopped");
                    if(!isOwner.getAsBoolean())throw new RejectedExecutionException("native feature callback left owner thread");
                    result.complete(action.get());
                }catch(Throwable error){result.completeExceptionally(error);}
            });
        }catch(Throwable error){result.completeExceptionally(error);}
        return result;
    }
}

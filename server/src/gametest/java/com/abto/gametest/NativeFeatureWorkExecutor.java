package com.abto.gametest;

import com.abto.core.RegionExecutor;
import java.util.Set;
import java.util.concurrent.*;
import java.util.function.Supplier;
import java.util.function.IntSupplier;

/** Future-returning submission preserves failures if a queued region task is
 * rejected or cancelled. An Executor adapter around submit would lose those
 * failures and leave CompletableFuture.supplyAsync's result pending forever. */
interface NativeFeatureWorkExecutor {
    <T> CompletableFuture<T> submit(IntSupplier priority,Supplier<T> work);
    default <T>CompletableFuture<T> submit(Supplier<T> work){return submit(()->0,work);}
    default void refreshPriorities(){}
    // Legacy/reference executors preserve their own ordering. Reprioritizable
    // pipelines must use the RegionExecutor overload below.
    static NativeFeatureWorkExecutor of(Executor executor){
        return new NativeFeatureWorkExecutor(){
            public <T>CompletableFuture<T> submit(IntSupplier priority,Supplier<T> work){
                try{return CompletableFuture.supplyAsync(work,executor);}
                catch(RejectedExecutionException error){return CompletableFuture.failedFuture(error);}
            }
        };
    }
    static NativeFeatureWorkExecutor of(RegionExecutor executor){
        return new NativeFeatureWorkExecutor(){
            public <T>CompletableFuture<T> submit(IntSupplier priority,Supplier<T> work){
                return executor.submit(priority,Set.of(),Set.of(),()->CompletableFuture.completedFuture(work.get()));
            }
            public void refreshPriorities(){executor.refreshPriorities();}
        };
    }
}

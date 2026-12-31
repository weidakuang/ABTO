package com.abto.gametest;

import com.abto.core.RegionExecutor;
import java.util.concurrent.*;

final class NativeFeatureWorkExecutorTest {
    static void run(){
        var entered=new CompletableFuture<Void>();var proceed=new CompletableFuture<Void>();
        try(var scheduler=new RegionExecutor(1,"abto-stage-lifetime")){
            var executor=NativeFeatureWorkExecutor.of(scheduler);
            var running=executor.submit(()->{entered.complete(null);await(proceed);return 7;});await(entered);
            var queued=executor.submit(()->{throw new AssertionError("closed queued body executed");});
            scheduler.close();failed(queued);
            failed(executor.submit(()->1));
            if(running.isDone())throw new AssertionError("close retired active body");
            proceed.complete(null);if(await(running)!=7)throw new AssertionError("active body result lost");
        }finally{proceed.complete(null);}
        try(var scheduler=new RegionExecutor(1,"abto-stage-failure")){
            var executor=NativeFeatureWorkExecutor.of(scheduler);
            failed(executor.submit(()->{throw new IllegalStateException("injected stage error");}));
            if(await(executor.submit(()->9))!=9)throw new AssertionError("failed stage retained worker");
        }
        System.out.println("ABTO_NATIVE_FEATURE_WORK_EXECUTOR_PASS queued_close_propagated=true rejection_propagated=true running_body_drained=true body_failure_recovered=true");
    }
    private static <T>T await(CompletableFuture<T> f){try{return f.get(10,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError(e);}}
    private static void failed(CompletableFuture<?> f){try{f.get(10,TimeUnit.SECONDS);throw new AssertionError("failure lost");}catch(ExecutionException|CancellationException expected){}catch(Exception e){throw new AssertionError(e);}}
}

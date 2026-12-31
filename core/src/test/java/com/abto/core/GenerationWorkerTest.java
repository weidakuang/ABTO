package com.abto.core;

import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GenerationWorkerTest {
    @Test void nativeContinuationUsesAdmittedWorkerOnly()throws Exception {
        try(var nativePool=Executors.newSingleThreadExecutor();var regions=new RegionExecutor(1,"generation-test")) {
            Thread caller=Thread.currentThread();var worker=new AtomicReference<Thread>();var escaped=new AtomicReference<Executor>();
            assertSame(nativePool,RegionExecutor.continueOnWorker(nativePool));
            var result=regions.submit(0,Set.of(),Set.of(),()->{
                worker.set(Thread.currentThread());escaped.set(RegionExecutor.continueOnWorker(nativePool));
                return CompletableFuture.supplyAsync(Thread::currentThread,escaped.get());
            });
            Thread completed=result.get(5,TimeUnit.SECONDS);
            assertSame(worker.get(),completed);assertNotSame(caller,completed);
            var outside=CompletableFuture.supplyAsync(Thread::currentThread,escaped.get()).get(5,TimeUnit.SECONDS);
            assertNotSame(caller,outside);assertNotSame(worker.get(),outside);
        }
    }
    @Test void escapedContinuationAndFailureCannotRetainScope()throws Exception {
        try(var nativePool=Executors.newSingleThreadExecutor();var regions=new RegionExecutor(1,"scope-test")) {
            var escaped=new AtomicReference<Executor>();var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            var worker=new AtomicReference<Thread>();
            var job=regions.submit(0,Set.of(),Set.of(),()->{
                worker.set(Thread.currentThread());escaped.set(RegionExecutor.continueOnWorker(nativePool));entered.countDown();
                try{if(!release.await(5,TimeUnit.SECONDS))throw new AssertionError("test barrier timed out");}catch(InterruptedException e){throw new CompletionException(e);}
                throw new IllegalStateException("injected stage failure");
            });
            assertTrue(entered.await(5,TimeUnit.SECONDS));
            var continuation=job.handle((v,e)->CompletableFuture.supplyAsync(Thread::currentThread,escaped.get())).thenCompose(v->v);
            release.countDown();assertNotSame(worker.get(),continuation.get(5,TimeUnit.SECONDS));
            assertEquals(0,regions.activeCount());assertSame(nativePool,RegionExecutor.continueOnWorker(nativePool));
        }
    }
    @Test void inlineNativeWorkStillHonorsConcurrencyBound()throws Exception {
        try(var nativePool=Executors.newFixedThreadPool(8);var regions=new RegionExecutor(4,"bounded-test")) {
            var active=new AtomicInteger();var peak=new AtomicInteger();var entered=new CountDownLatch(4);var release=new CountDownLatch(1);
            var jobs=new CompletableFuture<?>[32];
            for(int i=0;i<jobs.length;i++)jobs[i]=regions.submit(0,Set.of(),Set.of(),()->CompletableFuture.runAsync(()->{
                peak.accumulateAndGet(active.incrementAndGet(),Math::max);entered.countDown();
                try{if(!release.await(5,TimeUnit.SECONDS))throw new AssertionError("test barrier timed out");}catch(InterruptedException e){throw new CompletionException(e);}
                finally{active.decrementAndGet();}
            },RegionExecutor.continueOnWorker(nativePool)));
            assertTrue(entered.await(5,TimeUnit.SECONDS));assertEquals(4,regions.activeCount());release.countDown();
            CompletableFuture.allOf(jobs).get(5,TimeUnit.SECONDS);assertEquals(4,peak.get());assertEquals(0,active.get());
        }
    }
}

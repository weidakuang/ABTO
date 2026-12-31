package com.abto.core;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ActiveBatchTest {
    static void await(CountDownLatch latch){try{assertTrue(latch.await(5,TimeUnit.SECONDS));}catch(InterruptedException e){throw new RuntimeException(e);}}
    @Test void streamingRootsReturnIndependentCreditsWhileSharingDuplicateWork() throws Exception {
        var firstNative=new CompletableFuture<Map<Integer,Integer>>();var secondNative=new CompletableFuture<Map<Integer,Integer>>();
        var entered=new CountDownLatch(2);var gate=new CountDownLatch(1);var calls=new AtomicInteger();
        try(var executor=Executors.newSingleThreadScheduledExecutor()) {
            executor.execute(()->await(gate));
            try(var batch=ActiveBatch.<Integer,Integer>streaming(2,executor,(keys,publish)->{
                assertEquals(1,keys.size());calls.incrementAndGet();entered.countDown();
                return keys.getFirst()==1?firstNative:secondNative;
            })) {
                var first=batch.submitTracked(1);var peer=batch.submitTracked(1);var second=batch.submitTracked(2);
                gate.countDown();await(entered);assertEquals(2,calls.get());assertSame(first.released(),peer.released());
                secondNative.complete(Map.of(2,20));assertEquals(20,second.result().get(5,TimeUnit.SECONDS));second.released().get(5,TimeUnit.SECONDS);
                assertFalse(first.result().isDone());assertFalse(first.released().isDone());
                firstNative.complete(Map.of(1,10));assertEquals(10,first.result().get(5,TimeUnit.SECONDS));assertEquals(10,peer.result().get(5,TimeUnit.SECONDS));
                first.released().get(5,TimeUnit.SECONDS);
            }finally{gate.countDown();firstNative.complete(Map.of(1,10));secondNative.complete(Map.of(2,20));}
        }
    }
    @Test void asynchronousRunnerAdmitsReadyWorkWhileAnEarlierNativeTaskWaits() throws Exception {
        var nativeOne=new CompletableFuture<Map<Integer,Integer>>();var entered=new CountDownLatch(1);
        try(var executor=Executors.newSingleThreadScheduledExecutor();var batch=ActiveBatch.<Integer,Integer>asynchronous(2,executor,(keys,publish)->{
            if(keys.contains(1)){entered.countDown();return nativeOne;}
            return CompletableFuture.completedFuture(Map.of(2,20));
        })) {
            var first=batch.submitTracked(1);await(entered);
            var second=batch.submitTracked(2);
            assertEquals(20,second.result().get(5,TimeUnit.SECONDS));second.released().get(5,TimeUnit.SECONDS);
            assertFalse(first.result().isDone());assertFalse(first.released().isDone());
            nativeOne.complete(Map.of(1,10));assertEquals(10,first.result().get(5,TimeUnit.SECONDS));
            first.released().get(5,TimeUnit.SECONDS);
        }
    }
    @Test void asynchronousDisconnectRetainsCapacityUntilNativeCleanup() throws Exception {
        var nativeOne=new CompletableFuture<Map<Integer,Integer>>();var entered=new CountDownLatch(1);
        try(var executor=Executors.newSingleThreadScheduledExecutor();var batch=ActiveBatch.<Integer,Integer>asynchronous(1,executor,(keys,publish)->{
            entered.countDown();return nativeOne;
        })) {
            var first=batch.submitTracked(1);await(entered);batch.close();
            assertTrue(first.result().isCancelled());assertFalse(first.released().isDone());
            nativeOne.complete(Map.of(1,10));first.released().get(5,TimeUnit.SECONDS);
            assertTrue(first.result().isCancelled());
        }
    }
    @Test void readyResultDoesNotWaitForOtherChunksOrReturnCleanupCredit() throws Exception {
        var published=new CountDownLatch(1);var cleanup=new CountDownLatch(1);
        try(var executor=Executors.newSingleThreadScheduledExecutor();var batch=new ActiveBatch<Integer,Integer>(1,executor,(keys,publish)->{
            publish.accept(1,123);published.countDown();await(cleanup);return Map.of(1,123);
        })) {
            try {
                var task=batch.submitTracked(1);await(published);
                assertEquals(123,task.result().get(1,TimeUnit.SECONDS));
                assertFalse(task.released().isDone());
                assertTrue(batch.submit(2).isCompletedExceptionally(),"ready result is still occupying its worker");
                var duplicate=batch.submitTracked(1);
                assertSame(task.released(),duplicate.released());
                cleanup.countDown();assertEquals(123,duplicate.result().get(5,TimeUnit.SECONDS));
                task.released().get(5,TimeUnit.SECONDS);
            }finally{cleanup.countDown();}
        }
    }
    @Test void disconnectAfterPublicationCancelsUnpublishedPeerAndWaitsForCleanup() throws Exception {
        var gate=new CountDownLatch(1);var published=new CountDownLatch(1);var cleanup=new CountDownLatch(1);
        try(var executor=Executors.newSingleThreadScheduledExecutor()) {
            executor.execute(()->await(gate));
            try(var batch=new ActiveBatch<Integer,Integer>(2,executor,(keys,publish)->{
                publish.accept(1,123);published.countDown();await(cleanup);publish.accept(2,456);return Map.of(1,123,2,456);
            })) {
                try {
                    var one=batch.submitTracked(1);var two=batch.submitTracked(2);gate.countDown();await(published);
                    batch.close();assertEquals(123,one.result().join());assertTrue(two.result().isCancelled());
                    assertFalse(one.released().isDone());assertFalse(two.released().isDone());
                    cleanup.countDown();two.released().get(5,TimeUnit.SECONDS);assertTrue(two.result().isCancelled());
                }finally{gate.countDown();cleanup.countDown();}
            }
        }
    }
    @Test void adjacentRequestsShareOnlyCurrentWorkAndCancelledSubscriberDoesNotCancelPeer() throws Exception {
        try(var executor=Executors.newSingleThreadScheduledExecutor()) {
            var gate=new CountDownLatch(1);executor.execute(()->await(gate));
            var calls=new AtomicInteger();var sizes=new CopyOnWriteArrayList<Integer>();
            try(var batch=new ActiveBatch<Integer,Integer>(4,executor,keys->{calls.incrementAndGet();sizes.add(keys.size());var values=new HashMap<Integer,Integer>();keys.forEach(k->values.put(k,k*10));return values;})) {
                var cancelled=batch.submit(1);var peer=batch.submit(1);var two=batch.submit(2);
                cancelled.cancel(false);gate.countDown();
                assertEquals(10,peer.get(5,TimeUnit.SECONDS));assertEquals(20,two.get(5,TimeUnit.SECONDS));assertEquals(List.of(2),sizes);
                assertEquals(10,batch.submit(1).get(5,TimeUnit.SECONDS));
                assertEquals(2,calls.get(),"completed terrain must not be cached");
            }finally{gate.countDown();}
        }
    }
    @Test void unloadBeforeStartSkipsGenerationAndCapacityIsBounded() throws Exception {
        try(var executor=Executors.newSingleThreadScheduledExecutor()) {
            var gate=new CountDownLatch(1);executor.execute(()->await(gate));var calls=new AtomicInteger();
            try(var batch=new ActiveBatch<Integer,Integer>(1,executor,keys->{calls.incrementAndGet();return Map.of(1,1);})) {
                var task=batch.submit(1);var overflow=batch.submit(2);
                assertInstanceOf(RejectedExecutionException.class,assertThrows(CompletionException.class,overflow::join).getCause());
                task.cancel(false);gate.countDown();
                executor.schedule(()->{},50,TimeUnit.MILLISECONDS).get(5,TimeUnit.SECONDS);
                assertEquals(0,calls.get());assertFalse(batch.interested(1));
            }finally{gate.countDown();}
        }
    }
    @Test void disconnectCancelsQueuedAndActiveResultsWithoutInstallingLateCompletion() throws Exception {
        try(var executor=Executors.newSingleThreadScheduledExecutor()) {
            var running=new CountDownLatch(1);var release=new CountDownLatch(1);
            var batch=new ActiveBatch<Integer,Integer>(4,executor,keys->{running.countDown();await(release);return Map.of(1,1);});
            try {
                var active=batch.submit(1);await(running);var queued=batch.submit(2);
                batch.close();assertTrue(active.isCancelled());assertTrue(queued.isCancelled());
                assertFalse(batch.interested(1));release.countDown();
                executor.submit(()->{}).get(5,TimeUnit.SECONDS);
                assertTrue(active.isCancelled());assertTrue(batch.submit(3).isCompletedExceptionally());
            }finally{release.countDown();batch.close();}
        }
    }
    @Test void failedBatchReleasesSlotsForFullSyncAndLaterRetry() throws Exception {
        try(var executor=Executors.newSingleThreadScheduledExecutor();var batch=new ActiveBatch<Integer,Integer>(1,executor,keys->{throw new IllegalStateException("generation failed");})) {
            assertThrows(ExecutionException.class,()->batch.submit(1).get(5,TimeUnit.SECONDS));
            var retry=batch.submit(2);
            assertInstanceOf(IllegalStateException.class,assertThrows(ExecutionException.class,()->retry.get(5,TimeUnit.SECONDS)).getCause());
        }
    }
    @Test void cancellationDoesNotReturnWorkerCreditUntilTheRunnerActuallyExits() throws Exception {
        var entered=new CountDownLatch(1);var finish=new CountDownLatch(1);
        try(var executor=Executors.newSingleThreadScheduledExecutor();var batch=new ActiveBatch<Integer,Integer>(1,executor,keys->{entered.countDown();await(finish);return Map.of(1,1);})) {
            try {
                var task=batch.submitTracked(1);await(entered);task.result().cancel(false);
                assertFalse(task.released().isDone(),"cancel is not completion of the RAM world lifecycle");
                var blocked=batch.submitTracked(2);assertTrue(blocked.result().isCompletedExceptionally());assertTrue(blocked.released().isDone());
                finish.countDown();task.released().get(5,TimeUnit.SECONDS);
                assertTrue(task.result().isCancelled());
            }finally{finish.countDown();}
        }
    }
    @Test void disconnectReleasesQueuedCreditsButRetainsRunningCreditUntilCleanup() throws Exception {
        var entered=new CountDownLatch(1);var finish=new CountDownLatch(1);
        try(var executor=Executors.newSingleThreadScheduledExecutor();var batch=new ActiveBatch<Integer,Integer>(2,executor,keys->{entered.countDown();await(finish);return Map.of(1,1);})) {
            try {
                var active=batch.submitTracked(1);await(entered);var queued=batch.submitTracked(2);batch.close();
                assertTrue(queued.released().isDone());assertFalse(active.released().isDone());
                finish.countDown();active.released().get(5,TimeUnit.SECONDS);
            }finally{finish.countDown();}
        }
    }
}

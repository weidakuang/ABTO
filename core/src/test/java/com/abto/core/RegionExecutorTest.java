package com.abto.core;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class RegionExecutorTest {
    @Test void footprintCopiesIgnoreCallerMutationAndKeepEqualTokensConflicting() throws Exception {
        try(var pool=new RegionExecutor(1,4,"footprint-copy")){
            var a=new RegionExecutor.Token(new String("world"),Long.MIN_VALUE);
            var equalA=new RegionExecutor.Token(new String("world"),Long.MIN_VALUE);
            var b=new RegionExecutor.Token("world",-1L);
            var blocker=new CompletableFuture<String>();var entered=new CountDownLatch(1);
            pool.submit(0,Set.of(),Set.of(a),()->{entered.countDown();return blocker;});
            assertTrue(entered.await(2,TimeUnit.SECONDS));
            var reads=new HashSet<>(Set.of(equalA));var writes=new HashSet<>(Set.of(b));
            var ownerGate=new CompletableFuture<String>();var ownerStarted=new CountDownLatch(1);
            var owner=pool.submit(0,reads,writes,()->{ownerStarted.countDown();return ownerGate;});
            reads.clear();writes.clear();
            var followerStarted=new AtomicBoolean();
            var follower=pool.submit(1,Set.of(b),Set.of(),()->{followerStarted.set(true);return CompletableFuture.completedFuture("follower");});
            assertEquals("elsewhere",pool.submit(9,Set.of(),Set.of(new RegionExecutor.Token("another world",Long.MIN_VALUE)),()->CompletableFuture.completedFuture("elsewhere")).get(2,TimeUnit.SECONDS));
            assertEquals(1,ownerStarted.getCount());assertFalse(followerStarted.get());
            blocker.complete("released");assertTrue(ownerStarted.await(2,TimeUnit.SECONDS));assertFalse(followerStarted.get());
            ownerGate.complete("owner");assertEquals("owner",owner.get(2,TimeUnit.SECONDS));assertEquals("follower",follower.get(2,TimeUnit.SECONDS));
        }
    }
    @Test void reusedBlockedStoragePreservesTransitiveFairnessAndDoesNotKeepOldBarriers() throws Exception {
        try(var pool=new RegionExecutor(1,8,"blocked-chain")){
            var a=new RegionExecutor.Token("world",1);var b=new RegionExecutor.Token("world",2);var c=new RegionExecutor.Token("world",3);
            for(int pass=0;pass<16;pass++){
                var firstGate=new CompletableFuture<Integer>();var secondGate=new CompletableFuture<Integer>();var thirdGate=new CompletableFuture<Integer>();
                var started=new CountDownLatch(1);var secondStarted=new CountDownLatch(1);var thirdStarted=new CountDownLatch(1);var lastStarted=new AtomicBoolean();
                pool.submit(0,Set.of(a),Set.of(),()->{started.countDown();return firstGate;});assertTrue(started.await(2,TimeUnit.SECONDS));
                var second=pool.submit(0,Set.of(),Set.of(a,b),()->{secondStarted.countDown();return secondGate;});
                var third=pool.submit(0,Set.of(b,c),Set.of(),()->{thirdStarted.countDown();return thirdGate;});
                var last=pool.submit(0,Set.of(),Set.of(c),()->{lastStarted.set(true);return CompletableFuture.completedFuture(4);});
                assertEquals(5,pool.submit(9,Set.of(),Set.of(),()->CompletableFuture.completedFuture(5)).get(2,TimeUnit.SECONDS));
                assertFalse(lastStarted.get());assertEquals(1,thirdStarted.getCount());
                firstGate.complete(1);assertTrue(secondStarted.await(2,TimeUnit.SECONDS));assertEquals(1,thirdStarted.getCount());assertFalse(lastStarted.get());
                secondGate.complete(2);assertTrue(thirdStarted.await(2,TimeUnit.SECONDS));assertFalse(lastStarted.get());
                thirdGate.complete(3);assertEquals(2,second.get(2,TimeUnit.SECONDS));assertEquals(3,third.get(2,TimeUnit.SECONDS));assertEquals(4,last.get(2,TimeUnit.SECONDS));
                assertEquals(0,pool.activeCount());assertEquals(0,pool.pendingCount());
            }
        }
    }
    @Test void bothIntersectionSizesAndConflictingDirectionsRespectWorldAndPosition() throws Exception {
        var positions=new HashSet<RegionExecutor.Token>();
        for(int i=-16;i<16;i++)positions.add(new RegionExecutor.Token("world",((long)i<<32)|(i&0xffffffffL)));
        var point=new RegionExecutor.Token("world",-1L);
        for(boolean largeFirst:new boolean[]{false,true})for(boolean firstWrites:new boolean[]{false,true}){
            try(var pool=new RegionExecutor(1,3,"footprint-directions")){
                Set<RegionExecutor.Token> held=largeFirst?positions:Set.of(point),next=largeFirst?Set.of(point):positions;
                var gate=new CompletableFuture<Integer>();var started=new CountDownLatch(1);var later=new AtomicBoolean();
                pool.submit(0,firstWrites?Set.of():held,firstWrites?held:Set.of(),()->{started.countDown();return gate;});
                assertTrue(started.await(2,TimeUnit.SECONDS));
                var result=pool.submit(0,firstWrites?next:Set.of(),firstWrites?Set.of():next,()->{later.set(true);return CompletableFuture.completedFuture(2);});
                assertEquals(3,pool.submit(1,Set.of(),Set.of(new RegionExecutor.Token("other",-1L)),()->CompletableFuture.completedFuture(3)).get(2,TimeUnit.SECONDS));
                assertFalse(later.get());gate.complete(1);assertEquals(2,result.get(2,TimeUnit.SECONDS));
            }
        }
    }
    @Test void loweringCpuAdmissionDoesNotInterruptRunningWorkOrAdmitAnother() throws Exception {
        var a=new CountDownLatch(1);var b=new CountDownLatch(1);var entered=new CountDownLatch(2);
        try(var pool=new RegionExecutor(2,4,"adaptive-admission")){
            var first=pool.submit(0,Set.of(),Set.of(),()->{entered.countDown();awaitLatch(a);return CompletableFuture.completedFuture(1);});
            var second=pool.submit(0,Set.of(),Set.of(),()->{entered.countDown();awaitLatch(b);return CompletableFuture.completedFuture(2);});
            assertTrue(entered.await(2,TimeUnit.SECONDS));pool.concurrencyLimit(1);
            var started=new AtomicBoolean();var queued=pool.submit(0,Set.of(),Set.of(),()->{started.set(true);return CompletableFuture.completedFuture(3);});
            assertFalse(first.isDone());assertFalse(second.isDone());assertFalse(started.get());
            a.countDown();assertEquals(1,first.get(2,TimeUnit.SECONDS));
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
            while(pool.executingCount()!=1&&System.nanoTime()<deadline)Thread.sleep(1);
            assertEquals(1,pool.executingCount());assertFalse(started.get());
            pool.concurrencyLimit(2);assertEquals(3,queued.get(2,TimeUnit.SECONDS));assertFalse(second.isDone());
            b.countDown();assertEquals(2,second.get(2,TimeUnit.SECONDS));
            assertThrows(IllegalArgumentException.class,()->pool.concurrencyLimit(0));
            assertThrows(IllegalArgumentException.class,()->pool.concurrencyLimit(3));assertEquals(2,pool.concurrencyLimit());
        }finally{a.countDown();b.countDown();}
    }
    @Test void adaptiveLimitKeepsAsyncFootprintsAndPriorityOrder() throws Exception {
        try(var pool=new RegionExecutor(2,4,"adaptive-ownership")){
            var token=new RegionExecutor.Token("world",8);var hold=new CompletableFuture<String>();var entered=new CountDownLatch(1);
            var first=pool.submit(0,Set.of(),Set.of(token),()->{entered.countDown();return hold;});assertTrue(entered.await(2,TimeUnit.SECONDS));
            pool.concurrencyLimit(1);
            var conflicting=new AtomicBoolean();var next=pool.submit(0,Set.of(token),Set.of(),()->{conflicting.set(true);return CompletableFuture.completedFuture("safe");});
            assertEquals("independent",pool.submit(10,Set.of(),Set.of(),()->CompletableFuture.completedFuture("independent")).get(2,TimeUnit.SECONDS));
            first.cancel(false);assertFalse(conflicting.get());hold.complete("finished");assertEquals("safe",next.get(2,TimeUnit.SECONDS));
        }
    }
    private static void awaitLatch(CountDownLatch latch){try{if(!latch.await(2,TimeUnit.SECONDS))throw new AssertionError("worker gate timeout");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}}
    @Test void asyncOwnershipDoesNotOccupyTheOnlyCpuWorker() throws Exception {
        try(var pool=new RegionExecutor(1,2,"split-capacity")) {
            var token=new RegionExecutor.Token("world",1);
            var release=new CompletableFuture<String>();var entered=new CountDownLatch(1);
            var first=pool.submit(0,Set.of(),Set.of(token),()->{entered.countDown();return release;});
            assertTrue(entered.await(2,TimeUnit.SECONDS));
            var conflictingStarted=new AtomicBoolean();
            var conflicting=pool.submit(0,Set.of(token),Set.of(),()->{
                conflictingStarted.set(true);return CompletableFuture.completedFuture("protected");
            });
            assertEquals("cpu available",pool.submit(0,Set.of(),Set.of(new RegionExecutor.Token("world",2)),
                ()->CompletableFuture.completedFuture("cpu available")).get(2,TimeUnit.SECONDS));
            first.cancel(false);assertFalse(conflictingStarted.get());
            release.complete("done");assertEquals("protected",conflicting.get(2,TimeUnit.SECONDS));
        }
    }

    @Test void asynchronousOwnershipRemainsBoundedAndFailureFreesCapacity() throws Exception {
        try(var pool=new RegionExecutor(1,2,"bounded-ownership")) {
            var one=new CompletableFuture<String>();var two=new CompletableFuture<String>();
            var entered=new CountDownLatch(2);var thirdStarted=new AtomicBoolean();
            var first=pool.submit(0,Set.of(),Set.of(),()->{entered.countDown();return one;});
            var second=pool.submit(0,Set.of(),Set.of(),()->{entered.countDown();return two;});
            assertTrue(entered.await(2,TimeUnit.SECONDS));assertEquals(2,pool.activeCount());
            var third=pool.submit(0,Set.of(),Set.of(),()->{thirdStarted.set(true);return CompletableFuture.completedFuture("third");});
            assertFalse(thirdStarted.get());assertEquals(1,pool.pendingCount());
            one.completeExceptionally(new IllegalStateException("codec failed"));
            assertThrows(ExecutionException.class,()->first.get(2,TimeUnit.SECONDS));
            assertEquals("third",third.get(2,TimeUnit.SECONDS));
            two.complete("second");assertEquals("second",second.get(2,TimeUnit.SECONDS));
        }
    }

    @Test void queuedPrioritiesCanRiseAndFallWithoutBreakingHeapOrder() throws Exception {
        try(var pool=new RegionExecutor(1,"reprioritize")) {
            var gate=new CompletableFuture<String>();var entered=new CountDownLatch(1);
            pool.submit(0,Set.of(),Set.of(),()->{entered.countDown();return gate;});
            assertTrue(entered.await(2,TimeUnit.SECONDS));
            var promoted=new AtomicInteger(50);var demoted=new AtomicInteger(0);
            var order=new CopyOnWriteArrayList<String>();
            var a=pool.submit(promoted::get,Set.of(),Set.of(),()->{order.add("promoted");return CompletableFuture.completedFuture("a");});
            var b=pool.submit(demoted::get,Set.of(),Set.of(),()->{order.add("demoted");return CompletableFuture.completedFuture("b");});
            var c=pool.submit(10,Set.of(),Set.of(),()->{order.add("middle");return CompletableFuture.completedFuture("c");});
            promoted.set(-1);demoted.set(100);pool.refreshPriorities();gate.complete("open");
            CompletableFuture.allOf(a,b,c).get(2,TimeUnit.SECONDS);
            assertEquals(List.of("promoted","middle","demoted"),order);
        }
    }

    @Test void closingDoesNotPublishOrUnlockAnAsyncStageEarly() throws Exception {
        var pool=new RegionExecutor(1,2,"closing-ownership");
        var gate=new CompletableFuture<String>();var entered=new CountDownLatch(1);
        var token=new RegionExecutor.Token("world",1);
        var first=pool.submit(0,Set.of(),Set.of(token),()->{entered.countDown();return gate;});
        assertTrue(entered.await(2,TimeUnit.SECONDS));
        var queued=pool.submit(0,Set.of(token),Set.of(),()->CompletableFuture.completedFuture("bad"));
        pool.close();assertTrue(queued.isCompletedExceptionally());assertFalse(first.isDone());assertEquals(1,pool.activeCount());
        gate.complete("safe");assertEquals("safe",first.get(2,TimeUnit.SECONDS));assertEquals(0,pool.activeCount());
    }
    @Test void queuedWriterPreventsConflictingReadersFromOvertaking() throws Exception {
        try(var pool=new RegionExecutor(4,"test-fairness")) {
            var a=new RegionExecutor.Token("world",1);var b=new RegionExecutor.Token("world",2);
            var readerGate=new CompletableFuture<String>();var writerGate=new CompletableFuture<String>();
            var readerStarted=new CountDownLatch(1);var writerStarted=new CountDownLatch(1);var laterReader=new AtomicBoolean();
            pool.submit(0,Set.of(a),Set.of(),()->{readerStarted.countDown();return readerGate;});
            assertTrue(readerStarted.await(2,TimeUnit.SECONDS));
            var writer=pool.submit(0,Set.of(),Set.of(a,b),()->{writerStarted.countDown();return writerGate;});
            var reader=pool.submit(0,Set.of(b),Set.of(),()->{laterReader.set(true);return CompletableFuture.completedFuture("reader");});
            assertEquals("independent",pool.submit(0,Set.of(),Set.of(new RegionExecutor.Token("elsewhere",1)),()->CompletableFuture.completedFuture("independent")).get(2,TimeUnit.SECONDS));
            assertFalse(laterReader.get());assertEquals(1,writerStarted.getCount());
            readerGate.complete("released");assertTrue(writerStarted.await(2,TimeUnit.SECONDS));assertFalse(laterReader.get());
            writerGate.complete("writer");assertEquals("writer",writer.get(2,TimeUnit.SECONDS));assertEquals("reader",reader.get(2,TimeUnit.SECONDS));
        }
    }

    @Test void overlappingReadersRunTogether() throws Exception {
        try(var pool=new RegionExecutor(2,"test-readers")) {
            var token=new RegionExecutor.Token("world",17);var started=new CountDownLatch(2);var gate=new CompletableFuture<String>();
            var one=pool.submit(0,Set.of(token),Set.of(),()->{started.countDown();return gate;});
            var two=pool.submit(0,Set.of(token),Set.of(),()->{started.countDown();return gate;});
            assertTrue(started.await(2,TimeUnit.SECONDS));gate.complete("done");
            assertEquals("done",one.get(2,TimeUnit.SECONDS));assertEquals("done",two.get(2,TimeUnit.SECONDS));
        }
    }
    @Test void ownershipSurvivesAsyncReturnAndSubscriberCancellation() throws Exception {
        try(var pool=new RegionExecutor(4,"test-gen")) {
            var token=new RegionExecutor.Token("world",1);var gate=new CompletableFuture<String>();
            var started=new CountDownLatch(1);var second=new AtomicBoolean();
            var first=pool.submit(0,Set.of(),Set.of(token),()->{started.countDown();return gate;});
            assertTrue(started.await(2,TimeUnit.SECONDS));
            var next=pool.submit(0,Set.of(token),Set.of(),()->{second.set(true);return CompletableFuture.completedFuture("next");});
            first.cancel(false);assertFalse(second.get());
            assertEquals("independent",pool.submit(0,Set.of(),Set.of(new RegionExecutor.Token("world",2)),()->CompletableFuture.completedFuture("independent")).get(2,TimeUnit.SECONDS));
            assertFalse(second.get());gate.complete("first");assertEquals("next",next.get(2,TimeUnit.SECONDS));
        }
    }
}

package com.abto.core;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OwnerMailboxTest {
    @Test void deliversBeforeAnotherTickOnTheOwnerThread() throws Exception {
        var delivered=new CompletableFuture<String>();var caller=Thread.currentThread();
        try(var owner=Executors.newSingleThreadExecutor(Thread.ofPlatform().name("test-world-owner").factory());
            var mailbox=new OwnerMailbox<String>(8,4,owner,value->{
                assertNotSame(caller,Thread.currentThread());assertEquals("test-world-owner",Thread.currentThread().getName());
                delivered.complete(value);
            },delivered::completeExceptionally)) {
            mailbox.submit("proof");assertEquals("proof",delivered.get(5,TimeUnit.SECONDS));
            // No tick callback was required to make the proof visible to the world owner.
        }
    }
    @Test void preservesOrderAndPerTickBudgetUnderBurstAndReentrantSubmission() {
        var tasks=new ArrayDeque<Runnable>();var delivered=new ArrayList<Integer>();var failure=new AtomicReference<Throwable>();
        var holder=new AtomicReference<OwnerMailbox<Integer>>();
        try(var mailbox=new OwnerMailbox<Integer>(4,2,tasks::add,value->{
            delivered.add(value);if(value==1)holder.get().submit(3);
        },failure::set)) {
            holder.set(mailbox);mailbox.submit(1);mailbox.submit(2);
            assertEquals(1,tasks.size());tasks.removeFirst().run();assertEquals(List.of(1,2),delivered);
            mailbox.submit(4);mailbox.submit(5);mailbox.submit(6);
            assertThrows(RejectedExecutionException.class,()->mailbox.submit(7));assertTrue(tasks.isEmpty());
            mailbox.nextTick();tasks.removeFirst().run();assertEquals(List.of(1,2,3,4),delivered);
            assertTrue(tasks.isEmpty());mailbox.nextTick();tasks.removeFirst().run();assertEquals(List.of(1,2,3,4,5,6),delivered);
            mailbox.submit(7);assertTrue(tasks.isEmpty());mailbox.nextTick();tasks.removeFirst().run();assertEquals(7,delivered.getLast());
            assertNull(failure.get());
        }
    }
    @Test void closingOrHandlerFailureCannotDeliverQueuedLateProofs() {
        var tasks=new ArrayDeque<Runnable>();var delivered=new ArrayList<Integer>();var failure=new AtomicReference<Throwable>();
        try(var mailbox=new OwnerMailbox<Integer>(8,4,tasks::add,value->{delivered.add(value);},failure::set)) {
            mailbox.submit(1);mailbox.close();tasks.removeFirst().run();mailbox.submit(2);mailbox.nextTick();
            assertTrue(delivered.isEmpty());assertTrue(tasks.isEmpty());assertNull(failure.get());
        }
        try(var mailbox=new OwnerMailbox<Integer>(8,4,tasks::add,value->{throw new IllegalArgumentException("invalid proof");},failure::set)) {
            mailbox.submit(1);mailbox.submit(2);tasks.removeFirst().run();mailbox.nextTick();
            assertInstanceOf(IllegalArgumentException.class,failure.get());assertTrue(tasks.isEmpty());
        }
    }
}

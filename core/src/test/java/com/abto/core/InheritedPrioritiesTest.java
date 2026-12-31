package com.abto.core;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InheritedPrioritiesTest {
    private static Map<String,Integer> expand(Map<String,Integer> roots){
        var result=new HashMap<>(roots);
        for(var entry:roots.entrySet())result.merge("dependency",entry.getValue(),Math::min);
        return result;
    }
    @Test void sharedDependencyRetainsOtherSubscribersAndCanDemote(){
        var queue=new ArrayDeque<Runnable>();var one=new Object();var two=new Object();
        try(var priorities=new InheritedPriorities<String>(queue::add,InheritedPrioritiesTest::expand,()->{},e->{throw e;})){
            priorities.replace(one,Map.of("near",-3));priorities.replace(two,Map.of("far",7));
            assertEquals(1,queue.size());queue.remove().run();assertEquals(-3,priorities.priority("dependency"));
            priorities.replace(one,Map.of("near",20));queue.remove().run();assertEquals(7,priorities.priority("dependency"));
            priorities.remove(two);queue.remove().run();assertEquals(20,priorities.priority("dependency"));
            priorities.remove(one);queue.remove().run();assertEquals(0,priorities.ownerCount());assertEquals(Integer.MAX_VALUE,priorities.priority("dependency"));
        }
    }
    @Test void cancellationDuringExpansionCannotPublishOldWorld()throws Exception {
        try(var executor=Executors.newSingleThreadExecutor()){
            var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var done=new CountDownLatch(1);
            var owner=new Object();var errors=new AtomicReference<RuntimeException>();
            try(var priorities=new InheritedPriorities<String>(executor,roots->{
                entered.countDown();try{if(!release.await(3,TimeUnit.SECONDS))throw new IllegalStateException("timeout");}
                catch(InterruptedException e){throw new CompletionException(e);}return expand(roots);
            },done::countDown,errors::set)){
                priorities.replace(owner,Map.of("old-world",0));assertTrue(entered.await(2,TimeUnit.SECONDS));
                priorities.remove(owner);release.countDown();executor.submit(()->{}).get(3,TimeUnit.SECONDS);
                assertNull(errors.get());assertEquals(Integer.MAX_VALUE,priorities.priority("old-world"));
                assertEquals(Integer.MAX_VALUE,priorities.priority("dependency"));assertEquals(0,priorities.ownerCount());
            }
        }
    }
    @Test void updatesCoalesceAndClosingDropsAllReferences(){
        var queue=new ArrayDeque<Runnable>();var expanded=new AtomicInteger();var owner=new Object();
        var priorities=new InheritedPriorities<String>(queue::add,roots->{expanded.incrementAndGet();return expand(roots);},()->{},e->{throw e;});
        for(int i=0;i<100;i++)priorities.replace(owner,Map.of("root",i));
        assertEquals(1,queue.size());queue.remove().run();assertEquals(1,expanded.get());assertEquals(99,priorities.priority("dependency"));
        priorities.replace(owner,Map.of("root",100));priorities.close();queue.remove().run();
        assertEquals(0,priorities.ownerCount());assertEquals(Integer.MAX_VALUE,priorities.priority("dependency"));
    }
    @Test void promotedDependencyActuallyOvertakesQueuedBackgroundWork()throws Exception {
        var queue=new ArrayDeque<Runnable>();var owner=new Object();var done=new CompletableFuture<Void>();var entered=new CountDownLatch(1);
        try(var pool=new RegionExecutor(1,"inherited-priority")){
            var order=new CopyOnWriteArrayList<String>();
            try(var priorities=new InheritedPriorities<String>(queue::add,InheritedPrioritiesTest::expand,pool::refreshPriorities,e->{throw e;})){
                pool.submit(0,Set.of(),Set.of(),()->{entered.countDown();return done;});assertTrue(entered.await(2,TimeUnit.SECONDS));
                var background=pool.submit(5,Set.of(),Set.of(),()->{order.add("background");return CompletableFuture.completedFuture(null);});
                var dependency=pool.submit(()->priorities.priority("dependency"),Set.of(),Set.of(),()->{order.add("dependency");return CompletableFuture.completedFuture(null);});
                priorities.replace(owner,Map.of("urgent",-3));queue.remove().run();done.complete(null);
                CompletableFuture.allOf(background,dependency).get(2,TimeUnit.SECONDS);assertEquals(List.of("dependency","background"),order);
            }
        }
    }
}

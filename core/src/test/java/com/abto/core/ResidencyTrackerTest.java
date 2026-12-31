package com.abto.core;

import org.junit.jupiter.api.Test;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class ResidencyTrackerTest {
    private record Position(int dimension,int x,int z){}
    private static Set<Position> footprint(Position p,int radius){
        var keys=new HashSet<Position>();for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++)keys.add(new Position(p.dimension,p.x+dx,p.z+dz));return keys;
    }
    @Test void movingViewMatchesIndependentFullRebuild(){
        for(int radius:new int[]{0,1})for(int capacity:new int[]{1,17,2048}){
            var actual=new ResidencyTracker<Position>(capacity,p->footprint(p,radius));
            var centers=new LinkedHashSet<Position>();var tickets=new HashSet<Position>();var random=new SplittableRandom(42);
            for(int step=0;step<8000;step++){
                var p=new Position(random.nextInt(3),random.nextInt(-40,41),random.nextInt(-40,41));
                switch(step%71){
                    case 0->{actual.clear();centers.clear();}
                    case 1,2,3->{assertEquals(centers.remove(p),actual.forget(p));}
                    default->{actual.retain(p);centers.remove(p);centers.add(p);if(centers.size()>capacity)centers.removeFirst();}
                }
                if(step%5!=0)continue;
                actual.drain((key,add)->{if(add)assertTrue(tickets.add(key));else assertTrue(tickets.remove(key));});
                var expected=new HashSet<Position>();for(var center:centers)expected.addAll(footprint(center,radius));
                assertEquals(expected,tickets);assertEquals(centers.size(),actual.centers());assertEquals(expected.size(),actual.roots());
                actual.drain((key,add)->fail("unchanged residency repeated a ticket"));
            }
            actual.clear();actual.drain((key,add)->{assertFalse(add);assertTrue(tickets.remove(key));});assertTrue(tickets.isEmpty());
        }
    }
    @Test void capacityLruAndSharedNeighbors(){
        var tracker=new ResidencyTracker<Position>(2,p->footprint(p,1));var a=new Position(0,0,0);var b=new Position(0,1,0);var c=new Position(0,2,0);
        var tickets=new HashSet<Position>();java.util.function.BiConsumer<Position,Boolean> apply=(p,add)->{if(add)assertTrue(tickets.add(p));else assertTrue(tickets.remove(p));};
        tracker.retain(a);tracker.retain(b);tracker.drain(apply);assertEquals(12,tickets.size());
        tracker.retain(a);tracker.retain(c);tracker.drain(apply);var expected=new HashSet<>(footprint(a,1));expected.addAll(footprint(c,1));assertEquals(expected,tickets);
        assertFalse(tracker.forget(b));assertTrue(tracker.forget(a));tracker.drain(apply);assertEquals(footprint(c,1),tickets);
        tracker.forget(c);tracker.retain(c);tracker.drain((p,add)->fail("remove/add should cancel before drain"));
        tracker.reset();assertEquals(0,tracker.centers());assertEquals(0,tracker.roots());tracker.drain((p,add)->fail("destroyed world got callback"));
        tickets.clear();tracker.retain(c);tracker.drain(apply);assertEquals(footprint(c,1),tickets);
    }
    @Test void callbackFailureCanRetryWithoutDuplicatingSuccess(){
        var tracker=new ResidencyTracker<Integer>(4,Set::of);tracker.retain(1);tracker.retain(2);tracker.retain(3);
        var tickets=new HashSet<Integer>();var callbacks=new AtomicInteger();
        assertThrows(IllegalStateException.class,()->tracker.drain((key,add)->{if(callbacks.incrementAndGet()==2)throw new IllegalStateException("ticket unavailable");assertTrue(tickets.add(key));}));
        assertEquals(1,tickets.size());tracker.drain((key,add)->{assertTrue(add);assertTrue(tickets.add(key));});assertEquals(Set.of(1,2,3),tickets);
        tracker.clear();assertThrows(IllegalStateException.class,()->tracker.drain((key,add)->{throw new IllegalStateException("remove unavailable");}));
        tracker.drain((key,add)->{assertFalse(add);assertTrue(tickets.remove(key));});assertTrue(tickets.isEmpty());
    }
    @Test void repeatTouchesDoNotRebuildFootprints(){
        var count=new AtomicInteger();var tracker=new ResidencyTracker<Integer>(2048,k->{count.incrementAndGet();return Set.of(k);});
        for(int i=0;i<1024;i++)tracker.retain(i);
        tracker.drain((k,add)->assertTrue(add));assertEquals(1024,count.get());
        for(int i=0;i<10000;i++)tracker.retain(i%1024);
        tracker.drain((k,add)->fail("touch changed membership"));assertEquals(1024,count.get());
    }
    @Test void isolatedBookkeepingCost(){
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();if(!bean.isThreadCpuTimeEnabled())bean.setThreadCpuTimeEnabled(true);
        var path=new ArrayList<Position>();for(int x=0;x<32;x++)for(int z=0;z<32;z++)path.add(new Position(0,x,z));
        long[][] costs=new long[2][9],bytes=new long[2][9];
        for(int round=-8;round<9;round++)for(int turn=0;turn<2;turn++){
            int kind=(round+turn)&1;long allocated=bean.getThreadAllocatedBytes(Thread.currentThread().threadId()),start=bean.getCurrentThreadCpuTime();
            if(kind==0){
                var centers=new LinkedHashSet<Position>();var applied=new HashSet<Position>();
                for(var p:path){centers.remove(p);centers.add(p);for(int repeat=0;repeat<2;repeat++){
                    var needed=new HashSet<Position>(centers);applied.addAll(needed);for(var old:List.copyOf(applied))if(!needed.contains(old))applied.remove(old);
                }}assertEquals(1024,applied.size());
            }else{
                var tracker=new ResidencyTracker<Position>(2048,Set::of);var applied=new HashSet<Position>();
                for(var p:path){tracker.retain(p);for(int repeat=0;repeat<2;repeat++)tracker.drain((k,add)->{if(add)applied.add(k);else applied.remove(k);});}assertEquals(1024,applied.size());
            }
            long cpu=bean.getCurrentThreadCpuTime()-start,allocation=bean.getThreadAllocatedBytes(Thread.currentThread().threadId())-allocated;
            if(round>=0){costs[kind][round]=cpu;bytes[kind][round]=allocation;}
        }
        for(var v:costs)Arrays.sort(v);for(var v:bytes)Arrays.sort(v);
        System.out.println("ABTO_RESIDENCY_BOOKKEEPING_COST roots=1024 rebuild_cpu_ns="+costs[0][4]+" incremental_cpu_ns="+costs[1][4]+" rebuild_bytes="+bytes[0][4]+" incremental_bytes="+bytes[1][4]+" excludes_native_ticks=true samples=9");
    }
}

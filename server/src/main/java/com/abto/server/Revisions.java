package com.abto.server;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.level.ServerLevel;

/** Revisions exist only for active transfers. Unrelated chunks cannot invalidate a candidate. */
public final class Revisions {
    private record Key(ServerLevel level,long position){}
    private static final class Entry {final AtomicLong version=new AtomicLong(sequence.incrementAndGet());int references;}
    private static final AtomicLong sequence=new AtomicLong();
    private static final ConcurrentHashMap<Key,Entry> active=new ConcurrentHashMap<>();
    private Revisions(){}
    public static synchronized Watch watch(ServerLevel level,long position) {
        var key=new Key(level,position);var entry=active.computeIfAbsent(key,k->new Entry());entry.references++;return new Watch(key,entry);
    }
    public static void changed(ServerLevel level,long position){var e=active.get(new Key(level,position));if(e!=null)e.version.accumulateAndGet(sequence.incrementAndGet(),Math::max);}
    public static final class Watch implements AutoCloseable {
        private final Key key;private final Entry entry;private boolean closed;
        private Watch(Key key,Entry entry){this.key=key;this.entry=entry;}
        public long version(){return entry.version.get();}
        @Override public void close(){synchronized(Revisions.class){if(closed)return;closed=true;if(--entry.references==0)active.remove(key,entry);}}
    }
    public static int activeCount(){return active.size();}
    public static synchronized void clear(){active.clear();}
}

package com.abto.core;

import java.util.*;
import java.util.function.*;

/** Owner-thread live residency metadata only; never stores chunks or results.
 * Footprints must be deterministic. Ticket callbacks must not reenter this tracker.
 */
public final class ResidencyTracker<K> {
    private final int capacity;
    private final Function<K,Set<K>> footprint;
    private final LinkedHashMap<K,Set<K>> centers=new LinkedHashMap<>();
    private final Map<K,Integer> references=new HashMap<>();
    private final Set<K> applied=new HashSet<>();
    private final Set<K> dirty=new LinkedHashSet<>();
    public ResidencyTracker(int capacity,Function<K,Set<K>> footprint){
        if(capacity<1)throw new IllegalArgumentException("residency capacity");
        this.capacity=capacity;this.footprint=Objects.requireNonNull(footprint);
    }
    public void retain(K key){
        Objects.requireNonNull(key);
        var held=centers.remove(key);
        if(held==null){held=Set.copyOf(footprint.apply(key));adjust(held,1);}
        centers.put(key,held);
        if(centers.size()>capacity)adjust(centers.pollFirstEntry().getValue(),-1);
    }
    public boolean forget(K key){var held=centers.remove(key);if(held==null)return false;adjust(held,-1);return true;}
    public void clear(){centers.clear();dirty.addAll(references.keySet());references.clear();}
    /** The old world has already been destroyed; no callbacks to its tickets. */
    public void reset(){centers.clear();references.clear();applied.clear();dirty.clear();}
    private void adjust(Set<K> keys,int delta){for(var key:keys){
        int old=references.getOrDefault(key,0),next=old+delta;
        if(next<0)throw new IllegalStateException("negative residency ownership");
        if(next==0)references.remove(key);else references.put(key,next);
        if((old==0)!=(next==0))dirty.add(key);
    }}
    /** A throwing callback stays pending and is retried; completed callbacks are
     * not repeated. Opposite changes before a drain cancel without ticket churn.
     */
    public void drain(BiConsumer<K,Boolean> ticket){
        for(var iterator=dirty.iterator();iterator.hasNext();){
            K key=iterator.next();boolean needed=references.containsKey(key);
            if(needed!=applied.contains(key)){
                ticket.accept(key,needed);
                if(needed)applied.add(key);else applied.remove(key);
            }
            iterator.remove();
        }
    }
    public int centers(){return centers.size();}
    public int roots(){return references.size();}
}

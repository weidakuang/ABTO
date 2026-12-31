package com.abto.core;

import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.*;

/** Coalesced, advisory priorities only: never submits work or grants world access. */
public final class InheritedPriorities<K> implements AutoCloseable {
    private static final int MAX_EXPANDED_KEYS=262144;
    private static final class Input<K> {
        final Map<K,Integer> roots;
        Map<K,Integer> expanded;
        Input(Map<K,Integer> roots){this.roots=roots;}
    }
    private final Map<Object,Input<K>> owners=new IdentityHashMap<>();
    private final Executor executor;
    private final Function<Map<K,Integer>,Map<K,Integer>> expand;
    private final Runnable changed;
    private final Consumer<RuntimeException> failure;
    private volatile Map<K,Integer> published=Map.of();
    private long revision;
    private boolean scheduled,closed;
    public InheritedPriorities(Executor executor,Function<Map<K,Integer>,Map<K,Integer>> expand,
                               Runnable changed,Consumer<RuntimeException> failure) {
        this.executor=executor;this.expand=expand;this.changed=changed;this.failure=failure;
    }
    public int priority(K key){return published.getOrDefault(key,Integer.MAX_VALUE);}
    public synchronized int ownerCount(){return owners.size();}
    public void replace(Object owner,Map<K,Integer> roots) {
        if(roots.size()>256)throw new IllegalArgumentException("priority root limit");
        synchronized(this){
            if(closed)return;
            var previous=owners.get(owner);
            if(previous!=null&&previous.roots.equals(roots))return;
            if(roots.isEmpty()){remove(owner);return;}
            // Exhaustion degrades advisory priority, never authentication or correctness.
            if(previous==null&&owners.size()>=1024)return;
            owners.put(owner,new Input<>(Map.copyOf(roots)));revision++;schedule();
        }
    }
    public void remove(Object owner) {
        boolean removed;
        synchronized(this){
            removed=owners.remove(owner)!=null;
            if(removed){revision++;published=Map.of();schedule();}
        }
        if(removed)changed.run();
    }
    private void schedule(){if(!scheduled&&!closed){scheduled=true;executor.execute(this::drain);}}
    private void drain() {
        try {
            while(true){
                List<Input<K>> inputs;long version;
                synchronized(this){if(closed){scheduled=false;return;}version=revision;inputs=List.copyOf(owners.values());}
                Map<K,Integer> merged=new HashMap<>();
                int cacheBudget=MAX_EXPANDED_KEYS;
                for(var input:inputs){
                    if(input.expanded==null)input.expanded=Map.copyOf(expand.apply(input.roots));
                    if(inputs.size()==1&&input.expanded.size()<=MAX_EXPANDED_KEYS){
                        merged=input.expanded;
                        break;
                    }
                    for(var entry:input.expanded.entrySet()){
                        if(merged.size()<MAX_EXPANDED_KEYS||merged.containsKey(entry.getKey()))
                            merged.merge(entry.getKey(),entry.getValue(),Math::min);
                    }
                    cacheBudget-=input.expanded.size();
                    if(cacheBudget<0)input.expanded=null;
                }
                var snapshot=Map.copyOf(merged);
                synchronized(this){
                    if(closed){scheduled=false;return;}
                    if(version!=revision)continue; // Retired input must never reappear.
                    published=snapshot;scheduled=false;
                }
                changed.run();return;
            }
        }catch(RuntimeException error){
            synchronized(this){published=Map.of();scheduled=false;}
            changed.run();failure.accept(error);
        }
    }
    @Override public void close(){
        synchronized(this){closed=true;revision++;owners.clear();published=Map.of();}
        changed.run();
    }
}

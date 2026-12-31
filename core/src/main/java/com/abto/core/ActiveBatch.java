package com.abto.core;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Shares only live work. Values and capacity disappear after the runner's cleanup completes. */
public final class ActiveBatch<K,V> implements AutoCloseable {
    private final int limit;
    private final int batchSize;
    private final int collectionDelayMillis;
    private final ScheduledExecutorService executor;
    @FunctionalInterface public interface AsyncRunner<K,V> {
        CompletableFuture<Map<K,V>> run(List<K> keys,BiConsumer<K,V> publish);
    }
    private final AsyncRunner<K,V> run;
    public record Submission<V>(CompletableFuture<V> result,CompletableFuture<Void> released) {}
    private final Map<K,List<CompletableFuture<V>>> live=new LinkedHashMap<>();
    private final Map<K,CompletableFuture<Void>> releases=new HashMap<>();
    private final Set<K> queued=new LinkedHashSet<>();
    private final Set<K> running=new HashSet<>();
    private boolean scheduled,closed;
    public ActiveBatch(int limit,ScheduledExecutorService executor,Function<List<K>,Map<K,V>> run) {
        this(limit,executor,(keys,publish)->run.apply(keys));
    }
    public ActiveBatch(int limit,ScheduledExecutorService executor,BiFunction<List<K>,BiConsumer<K,V>,Map<K,V>> run) {
        this(limit,limit,15,executor,(keys,publish)->CompletableFuture.completedFuture(run.apply(keys,publish)));
    }
    private ActiveBatch(int limit,int batchSize,int collectionDelayMillis,ScheduledExecutorService executor,AsyncRunner<K,V> run) {
        if(limit<1||batchSize<1||batchSize>limit)throw new IllegalArgumentException("invalid batch capacity");
        this.limit=limit;this.batchSize=batchSize;this.collectionDelayMillis=collectionDelayMillis;this.executor=executor;this.run=run;
    }
    public static <K,V> ActiveBatch<K,V> asynchronous(int limit,ScheduledExecutorService executor,AsyncRunner<K,V> run) {
        return new ActiveBatch<>(limit,limit,15,executor,run);
    }
    /** Native graphs already share neighbors; each root returns its own cleanup credit. */
    public static <K,V> ActiveBatch<K,V> streaming(int limit,ScheduledExecutorService executor,AsyncRunner<K,V> run) {
        return new ActiveBatch<>(limit,1,0,executor,run);
    }
    public CompletableFuture<V> submit(K key) {return submitTracked(key).result();}
    public synchronized Submission<V> submitTracked(K key) {
        if(closed)return rejected(new CancellationException("closed"));
        var listeners=live.get(key);
        if(listeners==null) {
            if(live.size()>=limit)return rejected(new RejectedExecutionException("active batch limit"));
            listeners=new ArrayList<>();live.put(key,listeners);queued.add(key);releases.put(key,new CompletableFuture<>());
        }
        var future=new CompletableFuture<V>();listeners.add(future);
        if(!scheduled&&!queued.isEmpty()) {
            scheduled=true;
            try{executor.schedule(this::drain,collectionDelayMillis,TimeUnit.MILLISECONDS);}
            catch(RejectedExecutionException e){close();}
        }
        return new Submission<>(future,releases.getOrDefault(key,CompletableFuture.completedFuture(null)));
    }
    private Submission<V> rejected(Throwable error){return new Submission<>(CompletableFuture.failedFuture(error),CompletableFuture.completedFuture(null));}
    public synchronized boolean interested(K key) {
        var listeners=live.get(key);
        return !closed&&listeners!=null&&listeners.stream().anyMatch(f->!f.isDone());
    }
    private void drain() {
        List<K> batch;
        var skipped=new ArrayList<CompletableFuture<Void>>();
        synchronized(this) {
            batch=new ArrayList<>(queued);queued.clear();scheduled=false;
            batch.removeIf(key->{if(interested(key))return false;live.remove(key);skipped.add(releases.remove(key));return true;});
            running.addAll(batch);
        }
        skipped.forEach(f->f.complete(null));
        if(batch.isEmpty())return;
        for(int from=0;from<batch.size();from+=batchSize) {
            var group=List.copyOf(batch.subList(from,Math.min(from+batchSize,batch.size())));
            try{run.run(group,this::publish).whenComplete((values,error)->finish(group,values,error));}
            catch(Throwable error){finish(group,Map.of(),error);}
        }
    }
    private void finish(List<K> batch,Map<K,V> values,Throwable failure) {
        // Detach before invoking callbacks: callbacks may start a new task for the same coordinates.
        var completions=new LinkedHashMap<K,List<CompletableFuture<V>>>();
        var freed=new ArrayList<CompletableFuture<Void>>();
        synchronized(this){for(var key:batch){running.remove(key);var listeners=live.remove(key);if(listeners!=null)completions.put(key,listeners);var release=releases.remove(key);if(release!=null)freed.add(release);}}
        freed.forEach(f->f.complete(null));
        for(var entry:completions.entrySet())for(var future:entry.getValue()) {
            if(failure!=null)future.completeExceptionally(failure);
            else if(values.containsKey(entry.getKey()))future.complete(values.get(entry.getKey()));
            else future.cancel(false);
        }
    }
    /** Immutable results may leave the runner before cleanup. Capacity/worker credits may not. */
    private void publish(K key,V value) {
        List<CompletableFuture<V>> listeners;
        synchronized(this) {
            if(closed||!running.contains(key))return;
            listeners=List.copyOf(live.getOrDefault(key,List.of()));
        }
        listeners.forEach(f->f.complete(value));
    }
    @Override public void close() {
        List<CompletableFuture<V>> abandoned;
        var freed=new ArrayList<CompletableFuture<Void>>();
        synchronized(this){closed=true;abandoned=live.values().stream().flatMap(List::stream).toList();live.clear();queued.clear();releases.entrySet().removeIf(e->{if(running.contains(e.getKey()))return false;freed.add(e.getValue());return true;});}
        abandoned.forEach(f->f.cancel(false));
        freed.forEach(f->f.complete(null));
    }
}

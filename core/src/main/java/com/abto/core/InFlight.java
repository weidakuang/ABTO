package com.abto.core;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Deduplicates live work only. Each caller gets a non-propagating cancellation view. */
public final class InFlight<K, V> implements AutoCloseable {
    private final Map<K, CompletableFuture<V>> work = new HashMap<>();
    private final int limit;
    private boolean closed;
    public InFlight(int limit) { if (limit < 1) throw new IllegalArgumentException(); this.limit = limit; }
    public CompletableFuture<V> submit(K key, Supplier<? extends CompletionStage<V>> supplier) {
        CompletableFuture<V> shared;
        synchronized (this) {
            if (closed) return CompletableFuture.failedFuture(new RejectedExecutionException("closed"));
            shared = work.get(key);
            if (shared != null) return shared.thenApply(v -> v);
            if (work.size() >= limit) return CompletableFuture.failedFuture(new RejectedExecutionException("in-flight limit"));
            shared = new CompletableFuture<>(); work.put(key, shared);
        }
        final CompletableFuture<V> result = shared;
        try {
            supplier.get().whenComplete((value, error) -> {
                synchronized (this) { work.remove(key, result); }
                if (error == null) result.complete(value); else result.completeExceptionally(error);
            });
        } catch (Throwable error) {
            synchronized (this) { work.remove(key, result); }
            result.completeExceptionally(error);
        }
        return result.thenApply(v -> v);
    }
    public synchronized int size() { return work.size(); }
    @Override public void close() {
        List<CompletableFuture<V>> pending;
        synchronized (this) { closed = true; pending = List.copyOf(work.values()); work.clear(); }
        pending.forEach(f -> f.completeExceptionally(new CancellationException("shutdown")));
    }
}

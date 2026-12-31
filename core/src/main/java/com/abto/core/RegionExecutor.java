package com.abto.core;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import java.util.function.IntSupplier;

/** Non-blocking ownership of generation footprints, including asynchronous stage continuations. */
public final class RegionExecutor implements AutoCloseable {
    private static final ThreadLocal<Boolean> ACTIVE_ACTION=new ThreadLocal<>();
    public static boolean isGenerationWorker(){return Boolean.TRUE.equals(ACTIVE_ACTION.get());}
    /** Reuse an already admitted generation worker; never inline on an unowned caller. */
    public static Executor continueOnWorker(Executor fallback) {
        if(!Boolean.TRUE.equals(ACTIVE_ACTION.get()))return fallback;
        // Check again when used: an executor captured by an async continuation may
        // escape this scope and later be invoked on a world/render owner thread.
        return action->{if(Boolean.TRUE.equals(ACTIVE_ACTION.get()))action.run();else fallback.execute(action);};
    }
    public record Token(Object world,long position) {
        @Override public int hashCode() {
            // ChunkPos packs x/z into two halves. Long.hashCode collapses every x==z
            // coordinate to zero, making diagonal exploration a pathological hash workload.
            long h=position;h=(h^(h>>>30))*0xbf58476d1ce4e5b9L;
            h=(h^(h>>>27))*0x94d049bb133111ebL;h^=h>>>31;
            return 31*Objects.hashCode(world)+Long.hashCode(h);
        }
    }
    private final ExecutorService workers;
    private final int concurrency;
    private int concurrencyLimit;
    private final int ownershipLimit;
    private int executing;
    private boolean prioritiesDirty;
    private final PriorityQueue<Job<?>> pending=new PriorityQueue<>(Comparator.<Job<?>>comparingInt(j->j.priority).thenComparingLong(j->j.sequence));
    // All access is under this executor's monitor. Indexed traversal avoids a
    // fresh iterator for every candidate/owner pair; ownership is already bounded.
    private final List<Job<?>> running=new ArrayList<>();
    private final List<Job<?>> blocked=new ArrayList<>();
    private long sequence;
    private boolean closed;
    public RegionExecutor(int concurrency,String name) {
        this(concurrency,concurrency,name);
    }
    /** CPU actions and asynchronous ownership have independent, finite limits. */
    public RegionExecutor(int concurrency,int ownershipLimit,String name) {
        this.concurrency=Math.clamp(concurrency,1,16);
        this.concurrencyLimit=this.concurrency;
        if(ownershipLimit<this.concurrency||ownershipLimit>256)throw new IllegalArgumentException("invalid ownership limit");
        this.ownershipLimit=ownershipLimit;
        workers=Executors.newFixedThreadPool(this.concurrency,Thread.ofPlatform().daemon().name(name+"-",0).factory());
    }
    public synchronized <T> CompletableFuture<T> submit(int priority,Set<Token> reads,Set<Token> writes,Supplier<CompletableFuture<T>> action) {
        return submit(()->priority,reads,writes,action);
    }
    /** priority must be a nonblocking, thread-safe read, without calls into this executor. */
    public synchronized <T> CompletableFuture<T> submit(IntSupplier priority,Set<Token> reads,Set<Token> writes,Supplier<CompletableFuture<T>> action) {
        if(closed)return CompletableFuture.failedFuture(new RejectedExecutionException("generation closed"));
        var job=new Job<T>(priority,sequence++,new Footprint(reads),new Footprint(writes),action);
        pending.add(job);dispatch();
        // Cancelling a subscriber must not release the stage's footprint while code still runs.
        return job.result.thenApply(v->v);
    }
    private void dispatch() {
        if(executing>=concurrencyLimit||running.size()>=ownershipLimit||pending.isEmpty())return;
        // A mutable comparator breaks PriorityQueue's heap invariant. Refresh each
        // cached key and rebuild the heap before selecting a newly runnable job.
        if(prioritiesDirty){
            var refreshed=new ArrayList<>(pending);pending.clear();
            for(var job:refreshed){job.priority=job.prioritySource.getAsInt();pending.add(job);}
            prioritiesDirty=false;
        }
        try{
            while(executing<concurrencyLimit&&running.size()<ownershipLimit&&!pending.isEmpty()) {
                var job=pending.remove();
                if(conflictsWith(job,running)||conflictsWith(job,blocked)){blocked.add(job);continue;}
                running.add(job);executing++;workers.execute(()->run(job));
            }
        }finally{
            pending.addAll(blocked);
            // Keep only spare array capacity, never references to completed jobs,
            // footprints, captured chunks or worlds between dispatches.
            blocked.clear();
        }
    }
    private static boolean conflictsWith(Job<?> job,List<Job<?>> others) {
        for(int i=0;i<others.size();i++){
            var other=others.get(i);
            if(overlaps(job.writes,other.writes)||overlaps(job.writes,other.reads)||overlaps(job.reads,other.writes))return true;
        }
        return false;
    }
    private static boolean overlaps(Footprint a,Footprint b) {
        if(a.tokens.length>b.tokens.length){var swap=a;a=b;b=swap;}
        for(var token:a.tokens)if(b.members.contains(token))return true;return false;
    }
    private <T> void run(Job<T> job) {
        try {
            CompletableFuture<T> future;
            var previous=ACTIVE_ACTION.get();ACTIVE_ACTION.set(true);
            try{future=job.action.get();}
            finally{if(previous==null)ACTIVE_ACTION.remove();else ACTIVE_ACTION.set(previous);}
            future.whenComplete((value,error)->finish(job,value,error));
        }
        catch(Throwable error){finish(job,null,error);}
        finally {synchronized(this){executing--;if(!closed)dispatch();}}
    }
    private <T> void finish(Job<T> job,T value,Throwable error) {
        synchronized(this){running.remove(job);if(!closed)dispatch();}
        if(error==null)job.result.complete(value);else job.result.completeExceptionally(error);
    }
    public synchronized int pendingCount(){return pending.size();}
    public synchronized int activeCount(){return running.size();}
    public synchronized int executingCount(){return executing;}
    /** Reduce future CPU admission without interrupting running code or releasing
     * spatial ownership. Raising the limit wakes queued work immediately. */
    public synchronized void concurrencyLimit(int limit){
        if(limit<1||limit>concurrency)throw new IllegalArgumentException("CPU limit outside configured workers");
        concurrencyLimit=limit;if(!closed)dispatch();
    }
    public synchronized int concurrencyLimit(){return concurrencyLimit;}
    /** Wake selection after a priority source changes, including an otherwise idle queue. */
    public synchronized void refreshPriorities(){prioritiesDirty=true;if(!closed)dispatch();}
    @Override public void close() {
        List<Job<?>> waiting;
        synchronized(this){closed=true;waiting=List.copyOf(pending);pending.clear();}
        waiting.forEach(j->j.result.completeExceptionally(new CancellationException("shutdown")));
        workers.shutdown();
    }
    private static final class Job<T> {
        int priority;final IntSupplier prioritySource;final long sequence;final Footprint reads,writes;final Supplier<CompletableFuture<T>> action;final CompletableFuture<T> result=new CompletableFuture<>();
        Job(IntSupplier priority,long sequence,Footprint reads,Footprint writes,Supplier<CompletableFuture<T>> action){this.prioritySource=priority;this.priority=priority.getAsInt();this.sequence=sequence;this.reads=reads;this.writes=writes;this.action=action;}
    }
    private static final class Footprint {
        final Set<Token> members;
        final Token[] tokens;
        Footprint(Set<Token> source){members=new HashSet<>(source);tokens=members.toArray(Token[]::new);}
    }
}

package com.abto.gametest;

import com.abto.core.RegionExecutor;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Function;
import net.minecraft.world.level.ChunkPos;

/** Experiment: share immutable feature proposals only while a requesting wave
 * holds a lease (or its native body is still running). Never a history cache.
 * A scope belongs to one isolated world context and seed; each request supplies
 * a bounded frozen base view from that context. Priority reads never
 * acquire the scope monitor from inside RegionExecutor's monitor.
 */
final class NativeFeatureSources implements AutoCloseable {
    private final Map<ChunkPos,Node> nodes=new HashMap<>();
    private final RegionExecutor scheduler;
    private final Function<ChunkPos,NativeFeaturesPrototype.Result> generate;
    private final int capacity;
    private final Object context;
    private final long seed;
    private final boolean compact;
    private volatile boolean compactRulesChecked;
    private final AtomicInteger bodies=new AtomicInteger();
    private final LongAdder cpuNanos=new LongAdder();
    private final CompletableFuture<Void> drained=new CompletableFuture<>();
    private boolean closed;
    private static final class Node {
        final ChunkPos pos;
        final CompletableFuture<NativeFeaturesPrototype.Result> result=new CompletableFuture<>();
        final Set<Lease> users=new HashSet<>();
        volatile int priority=Integer.MAX_VALUE;
        boolean started,settled;
        Function<ChunkPos,NativeFeaturesPrototype.Result> work;
        Node(ChunkPos pos,Function<ChunkPos,NativeFeaturesPrototype.Result> work){this.pos=pos;this.work=work;}
    }
    final class Lease implements AutoCloseable {
        private final Map<ChunkPos,Node> held;
        private int priority;
        private boolean released;
        private Lease(Map<ChunkPos,Node> held,int priority){this.held=held;this.priority=priority;}
        CompletableFuture<NativeFeaturesPrototype.Result> result(ChunkPos pos){
            synchronized(NativeFeatureSources.this){
                if(released)throw new IllegalStateException("released source lease");
                return Objects.requireNonNull(held.get(pos)).result.thenApply(v->v);
            }
        }
        void priority(int value){
            synchronized(NativeFeatureSources.this){
                if(released)return;priority=value;held.values().forEach(NativeFeatureSources::recompute);
            }
            scheduler.refreshPriorities();
        }
        @Override public void close(){
            boolean complete;var abandoned=new ArrayList<Node>();
            synchronized(NativeFeatureSources.this){
                if(released)return;released=true;
                for(var node:held.values()){node.users.remove(this);recompute(node);retire(node);if(!node.started&&node.users.isEmpty())abandoned.add(node);}
                held.clear();complete=closed&&nodes.isEmpty();
            }
            // Unstarted reservations own no worker or native base. Resolve any
            // observers only outside the scope lock, just like real completion.
            abandoned.forEach(node->node.result.completeExceptionally(new CancellationException("source reservation withdrawn")));
            scheduler.refreshPriorities();if(complete)drained.complete(null);
        }
    }
    NativeFeatureSources(int capacity,RegionExecutor scheduler,Function<ChunkPos,NativeFeaturesPrototype.Result> generate){
        this(null,0,capacity,scheduler,generate);
    }
    NativeFeatureSources(NativeFeaturesPrototype.Base base,long seed,int capacity,RegionExecutor scheduler){
        this(Objects.requireNonNull(base).context(),seed,capacity,scheduler);
    }
    NativeFeatureSources(Object context,long seed,int capacity,RegionExecutor scheduler){
        this(Objects.requireNonNull(context),seed,capacity,scheduler,null);
    }
    NativeFeatureSources(Object context,long seed,int capacity,RegionExecutor scheduler,boolean compact){
        this(Objects.requireNonNull(context),seed,capacity,scheduler,null,compact);
    }
    private NativeFeatureSources(Object context,long seed,int capacity,RegionExecutor scheduler,Function<ChunkPos,NativeFeaturesPrototype.Result> generate){
        this(context,seed,capacity,scheduler,generate,false);
    }
    private NativeFeatureSources(Object context,long seed,int capacity,RegionExecutor scheduler,Function<ChunkPos,NativeFeaturesPrototype.Result> generate,boolean compact){
        this.context=context;this.seed=seed;this.compact=compact;
        if(capacity<1)throw new IllegalArgumentException("source capacity");
        this.capacity=capacity;this.scheduler=Objects.requireNonNull(scheduler);this.generate=generate;
    }
    void requireBase(NativeFeaturesPrototype.Base expected){
        requireContext(expected.context());
        if(compact){
            if(!compactRulesChecked)synchronized(this){if(!compactRulesChecked){NativeFeatureFootprintRules.validate(expected);compactRulesChecked=true;}}
            NativeFeatureFootprintRules.base(expected);
        }
    }
    void requireContext(Object expected){if(context==null||context!=expected)throw new IllegalArgumentException("source scope belongs to a different frozen world");}
    Lease acquire(NativeFeaturesPrototype.Base base,Collection<ChunkPos> positions,int priority){
        requireBase(base);return acquire(positions,priority,p->compact?NativeFeaturesPrototype.boundedSource(base,seed,p.x(),p.z()):NativeFeaturesPrototype.source(base,seed,p.x(),p.z()));
    }
    // With at most eight blocks of write reach, a source two chunks away is
    // at least nine blocks from the target. Six-step leaf support cannot reach
    // it. Read reach remains one native base chunk; lighting adds another one.
    int sourceHalo(){return compact?1:2;}
    Lease acquire(Collection<ChunkPos> positions,int priority){return acquire(positions,priority,Objects.requireNonNull(generate));}
    // Announce an already requested target while its native bases are pending.
    // This holds shared results only for that target's actual lifetime. It does
    // not start work, read a base, or occupy an executor slot. A ready wave later
    // supplies an immutable base through the normal acquire path.
    Lease reserve(Collection<ChunkPos> positions,int priority){return acquire(positions,priority,null);}
    private Lease acquire(Collection<ChunkPos> positions,int priority,Function<ChunkPos,NativeFeaturesPrototype.Result> work){
        var unique=new LinkedHashSet<>(positions);if(unique.isEmpty())throw new IllegalArgumentException("empty source request");
        var created=new ArrayList<Node>();Lease lease;
        synchronized(this){
            if(closed)throw new RejectedExecutionException("source scope closed");
            long missing=unique.stream().filter(p->!nodes.containsKey(p)).count();
            if(missing>capacity-nodes.size())throw new RejectedExecutionException("source scope capacity");
            var held=new LinkedHashMap<ChunkPos,Node>();
            for(var pos:unique){
                var node=nodes.get(pos);if(node==null){node=new Node(pos,null);nodes.put(pos,node);}
                if(work!=null&&!node.started){node.work=work;node.started=true;created.add(node);}held.put(pos,node);
            }
            lease=new Lease(held,priority);
            for(var node:held.values()){node.users.add(lease);recompute(node);}
        }
        // All nodes are owned before submitting any body, including an executor
        // that runs/completes immediately. No completion callback under our lock.
        for(var node:created){
            CompletableFuture<NativeFeaturesPrototype.Result> task;
            try{task=scheduler.submit(()->node.priority,Set.of(),Set.of(),()->{
                synchronized(this){if(closed||node.users.isEmpty())return CompletableFuture.failedFuture(new CancellationException("source no longer requested"));}
                bodies.incrementAndGet();long start=NativeFeatureTiming.now();
                try{return CompletableFuture.completedFuture(node.work.apply(node.pos));}finally{cpuNanos.add(NativeFeatureTiming.now()-start);}
            });}catch(Throwable error){task=CompletableFuture.failedFuture(error);}
            task.whenComplete((value,error)->finish(node,value,error));
        }
        scheduler.refreshPriorities();return lease;
    }
    private static void recompute(Node node){node.priority=node.users.stream().mapToInt(lease->lease.priority).min().orElse(Integer.MAX_VALUE);}
    private void retire(Node node){if((node.settled||!node.started)&&node.users.isEmpty())nodes.remove(node.pos,node);}
    private void finish(Node node,NativeFeaturesPrototype.Result value,Throwable error){
        boolean complete;
        synchronized(this){node.work=null;node.settled=true;retire(node);complete=closed&&nodes.isEmpty();}
        if(error==null)node.result.complete(value);else node.result.completeExceptionally(error);
        if(complete)drained.complete(null);
    }
    int sourceBodies(){return bodies.get();}
    long cpuNanos(){return cpuNanos.sum();}
    synchronized int liveEntries(){return nodes.size();}
    CompletableFuture<Void> drained(){return drained.thenApply(v->v);}
    @Override public void close(){
        boolean complete;synchronized(this){closed=true;complete=nodes.isEmpty();}
        scheduler.refreshPriorities();if(complete)drained.complete(null);
    }
}

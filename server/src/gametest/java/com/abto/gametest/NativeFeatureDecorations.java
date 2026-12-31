package com.abto.gametest;

import com.abto.core.RegionExecutor;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;
import net.minecraft.world.level.ChunkPos;

/** Test-only immutable decoration sharing across overlapping active waves.
 * Each wave owns its source leases until it releases its decoration lease.
 * Dependency waits occupy no generation worker. Abandoned nodes drain before
 * the same coordinate can be admitted again; no completed history is retained.
 */
final class NativeFeatureDecorations implements AutoCloseable {
    record Prepared(CompletableFuture<Void> ready,Supplier<NativeFeaturesPrototype.Target> body){}
    private final Object context;
    private final NativeFeatureSources sourceScope;
    private final int capacity;
    private final RegionExecutor scheduler;
    private final Map<ChunkPos,Node> nodes=new HashMap<>();
    private final AtomicInteger bodies=new AtomicInteger();
    private final LongAdder cpuNanos=new LongAdder();
    private final CompletableFuture<Void> drained=new CompletableFuture<>();
    private boolean closed;
    private static final class Node {
        final ChunkPos pos;
        final Set<Lease> users=new HashSet<>();
        final CompletableFuture<NativeFeaturesPrototype.Target> result=new CompletableFuture<>();
        volatile int priority=Integer.MAX_VALUE;
        boolean settled,abandoned;
        Prepared prepared;
        Node(ChunkPos pos,Prepared prepared){this.pos=pos;this.prepared=prepared;}
    }
    final class Lease implements AutoCloseable {
        private final Map<ChunkPos,Node> held;
        private int priority;
        private boolean released;
        private Lease(Map<ChunkPos,Node> held,int priority){this.held=held;this.priority=priority;}
        CompletableFuture<NativeFeaturesPrototype.Target> result(ChunkPos pos){synchronized(NativeFeatureDecorations.this){if(released)throw new IllegalStateException("decoration lease released");return Objects.requireNonNull(held.get(pos)).result.thenApply(v->v);}}
        void priority(int value){synchronized(NativeFeatureDecorations.this){if(released)return;priority=value;held.values().forEach(NativeFeatureDecorations::recompute);}scheduler.refreshPriorities();}
        @Override public void close(){
            boolean complete;
            synchronized(NativeFeatureDecorations.this){
                if(released)return;released=true;
                for(var node:held.values()){node.users.remove(this);recompute(node);if(node.users.isEmpty())node.abandoned=true;retire(node);}
                held.clear();complete=closed&&nodes.isEmpty();
            }
            scheduler.refreshPriorities();if(complete)drained.complete(null);
        }
    }
    NativeFeatureDecorations(Object context,int capacity,RegionExecutor scheduler){
        this(context,null,capacity,scheduler);
    }
    NativeFeatureDecorations(Object context,NativeFeatureSources sourceScope,int capacity,RegionExecutor scheduler){
        this.context=Objects.requireNonNull(context);this.sourceScope=sourceScope;
        if(sourceScope!=null)sourceScope.requireContext(context);
        if(capacity<1)throw new IllegalArgumentException("decoration capacity");this.capacity=capacity;this.scheduler=Objects.requireNonNull(scheduler);
    }
    void requireContext(Object expected){if(context!=expected)throw new IllegalArgumentException("decoration scope belongs to a different frozen world");}
    void requireSources(NativeFeatureSources expected){if(sourceScope==null||sourceScope!=expected)throw new IllegalArgumentException("decoration scope belongs to a different source generator");}
    Lease acquire(NativeFeaturesPrototype.Base base,Collection<ChunkPos> positions,int priority,Map<ChunkPos,CompletableFuture<NativeFeaturesPrototype.Result>> sources,NativeFeatureSources owner){
        requireContext(base.context());requireSources(owner);var prepared=new LinkedHashMap<ChunkPos,Prepared>();
        for(var pos:positions){
            var dependencies=new ArrayList<CompletableFuture<NativeFeaturesPrototype.Result>>();
            int halo=owner.sourceHalo();
            for(int x=-halo;x<=halo;x++)for(int z=-halo;z<=halo;z++)dependencies.add(Objects.requireNonNull(sources.get(new ChunkPos(Math.addExact(pos.x(),x),Math.addExact(pos.z(),z))),"missing source dependency"));
            var ready=CompletableFuture.allOf(dependencies.toArray(CompletableFuture[]::new));
            prepared.put(pos,new Prepared(ready,()->NativeFeaturesPrototype.assemble(base,pos,dependencies.stream().map(CompletableFuture::join).toList())));
        }
        return acquire(base.context(),prepared,priority);
    }
    Lease acquire(Object expected,Map<ChunkPos,Prepared> prepared,int priority){
        requireContext(expected);if(prepared.isEmpty())throw new IllegalArgumentException("empty decoration request");
        prepared.forEach((p,work)->{if(!p.isValid())throw new IllegalArgumentException("invalid decoration coordinate");Objects.requireNonNull(work.ready());Objects.requireNonNull(work.body());});
        var created=new ArrayList<Node>();Lease lease;
        synchronized(this){
            if(closed)throw new RejectedExecutionException("decoration scope closed");
            long missing=prepared.keySet().stream().filter(p->!nodes.containsKey(p)).count();
            if(missing>capacity-nodes.size())throw new RejectedExecutionException("decoration capacity");
            for(var p:prepared.keySet()){var n=nodes.get(p);if(n!=null&&n.abandoned)throw new RejectedExecutionException("decoration cancellation draining");}
            var held=new LinkedHashMap<ChunkPos,Node>();
            for(var item:prepared.entrySet()){
                var node=nodes.get(item.getKey());if(node==null){node=new Node(item.getKey(),item.getValue());nodes.put(node.pos,node);created.add(node);}held.put(node.pos,node);
            }
            lease=new Lease(held,priority);for(var node:held.values()){node.users.add(lease);recompute(node);}
        }
        for(var node:created){
            var task=node.prepared.ready().thenCompose(v->{
                try{return scheduler.submit(()->node.priority,Set.of(),Set.of(),()->{
                    synchronized(this){if(closed||node.abandoned)return CompletableFuture.failedFuture(new CancellationException("decoration no longer requested"));}
                    bodies.incrementAndGet();long start=NativeFeatureTiming.now();
                    try{return CompletableFuture.completedFuture(node.prepared.body().get());}finally{cpuNanos.add(NativeFeatureTiming.now()-start);}
                });}catch(Throwable error){return CompletableFuture.<NativeFeaturesPrototype.Target>failedFuture(error);}
            });
            task.whenComplete((value,error)->finish(node,value,error));
        }
        scheduler.refreshPriorities();return lease;
    }
    private static void recompute(Node node){node.priority=node.users.stream().mapToInt(l->l.priority).min().orElse(Integer.MAX_VALUE);}
    private void retire(Node node){if(node.settled&&node.users.isEmpty())nodes.remove(node.pos,node);}
    private void finish(Node node,NativeFeaturesPrototype.Target value,Throwable error){
        boolean complete;
        synchronized(this){node.prepared=null;node.settled=true;retire(node);complete=closed&&nodes.isEmpty();}
        if(error==null)node.result.complete(value);else node.result.completeExceptionally(error);if(complete)drained.complete(null);
    }
    int mergeBodies(){return bodies.get();}
    long cpuNanos(){return cpuNanos.sum();}
    synchronized int liveEntries(){return nodes.size();}
    CompletableFuture<Void> drained(){return drained.thenApply(v->v);}
    @Override public void close(){boolean complete;synchronized(this){closed=true;complete=nodes.isEmpty();}scheduler.refreshPriorities();if(complete)drained.complete(null);}
}

package com.abto.gametest;

import com.abto.minecraft.ChunkSnapshots;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.level.ChunkPos;

/** Test-only bounded sharing of complete targets, not a completed-result cache.
 * One scope belongs to one pipeline/world. No factory or work callback runs while
 * holding the scope lock; cancelled work occupies capacity until actual drain.
 */
final class NativeFeatureTargets implements AutoCloseable {
    interface Work {
        CompletableFuture<ChunkSnapshots.Installable> result();
        CompletableFuture<Void> released();
        void priority(int value);
        void cancel();
    }
    interface Factory { Work start(ChunkPos pos,int priority); }
    private final Factory factory;
    private final int capacity;
    private final Map<ChunkPos,Node> nodes=new HashMap<>();
    private final CompletableFuture<Void> drained=new CompletableFuture<>();
    private boolean closed;
    private int starts;
    private final class Node {
        final ChunkPos pos;
        final AtomicInteger controlWip=new AtomicInteger();
        final Set<Request> users=new HashSet<>();
        final CompletableFuture<ChunkSnapshots.Installable> result=new CompletableFuture<>();
        final CompletableFuture<Void> retired=new CompletableFuture<>();
        volatile int priority;
        volatile boolean abandoned;
        volatile Work work;
        Node(ChunkPos pos,int priority){this.pos=pos;this.priority=priority;}
    }
    final class Request implements AutoCloseable {
        private final Node node;
        private final CompletableFuture<ChunkSnapshots.Installable> view;
        private int priority;
        private boolean closed;
        private Request(Node node,int priority){
            this.node=node;this.priority=priority;view=new CompletableFuture<>();
            view.whenComplete((v,e)->{if(view.isCancelled())close();});
        }
        CompletableFuture<ChunkSnapshots.Installable> result(){return view;}
        CompletableFuture<Void> released(){return node.retired.thenApply(v->v);}
        void priority(int value){
            synchronized(NativeFeatureTargets.this){if(closed)return;priority=value;recompute(node);}
            control(node);
        }
        @Override public void close(){
            synchronized(NativeFeatureTargets.this){
                if(closed)return;closed=true;node.users.remove(this);recompute(node);
                if(node.users.isEmpty())node.abandoned=true;
            }
            view.cancel(false);control(node);
        }
    }
    NativeFeatureTargets(int capacity,Factory factory){if(capacity<1)throw new IllegalArgumentException("target capacity");this.capacity=capacity;this.factory=Objects.requireNonNull(factory);}
    Request request(ChunkPos pos,int priority){
        if(!Objects.requireNonNull(pos).isValid())throw new IllegalArgumentException("invalid target");
        Node node;Request request;boolean created;
        synchronized(this){
            if(closed)throw new RejectedExecutionException("target scope closed");
            node=nodes.get(pos);created=node==null;
            if(created){if(nodes.size()>=capacity)throw new RejectedExecutionException("target capacity");node=new Node(pos,priority);nodes.put(pos,node);}
            if(node.abandoned)throw new RejectedExecutionException("target cancellation still draining");
            request=new Request(node,priority);node.users.add(request);recompute(node);
        }
        var output=request.view;
        node.result.whenComplete((v,e)->{if(e==null)output.complete(v);else output.completeExceptionally(e);});
        if(created)start(node);else control(node);
        return request;
    }
    private void recompute(Node node){node.priority=node.users.stream().mapToInt(r->r.priority).min().orElse(Integer.MAX_VALUE);}
    private void start(Node node){
        try{
            if(node.abandoned){node.result.cancel(false);retire(node);return;}
            synchronized(this){starts++;}
            Work work=Objects.requireNonNull(factory.start(node.pos,node.priority));node.work=work;
            work.result().whenComplete((v,e)->{if(e==null)node.result.complete(v);else node.result.completeExceptionally(e);});
            work.released().whenComplete((v,e)->{
                if(!node.result.isDone())node.result.completeExceptionally(e!=null?e:new IllegalStateException("target drained without result"));
                node.work=null;retire(node);
            });
            control(node);
        }catch(Throwable error){node.result.completeExceptionally(error);retire(node);}
    }
    private void control(Node node){
        // Coalesce updates and reentrant cancellation without running callbacks
        // under a monitor or publishing stale priorities after newer updates.
        if(node.controlWip.getAndIncrement()!=0)return;
        int pending=1;
        do{
            var work=node.work;
            if(work!=null)try{work.priority(node.priority);if(node.abandoned)work.cancel();}
            catch(Throwable error){node.result.completeExceptionally(error);}
            pending=node.controlWip.addAndGet(-pending);
        }while(pending!=0);
    }
    private void retire(Node node){
        boolean complete;
        synchronized(this){nodes.remove(node.pos,node);node.users.clear();complete=closed&&nodes.isEmpty();}
        node.retired.complete(null);if(complete)drained.complete(null);
    }
    synchronized int liveEntries(){return nodes.size();}
    synchronized int starts(){return starts;}
    CompletableFuture<Void> drained(){return drained.thenApply(v->v);}
    @Override public void close(){
        List<Request> requests;boolean complete;
        synchronized(this){closed=true;requests=nodes.values().stream().flatMap(n->n.users.stream()).toList();complete=nodes.isEmpty();}
        requests.forEach(Request::close);if(complete)drained.complete(null);
    }
}

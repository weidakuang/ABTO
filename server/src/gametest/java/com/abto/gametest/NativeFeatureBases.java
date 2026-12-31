package com.abto.gametest;

import com.abto.minecraft.mixin.CandidateChunkRequests;
import com.abto.minecraft.mixin.GenerationRequests;
import com.abto.minecraft.WorldgenPriorities;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Test-only, owner-thread ticket/copy lifetime for isolated CARVERS worlds.
 * Native generation stays asynchronous. No blocking getChunk on the owner,
 * no decorated chunk accepted, no copy/read of mutable sections on a worker.
 */
final class NativeFeatureBases {
    private final ServerLevel level;
    private final int capacity;
    private final boolean priorityHints;
    private final NativeFeatureOwner owner;
    private final java.util.function.Function<ChunkPos,CompletableFuture<ChunkResult<ChunkAccess>>> request;
    private final Object context=new Object();
    private final Map<ChunkPos,Node> nodes=new HashMap<>();
    private final Set<Lease> leases=new HashSet<>();
    private final Ticket ticket=new Ticket(TestRegistration.baseTicket(),ChunkLevel.byStatus(ChunkStatus.CARVERS));
    private final CompletableFuture<Void> drained=new CompletableFuture<>();
    private boolean closed;
    private Map<Long,Integer> publishedPriorities=Map.of();
    private boolean priorityScheduled;
    private volatile int priorityPublications;
    private volatile int requests,copies,live,tickets;
    private volatile long copyNanos,maxCopyNanos;
    private static final class Node {
        final ChunkPos pos;
        final CompletableFuture<LevelChunkSection[]> result=new CompletableFuture<>();
        final CompletableFuture<Void> completed=new CompletableFuture<>();
        int references;
        boolean settled,ticketHeld;
        Node(ChunkPos pos){this.pos=pos;}
    }
    final class Lease {
        private final Map<ChunkPos,Node> held;
        private final CompletableFuture<NativeFeaturesPrototype.Base> ready=new CompletableFuture<>();
        private final CompletableFuture<Void> releaseRequested=new CompletableFuture<>();
        private final CompletableFuture<Void> settled;
        private boolean released;
        private int priority;
        private Lease(Map<ChunkPos,Node> held,int priority){
            this.held=held;this.priority=priority;
            settled=CompletableFuture.allOf(held.values().stream().map(n->n.completed).toArray(CompletableFuture[]::new));
        }
        CompletableFuture<NativeFeaturesPrototype.Base> ready(){return ready.thenApply(v->v);}
        CompletableFuture<Void> release(){return onOwner(()->{releaseOnOwner(this);return null;});}
        CompletableFuture<Void> priority(int value){return onOwner(()->{if(!released&&priority!=value){priority=value;publishPriorities();}return null;});}
        // Actual native completion, even when ready() has already been cancelled.
        CompletableFuture<Void> released(){return releaseRequested.thenCombine(settled,(a,b)->null);}
    }
    NativeFeatureBases(ServerLevel level,int capacity){
        this(level,capacity,true);
    }
    NativeFeatureBases(ServerLevel level,int capacity,boolean priorityHints){
        this(level,capacity,p->((CandidateChunkRequests)level.getChunkSource()).abto$request(p.x(),p.z(),ChunkStatus.CARVERS,true),priorityHints);
    }
    NativeFeatureBases(ServerLevel level,int capacity,java.util.function.Function<ChunkPos,CompletableFuture<ChunkResult<ChunkAccess>>> request){
        this(level,capacity,request,true);
    }
    private NativeFeatureBases(ServerLevel level,int capacity,java.util.function.Function<ChunkPos,CompletableFuture<ChunkResult<ChunkAccess>>> request,boolean priorityHints){
        this(level,capacity,request,priorityHints,new NativeFeatureOwner(level.getServer()));
    }
    NativeFeatureBases(ServerLevel level,int capacity,java.util.function.Function<ChunkPos,CompletableFuture<ChunkResult<ChunkAccess>>> request,boolean priorityHints,NativeFeatureOwner owner){
        if(capacity<1||capacity>256)throw new IllegalArgumentException("base capacity");this.level=level;this.capacity=capacity;this.request=request;this.priorityHints=priorityHints;this.owner=owner;
    }
    Object context(){return context;}
    CompletableFuture<Lease> acquire(Collection<ChunkPos> positions){
        return acquire(positions,Integer.MAX_VALUE);
    }
    CompletableFuture<Lease> acquire(Collection<ChunkPos> positions,int priority){
        var unique=Set.copyOf(positions);var result=new CompletableFuture<Lease>();
        onOwner(()->{
            if(result.isCancelled())return null;
            try{var lease=acquireOnOwner(unique,priority);if(!result.complete(lease))releaseOnOwner(lease);}
            catch(Throwable error){result.completeExceptionally(error);}
            return null;
        }).whenComplete((v,error)->{if(error!=null)result.completeExceptionally(error);});
        return result;
    }
    private Lease acquireOnOwner(Set<ChunkPos> positions,int priority){
        if(closed)throw new RejectedExecutionException("base scope closed");
        if(positions.isEmpty()||positions.stream().anyMatch(p->!p.isValid()))throw new IllegalArgumentException("invalid base request");
        long needed=positions.stream().filter(p->!nodes.containsKey(p)).count();
        if(needed>capacity-nodes.size())throw new RejectedExecutionException("base scope capacity");
        var storage=((GenerationRequests)level.getChunkSource()).abto$tickets();
        // Ticket identity is type+level in 26.2. Never remove another scope's
        // equal native ticket: reject conflicting independent scopes up front.
        for(var pos:positions)if(!nodes.containsKey(pos)&&storage.getTickets(pos.pack()).stream().anyMatch(t->t.getType()==ticket.getType()&&t.getTicketLevel()==ticket.getTicketLevel()))throw new RejectedExecutionException("base ticket already owned by another scope");
        var held=new LinkedHashMap<ChunkPos,Node>();var created=new ArrayList<Node>();
        for(var pos:positions){
            var node=nodes.get(pos);if(node==null){node=new Node(pos);nodes.put(pos,node);created.add(node);}node.references++;held.put(pos,node);
        }
        live=nodes.size();var lease=new Lease(held,priority);leases.add(lease);publishPriorities();
        CompletableFuture.allOf(held.values().stream().map(n->n.result).toArray(CompletableFuture[]::new)).whenComplete((v,error)->{
            if(error!=null)lease.ready.completeExceptionally(error);
            else{
                if(lease.released)return;
                var sections=new HashMap<Long,LevelChunkSection[]>();held.forEach((p,n)->sections.put(p.pack(),n.result.join()));
                lease.ready.complete(new NativeFeaturesPrototype.Base(Map.copyOf(sections),level.getMinY(),level.getHeight(),level.registryAccess(),level.dimensionType().hasSkyLight(),context));
            }
        });
        for(var node:created){
            try{
                level.getChunkSource().addTicket(ticket,node.pos);node.ticketHeld=true;tickets++;requests++;
                request.apply(node.pos).whenComplete((chunk,error)->
                    onOwner(()->{finish(node,chunk,error);return null;}).whenComplete((v,dispatchError)->{
                        if(dispatchError==null)return;
                        // Only complete thread-safe futures after the owner has
                        // gone away. Never retire tickets or copy native sections
                        // on the late worker, and never report a clean drain.
                        node.result.completeExceptionally(dispatchError);
                        node.completed.completeExceptionally(dispatchError);
                        drained.completeExceptionally(dispatchError);
                    }));
            }catch(Throwable error){finish(node,null,error);}
        }
        return lease;
    }
    private void finish(Node node,ChunkResult<ChunkAccess> result,Throwable error){
        try{
            if(error!=null)throw new CompletionException(error);
            if(node.references==0)throw new CancellationException("base no longer requested");
            var chunk=result.orElse(null);
            if(chunk==null||chunk.getPersistedStatus()!=ChunkStatus.CARVERS)throw new IllegalStateException("base is missing or already decorated");
            long start=System.nanoTime();
            var frozen=Arrays.stream(chunk.getSections()).map(LevelChunkSection::copy).toArray(LevelChunkSection[]::new);
            long elapsed=System.nanoTime()-start;copyNanos+=elapsed;maxCopyNanos=Math.max(maxCopyNanos,elapsed);copies++;
            node.settled=true;node.result.complete(frozen);
        }catch(Throwable failure){node.settled=true;node.result.completeExceptionally(failure);}
        finally{publishPriorities();retire(node);node.completed.complete(null);}
    }
    private void releaseOnOwner(Lease lease){
        if(lease.released)return;lease.released=true;leases.remove(lease);
        lease.ready.completeExceptionally(new CancellationException("base lease released"));
        for(var node:lease.held.values()){if(--node.references<0)throw new IllegalStateException("negative base users");retire(node);}
        lease.held.clear();publishPriorities();lease.releaseRequested.complete(null);checkDrained();
    }
    private void publishPriorities(){
        if(!priorityHints)return;
        if(closed||leases.isEmpty()){
            if(!publishedPriorities.isEmpty()){WorldgenPriorities.remove(this);publishedPriorities=Map.of();priorityPublications++;}
            return;
        }
        if(priorityScheduled)return;priorityScheduled=true;
        // execute() can inline on the owner. Schedule explicitly so all already
        // ready CARVERS results in this owner turn settle before building hints.
        var server=level.getServer();server.schedule(new net.minecraft.server.TickTask(server.getTickCount(),()->{priorityScheduled=false;if(!server.isStopped())flushPriorities();}));
    }
    private void flushPriorities(){
        var scores=new HashMap<Long,Integer>();
        if(!closed)for(var lease:leases)if(lease.priority!=Integer.MAX_VALUE)for(var entry:lease.held.entrySet())if(!entry.getValue().settled)scores.merge(entry.getKey().pack(),lease.priority,Math::min);
        if(scores.equals(publishedPriorities))return;
        if(scores.isEmpty())WorldgenPriorities.remove(this);
        else WorldgenPriorities.updatePrerequisites(this,level,scores,ChunkStatus.CARVERS);
        publishedPriorities=Map.copyOf(scores);priorityPublications++;
    }
    private void retire(Node node){
        if(node.references==0&&node.settled&&nodes.remove(node.pos,node)){
            if(node.ticketHeld){((GenerationRequests)level.getChunkSource()).abto$tickets().removeTicket(ticket,node.pos);tickets--;node.ticketHeld=false;}
            live=nodes.size();
        }
        checkDrained();
    }
    private void checkDrained(){if(closed&&nodes.isEmpty()&&leases.isEmpty())drained.complete(null);}
    CompletableFuture<Void> close(){return onOwner(()->{
        closed=true;for(var lease:List.copyOf(leases))releaseOnOwner(lease);checkDrained();return null;
    }).thenCompose(v->drained.thenApply(x->x));}
    private <T>CompletableFuture<T> onOwner(java.util.function.Supplier<T> action){
        return owner.call(action);
    }
    int requests(){return requests;}int copies(){return copies;}int liveEntries(){return live;}int tickets(){return tickets;}
    long copyNanos(){return copyNanos;}long maxCopyNanos(){return maxCopyNanos;}
    int priorityPublications(){return priorityPublications;}
}

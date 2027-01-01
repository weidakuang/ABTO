package com.abto.minecraft;

import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.*;

/** Versioned coordinate-derived feature order, never a main-thread wait. */
public final class OrderedGeneration {
    // Native tickets merge by type + level, even when two statuses share that level.
    private record Key(ChunkPos pos,int ticketLevel){}
    private static final class Lease {
        int users;
        CompletableFuture<Void> features;
    }
    private static final Map<ServerChunkCache,Map<Key,Lease>> LEASES=new IdentityHashMap<>();
    private static volatile java.util.function.BiConsumer<ServerLevel,ChunkPos> decoratedObserver;
    /** Called on the world owner before releasing the completed feature stage's dependencies. */
    public static void decoratedObserver(java.util.function.BiConsumer<ServerLevel,ChunkPos> observer){decoratedObserver=observer;}
    private static final boolean REDUCE=!Boolean.getBoolean("abto.denseCandidateGraph");
    private OrderedGeneration(){}
    public static int rank(int x,int z){return com.abto.core.GenerationOrder.ROW_MAJOR_V1.rank(x,z);}
    public static boolean applies(WorldGenContext context,ChunkStep step,ChunkAccess chunk) {
        return context.generator() instanceof OrderedNoiseGenerator&&chunk.getPersistedStatus().isBefore(step.targetStatus())
            &&(step.targetStatus()==ChunkStatus.FEATURES||step.targetStatus()==ChunkStatus.INITIALIZE_LIGHT);
    }
    public static CompletableFuture<ChunkAccess> run(WorldGenContext context,ChunkStep step,ChunkAccess chunk,Supplier<CompletableFuture<ChunkAccess>> work) {
        var source=context.level().getChunkSource();var access=(GenerationRequests)source;
        var held=new ArrayList<Key>();var pos=chunk.getPos();
        var order=((OrderedNoiseGenerator)context.generator()).generationOrder();
        boolean features=step.targetStatus()==ChunkStatus.FEATURES;int radius=features?2:1;
        var dependencies=CompletableFuture.supplyAsync(()->{
            // Native UNKNOWN tickets can expire in one tick. Hold each requested stage
            // explicitly through work completion, with references shared by overlapping jobs.
            var self=new Key(pos,ChunkLevel.byStatus(step.targetStatus()));acquire(source,self);held.add(self);
            var requests=new ArrayList<CompletableFuture<Void>>(12);
            int rank=features?order.rank(pos.x(),pos.z()):0;
            boolean privateGraph=REDUCE&&context.generator() instanceof ReliefGenerator
                &&order==com.abto.core.GenerationOrder.TILED_V3
                &&context.level().getServer() instanceof com.abto.minecraft.generation.MemoryServer memory
                &&memory.pristineOnly();
            int mask=privateGraph?com.abto.core.FeatureGraph.tiled(pos.x(),pos.z(),features):-1;
            for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++) {
                int x=pos.x()+dx,z=pos.z()+dz;
                if((mask&com.abto.core.FeatureGraph.bit(dx,dz))==0
                        ||dx==0&&dz==0||features&&order.rank(x,z)>=rank)continue;
                var dependency=new Key(new ChunkPos(x,z),ChunkLevel.byStatus(ChunkStatus.FEATURES));
                var lease=acquire(source,dependency);held.add(dependency);
                // All observers run on this world's owner. Only share the FEATURES
                // dependency of this live ticket, never its parent's stage or result.
                if(lease.features==null){
                    var holder=source.chunkMap.getUpdatingChunkIfPresent(dependency.pos().pack());
                    if(holder!=null&&holder.getChunkIfPresent(ChunkStatus.FEATURES)!=null)continue;
                    lease.features=access.abto$generate(x,z,ChunkStatus.FEATURES,true).thenAccept(result->{
                        if(!result.isSuccess())throw new IllegalStateException("ABTO ordered generation dependency unloaded");
                    });
                }
                if(lease.features.state()!=Future.State.SUCCESS)requests.add(lease.features);
            }
            return switch(requests.size()){
                case 0 -> CompletableFuture.<Void>completedFuture(null);
                case 1 -> requests.getFirst();
                default -> CompletableFuture.allOf(requests.toArray(CompletableFuture[]::new));
            };
        },context.mainThreadExecutor()).thenCompose(future->future);
        return dependencies.thenCompose(ignored->work.get()).whenCompleteAsync((result,error)->{
            // A RAM-only world has no saved proto chunk to reload. Never discard a
            // completed decorator while its writes may survive in a neighboring chunk:
            // replaying that decorator consumes different RNG after seeing its own ore.
            try {
                if(error==null&&features){
                    if(context.level().getServer() instanceof com.abto.minecraft.generation.MemoryServer memory)
                        memory.retainDecoration(context.level(),pos);
                    else {var observer=decoratedObserver;if(observer!=null)observer.accept(context.level(),pos);}
                }
            }finally{for(var key:held)release(source,key);}
        },context.mainThreadExecutor());
    }
    private static synchronized Lease acquire(ServerChunkCache source,Key key) {
        var refs=LEASES.computeIfAbsent(source,ignored->new HashMap<>());
        var lease=refs.get(key);
        if(lease==null){
            source.addTicket(ticket(key),key.pos());
            lease=new Lease();refs.put(key,lease);
        }
        lease.users++;
        return lease;
    }
    private static synchronized void release(ServerChunkCache source,Key key) {
        var refs=LEASES.get(source);
        if(--refs.get(key).users==0){
            refs.remove(key);
            ((GenerationRequests)source).abto$tickets().removeTicket(ticket(key),key.pos());
        }
        if(refs.isEmpty())LEASES.remove(source);
    }
    private static Ticket ticket(Key key){return new Ticket(WorldgenRules.dependencyTicket(),key.ticketLevel());}
    public static synchronized int activeDependencyPositions(){return LEASES.values().stream().mapToInt(Map::size).sum();}
}

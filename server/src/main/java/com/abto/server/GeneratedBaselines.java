package com.abto.server;

import com.abto.core.*;
import com.abto.minecraft.*;
import com.abto.minecraft.mixin.GenerationRequests;
import java.util.concurrent.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Reuse the server's own initial generation, independently of anything supplied by a client. */
public final class GeneratedBaselines {
    // Bound temporary frozen copies; compression uses the existing bounded codec pool.
    private static volatile Semaphore copies=new Semaphore(32);
    static void start(){copies=new Semaphore(32);C2meGeneration.pristineObserver(GeneratedBaselines::capture);}
    private GeneratedBaselines(){}
    public static CompletableFuture<Void> capture(ServerLevel level,ChunkAccess chunk) {
        var permits=copies;
        if(level.getServer()!=ServerRuntime.server()||!(chunk instanceof ProtoChunk proto)
            ||chunk instanceof ImposterProtoChunk)return CompletableFuture.completedFuture(null);
        long started=System.nanoTime();
        if(!permits.tryAcquire()){
            Measurements.pipeline("native_capture_capacity_rejected",started);
            return CompletableFuture.completedFuture(null);
        }
        try {
            var carrier=(BaselineCarrier)chunk;
            if(carrier.abto$baseline()!=null){permits.release();return carrier.abto$baseline().thenApply(value->null);}
            var copy=ChunkSnapshots.pristine(proto,level);
            var encoded=CompletableFuture.supplyAsync(()->{
                try {
                    var packed=copy.packedBaseline();
                    if(packed.length>Snapshot.MAX_BYTES)return null;
                    var compressed=LocalPacking.pack(packed);
                    // A pathological chunk must not add an unbounded retained artifact.
                    return compressed.length<=256*1024?compressed:null;
                }finally{permits.release();Measurements.pipeline("authoritative_pristine_capture",started);}
            },ServerRuntime.pools().codec);
            carrier.abto$baseline(encoded);
            // Promotion forwards the same future. Once detached, encoding need not
            // hold the native spatial lease. Backpressure starts at half capacity.
            if(permits.availablePermits()>=16)return CompletableFuture.completedFuture(null);
            return encoded.thenApply(value->null);
        }catch(RejectedExecutionException error){
            permits.release();Measurements.pipeline("native_capture_executor_rejected",started);
            return CompletableFuture.completedFuture(null);
        }
        catch(Throwable error){permits.release();throw error;}
    }
    /** Owner-thread lookup. No tickets, blocking getChunk, disk reads, or extra generation graph. */
    public static CompletableFuture<Snapshot> request(ServerLevel level,int x,int z) {
        var source=level.getChunkSource();var access=(GenerationRequests)source;
        var holder=access.abto$visible(ChunkPos.pack(x,z));
        if(holder==null)return CompletableFuture.completedFuture(null);
        // Read the FULL object directly because intermediate futures may now hold an imposter.
        var full=source.getChunkNow(x,z);
        if(full!=null)return decode(full,level);
        var persisted=holder.getPersistedStatus();
        if(persisted!=null&&persisted.isOrAfter(ChunkStatus.INITIALIZE_LIGHT)) {
            var chunk=holder.getLatestChunk();
            return chunk==null?CompletableFuture.completedFuture(null):decode(chunk,level);
        }
        // The authorized native holder is already being loaded/generated. Observe its
        // existing stage instead of building a second world in parallel with it.
        return access.abto$generate(x,z,ChunkStatus.INITIALIZE_LIGHT,false).thenCompose(result->{
            var chunk=result.orElse(null);
            return chunk==null?CompletableFuture.completedFuture(null):decode(chunk,level);
        });
    }
    private static CompletableFuture<Snapshot> decode(ChunkAccess chunk,ServerLevel level) {
        if(chunk instanceof ImposterProtoChunk imposter)chunk=imposter.getWrapped();
        var future=((BaselineCarrier)chunk).abto$baseline();
        if(future==null){Measurements.pipeline("native_baseline_missing_artifact",System.nanoTime());return CompletableFuture.completedFuture(null);}
        long started=System.nanoTime();
        return future.thenApplyAsync(bytes->{
            if(bytes==null)return null;
            try {var snapshot=ChunkSnapshots.unpackBaseline(LocalPacking.unpack(bytes),level.registryAccess());
                Measurements.pipeline("authoritative_pristine_reused",started);return snapshot;
            }catch(java.io.IOException e){throw new CompletionException(e);}
        },ServerRuntime.pools().codec);
    }
}

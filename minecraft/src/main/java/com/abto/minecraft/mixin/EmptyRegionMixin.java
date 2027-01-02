package com.abto.minecraft.mixin;

import com.abto.minecraft.EmptyRegionProbe;
import com.abto.minecraft.Measurements;
import java.util.BitSet;
import java.util.SequencedMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(IOWorker.class)
public abstract class EmptyRegionMixin implements EmptyRegionProbe {
    @Shadow @Final private SequencedMap<ChunkPos, ?> pendingWrites;
    @Shadow @Final private RegionFileStorage storage;
    @Shadow private <T> CompletableFuture<T> submitTask(Supplier<T> task) { throw new AssertionError(); }
    @Unique private volatile boolean abto$probe;

    @Override public void abto$enableRegionProbe() {
        if (!abto$probe) abto$probe = true;
    }

    @Redirect(method="createOldDataForRegion", at=@At(value="INVOKE",
        target="Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"),
        require=1, allow=1)
    private CompletableFuture<BitSet> abto$scanEmptyRegion(Supplier<BitSet> nativeScan, Executor pool, int rx, int rz) {
        if (!abto$probe) return CompletableFuture.supplyAsync(nativeScan, pool);
        long started = System.nanoTime();
        // One serialized snapshot of the live header and pending writes. Retain
        // the vanilla cache and original scan for every populated or uncertain file.
        return submitTask(() -> EmptyRegionProbe.empty(storage, pendingWrites.keySet(), rx, rz))
            .thenCompose(empty -> {
                Measurements.pipeline(empty ? "region_empty" : "region_native", started);
                return empty ? CompletableFuture.completedFuture(new BitSet())
                    : CompletableFuture.supplyAsync(nativeScan, pool);
            });
    }
}

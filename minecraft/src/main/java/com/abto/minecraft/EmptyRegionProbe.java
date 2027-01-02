package com.abto.minecraft;

import com.abto.minecraft.mixin.RegionStoreAccess;
import com.abto.minecraft.mixin.RegionWorkerAccess;
import java.io.IOException;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.*;

/** Only the terrain store of a V6 world may opt in. All reads stay on its I/O queue. */
public interface EmptyRegionProbe {
    boolean NATIVE = Boolean.getBoolean("abto.nativeRegionScan");

    void abto$enableRegionProbe();

    static void enable(ServerLevel level) {
        if (NATIVE || !(level.getChunkSource().getGenerator() instanceof ReliefGenerator)) return;
        var access = (RegionWorkerAccess)level.getChunkSource().chunkMap;
        ((EmptyRegionProbe)access.abto$worker()).abto$enableRegionProbe();
    }

    static boolean empty(RegionFileStorage store, Set<ChunkPos> pending, int rx, int rz) {
        for (var p : pending) if (p.getRegionX() == rx && p.getRegionZ() == rz) return false;
        try {
            var file = ((RegionStoreAccess)(Object)store).abto$region(ChunkPos.minFromRegion(rx, rz));
            for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) {
                if (file.hasChunk(new ChunkPos((rx << 5) + x, (rz << 5) + z))) return false;
            }
            return true;
        } catch (IOException | RuntimeException unavailable) {
            return false;
        }
    }
}

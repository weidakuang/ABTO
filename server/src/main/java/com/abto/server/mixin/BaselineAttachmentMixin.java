package com.abto.server.mixin;

import com.abto.server.BaselineCarrier;
import java.util.concurrent.CompletableFuture;
import org.spongepowered.asm.mixin.*;

@Mixin(net.minecraft.world.level.chunk.ChunkAccess.class)
public abstract class BaselineAttachmentMixin implements BaselineCarrier {
    @Unique private volatile CompletableFuture<byte[]> abto$pristine;
    public CompletableFuture<byte[]> abto$baseline(){return abto$pristine;}
    public void abto$baseline(CompletableFuture<byte[]> value){abto$pristine=value;}
}

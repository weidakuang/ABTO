package com.abto.server;

import java.util.concurrent.CompletableFuture;

/** Generation artifact owned by a native in-memory chunk. Never serialized into world saves. */
public interface BaselineCarrier {
    CompletableFuture<byte[]> abto$baseline();
    void abto$baseline(CompletableFuture<byte[]> baseline);
}

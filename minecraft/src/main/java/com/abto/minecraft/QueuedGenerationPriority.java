package com.abto.minecraft;

/** Published queue level; safe to read from ABTO scheduling worker threads. */
public interface QueuedGenerationPriority {
    int abto$queuePriority();
}

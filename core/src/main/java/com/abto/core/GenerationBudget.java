package com.abto.core;

import java.util.concurrent.TimeUnit;

/** Owner-thread latency guard. A slow candidate yields native terrain and pauses new offers. */
public final class GenerationBudget {
    private final long waitNanos;
    private long resumeAt;
    private boolean paused;
    public GenerationBudget(int waitMillis){waitNanos=TimeUnit.MILLISECONDS.toNanos(waitMillis);}
    public long deadline(long now){return now+waitNanos;}
    public boolean mayOffer(long now){return !paused||now-resumeAt>=0;}
    public boolean expired(long now,long deadline){return now-deadline>=0;}
    public void slow(long now){paused=true;resumeAt=now+TimeUnit.SECONDS.toNanos(10);}
}

package com.abto.minecraft;

import jdk.jfr.*;

/** Opt-in JFR observations. No positions, world seeds, account IDs or chunk content are recorded. */
public final class Measurements {
    private Measurements() {}
    private static final boolean JOURNEY=Boolean.getBoolean("abto.diagnosticJourney");
    @Name("abto.ChunkJourney") @Label("ABTO per-request readiness") @Category("ABTO") @StackTrace(false)
    public static final class ChunkJourney extends Event {
        public long sessionHigh,sessionLow,request,revision;
        public String phase;
    }
    /** Explicit diagnostic only. Ephemeral request identity, no account/world IDs,
     * coordinates, seed, key, challenge, digest or chunk data. Cross-process times
     * may only be compared when the clocks are known to be aligned (local tests).
     */
    public static void journey(com.abto.core.Proof.Context context,String phase){
        if(!JOURNEY)return;
        var event=new ChunkJourney();if(!event.isEnabled())return;
        event.sessionHigh=context.session().getMostSignificantBits();event.sessionLow=context.session().getLeastSignificantBits();
        event.request=context.request();event.revision=context.revision();event.phase=phase;event.commit();
    }
    @Name("abto.GenerationStage") @Label("ABTO generation stage wait and service") @Category("ABTO") @StackTrace(false)
    public static final class GenerationStage extends Event {
        public String context,dimension,status,phase;
        public double milliseconds;
    }
    /** Service includes native asynchronous waiting: this is explicitly NOT CPU time. */
    public static void generationStage(net.minecraft.world.level.chunk.status.WorldGenContext context,
                                       net.minecraft.world.level.chunk.status.ChunkStep step,String phase,long started) {
        var event=new GenerationStage();if(!event.isEnabled())return;
        event.context=context.level().getServer() instanceof com.abto.minecraft.generation.MemoryServer?"candidate":"authority";
        event.dimension=context.level().dimension().identifier().toString();
        event.status=step.targetStatus().toString();event.phase=phase;
        event.milliseconds=(System.nanoTime()-started)/1_000_000.0;event.commit();
    }
    @Name("abto.Pipeline") @Label("ABTO generation pipeline") @Category("ABTO") @StackTrace(false)
    public static final class Pipeline extends Event {
        public String result;
        public double milliseconds;
    }
    public static void pipeline(String result,long started){var e=new Pipeline();if(!e.isEnabled())return;e.result=result;e.milliseconds=(System.nanoTime()-started)/1_000_000.0;e.commit();}
    @Name("abto.Transfer") @Label("ABTO initial chunk decision") @Category("ABTO") @StackTrace(false)
    public static final class Transfer extends Event {
        public String result;
        @Label("Task milliseconds") public double milliseconds;
    }
    @Name("abto.Candidate") @Label("ABTO client candidate") @Category("ABTO") @StackTrace(false)
    public static final class Candidate extends Event {
        public String result;
        @Label("Task milliseconds") public double milliseconds;
    }
    @Name("abto.TlsRecord") @Label("ABTO encrypted payload bytes") @Category("ABTO") @StackTrace(false)
    public static final class TlsRecord extends Event {
        public String direction;
        @DataAmount(DataAmount.BYTES) public long bytes;
    }
    @Name("abto.ServerTick") @Label("Server rolling mean MSPT") @Category("ABTO") @StackTrace(false)
    public static final class ServerTick extends Event {
        public double milliseconds;
    }
    @Name("abto.SendQueue") @Label("Native chunk send queue") @Category("ABTO") @StackTrace(false)
    public static final class SendQueue extends Event {
        public int pendingChunks,unacknowledgedBatches;
        public float desiredChunksPerTick;
    }
    public static void sendQueue(int pending,float desired,int unacknowledged) {
        var event=new SendQueue();if(!event.isEnabled())return;
        event.pendingChunks=pending;event.desiredChunksPerTick=desired;event.unacknowledgedBatches=unacknowledged;event.commit();
    }
    @Name("abto.StrictQueue") @Label("ABTO strict transfer admission and dependencies") @Category("ABTO") @StackTrace(false)
    public static final class StrictQueue extends Event {
        public int waitingInterest,reservedWorkers,offered,baselinePending,authorityPending,proofPending,preparing,matched;
    }
    public static void strictQueue(int waiting,int reserved,int offered,int baselines,int authorities,int proofs,int preparing,int matched) {
        var event=new StrictQueue();if(!event.isEnabled())return;
        event.waitingInterest=waiting;event.reservedWorkers=reserved;event.offered=offered;
        event.baselinePending=baselines;event.authorityPending=authorities;event.proofPending=proofs;event.preparing=preparing;event.matched=matched;event.commit();
    }
    @Name("abto.FrameInterval") @Label("Client render callback interval") @Category("ABTO") @StackTrace(false)
    public static final class FrameInterval extends Event {
        public double milliseconds;
    }
    public static void transfer(String result,long started) {
        var event=new Transfer();if(!event.isEnabled())return;
        event.result=result;event.milliseconds=(System.nanoTime()-started)/1_000_000.0;event.commit();
    }
    public static void candidate(String result,long started) {
        var event=new Candidate();if(!event.isEnabled())return;
        event.result=result;event.milliseconds=(System.nanoTime()-started)/1_000_000.0;event.commit();
    }
    public static void record(String direction,long bytes) {
        var event=new TlsRecord();if(!event.isEnabled())return;
        event.direction=direction;event.bytes=bytes;event.commit();
    }
    public static void serverTick(long nanos) {
        var event=new ServerTick();if(!event.isEnabled())return;
        event.milliseconds=nanos/1_000_000.0;event.commit();
    }
    public static void frame(long nanos) {
        var event=new FrameInterval();if(!event.isEnabled())return;
        event.milliseconds=nanos/1_000_000.0;event.commit();
    }
}

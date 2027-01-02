package com.abto.client;

import com.abto.core.*;
import com.abto.minecraft.*;
import com.abto.minecraft.generation.MemoryGeneration;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;

public final class ClientRuntime {
    static final boolean PREFER_FULL=Boolean.getBoolean("abto.preferFullChunks");
    private static volatile Session session;
    private static volatile boolean stopping;
    private static final java.util.concurrent.atomic.LongAdder shutdownRecords=new java.util.concurrent.atomic.LongAdder();
    private static long lastFrame;
    private ClientRuntime() {}
    /** Drain private worlds before Minecraft shuts down the shared native I/O executor. */
    public static CompletableFuture<Void> prepareStop(){
        stopping=true;
        ClientPrewarm.close();var s=session;session=null;if(s!=null)s.close();
        return ClientPrewarm.retirement();
    }
    public static boolean stopping(){return stopping;}
    public static long shutdownRecordsDiscarded(){return shutdownRecords.sum();}
    public static void receive(Connection connection,byte[] data){
        if(stopping){shutdownRecords.increment();return;}
        var s=session;
        if(s==null||s.connection!=connection){
            // Recheck after reading the volatile session: stop may have just detached it.
            if(stopping){shutdownRecords.increment();return;}
            if(connection.isConnected())connection.disconnect(Component.literal("ABTO: unexpected connection"));
            return;
        }
        if(!s.closed)s.tls.receive(data);
    }
    public static void forget(int x,int z){var s=session;if(s!=null&&s.localPacketDepth==0){s.clearUpdates(new net.minecraft.world.level.ChunkPos(x,z).pack());var level=Minecraft.getInstance().level;if(s.generation!=null&&level!=null)s.generation.forget(level.dimension().identifier().toString(),x,z);}if(s!=null&&s.localPacketDepth==0)for(var c:List.copyOf(s.candidates.values()))if(c.context.x()==x&&c.context.z()==z)s.retire(c,ClientWork.NATIVE_REPLACED,false);}
    public static void clearCandidates(){var s=session;if(s!=null){s.nativeUpdates.clear();s.updateBytes=0;s.updateCount=0;if(s.generation!=null)s.generation.clearResident();}if(s!=null)for(var c:List.copyOf(s.candidates.values()))s.retire(c,ClientWork.CANCELLED,true);}
    /** Only guards ABTO's initial screen; normal play, vanilla sessions and disconnects are untouched. */
    public static boolean waitingForPlayerTerrain() {
        var s=session;var mc=Minecraft.getInstance();
        if(s==null||s.closed||mc.player==null||mc.level==null)return false;
        // Spectators can pass vanilla readiness before CONFIG arrives. Authentication
        // negotiation is itself a barrier; do not open a void during that interval.
        if(s.config==null)return true;
        if(!s.strict)return false;
        var pos=mc.player.chunkPosition();
        return mc.level.getChunkSource().getChunk(pos.x(),pos.z(),false)==null;
    }
    public static boolean networkFull() {
        var s=session;if(s==null||s.localPacketDepth!=0)return false;
        if(s.config==null||s.strict){s.fail(new IllegalStateException("ABTO strict initial terrain packet rejected"));return true;}return false;
    }
    public static boolean nativeUpdate(net.minecraft.network.protocol.Packet<?> packet) {
        var s=session;var level=Minecraft.getInstance().level;
        if(s==null||!s.strict||s.localPacketDepth!=0||level==null)return false;
        if(packet instanceof net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket biomes&&biomes.chunkBiomeData().size()>1) {
            for(var data:biomes.chunkBiomeData()) {
                var single=new net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket(List.of(data));
                if(!nativeUpdate(single))s.localPacket(single);
            }
            return true;
        }
        var position=NativeUpdates.position(packet);if(position==null)return false;
        if(level.getChunkSource().getChunk((int)(long)position,(int)(position>>32),false)!=null)return false;
        try {
            var copy=NativeUpdates.copy(packet,level.registryAccess());
            if(s.updateCount>=8192||s.updateBytes+copy.bytes()>32*1024*1024)throw new IllegalStateException("ABTO initial client update queue limit");
            s.nativeUpdates.computeIfAbsent(position,key->new ArrayList<>()).add(copy);s.updateBytes+=copy.bytes();s.updateCount++;
        }catch(Exception error){s.fail(error);}return true;
    }
    private record LocalAction(Session session,Runnable action) implements net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> {
        private static final net.minecraft.network.protocol.PacketType<LocalAction> TYPE=new net.minecraft.network.protocol.PacketType<>(net.minecraft.network.protocol.PacketFlow.CLIENTBOUND,net.minecraft.resources.Identifier.parse("abto:local_action"));
        public net.minecraft.network.protocol.PacketType<LocalAction> type(){return TYPE;}
        public void handle(net.minecraft.network.protocol.game.ClientGamePacketListener listener){if(!session.closed)try{action.run();}catch(Exception e){session.fail(e);}}
    }
    private record Inbound(Session session,Frames.Message message) implements net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> {
        private static final net.minecraft.network.protocol.PacketType<Inbound> TYPE=new net.minecraft.network.protocol.PacketType<>(net.minecraft.network.protocol.PacketFlow.CLIENTBOUND,net.minecraft.resources.Identifier.parse("abto:local_tls"));
        public net.minecraft.network.protocol.PacketType<Inbound> type(){return TYPE;}
        public void handle(net.minecraft.network.protocol.game.ClientGamePacketListener listener){try{if(!session.closed)session.message(message);}catch(Exception e){session.fail(e);}}
    }
    public static void register() {
        ClientPrewarm.register();
        AbtoNetwork.register((record,ctx)->receive(ctx.getConnection(),record.data()));
        ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(e->connect(e.getConnection()));
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(e->{ClientPrewarm.close();var s=session;if(s!=null&&(e.getConnection()==null||e.getConnection()==s.connection)){session=null;s.close();}});
        net.minecraftforge.event.TickEvent.ClientTickEvent.Pre.BUS.addListener(e->{ClientPrewarm.tick();var s=session;if(s!=null&&!s.closed){
            if(s.config==null&&System.nanoTime()>s.authDeadline){s.fail(new TimeoutException("authorization deadline"));return;}
            s.expirePreviews();s.requestChunks();}});
        net.minecraftforge.event.TickEvent.RenderTickEvent.Post.BUS.addListener(e->{
            long now=System.nanoTime();if(session!=null&&lastFrame!=0)Measurements.frame(now-lastFrame);lastFrame=now;
        });
    }
    private static void connect(Connection connection) {
        if(stopping)return;
        if(session!=null)session.close();
        session=null;
        try {C2meGeneration.start();session=new Session(connection);session.tls.start();}
        catch(Exception e){C2meGeneration.stop();connection.disconnect(Component.literal("ABTO: cannot read the server address or trust record. Check config/abto/trusted-servers."));}
    }
    static boolean hasConfirmedChunk(EndpointTrust trust,Protocol.Config config,Proof.Context context){
        return Session.cache.hasHint(trust.scope(),config,context);
    }
    private static final class Session implements AutoCloseable {
        final Connection connection;final WorkPools pools=new WorkPools("client");final TlsPipe tls;
        static final VerifiedCache cache=new VerifiedCache(4096,Math.clamp(Integer.getInteger("abto.cacheMiB",64),0,256)*1024L*1024L);
        final EndpointTrust trust;
        final ServiceProof.Challenge challenge;
        final long authDeadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
        void authorize(){tls.send(challenge.request());}
        Protocol.Config config;volatile boolean closed;MemoryGeneration generation;
        final java.util.concurrent.atomic.AtomicBoolean closeOnce=new java.util.concurrent.atomic.AtomicBoolean();
        final Map<Long,Candidate> candidates=new HashMap<>();final RequestWindow offers=new RequestWindow();final RequestWindow ended=new RequestWindow();
        final Map<Long,Lease> retiring=new HashMap<>();
        int localPacketDepth;boolean strict,relief;
        private final FlightWindow flight=new FlightWindow();
        private final ArrivalPolicy arrival=new ArrivalPolicy();
        net.minecraft.world.level.ChunkPos lastCenter;
        boolean generationReady;long nextDemandAt,demandRefreshAt,demandSequence;String demandDimension="";List<Long> lastDemand=List.of();
        private int[] stationary;private int lastRadius;
        void requestChunks(){
            var mc=Minecraft.getInstance();var level=mc.level;var player=mc.player;
            long now=System.nanoTime();
            if(!strict||!generationReady||closed||level==null||player==null)return;
            if(now<nextDemandAt&&lastCenter!=null&&lastCenter.getChessboardDistance(player.chunkPosition())<8
                    &&demandDimension.equals(level.dimension().identifier().toString()))return;
            lastCenter=player.chunkPosition();
            nextDemandAt=now+TimeUnit.MILLISECONDS.toNanos(200);
            var center=player.chunkPosition();var motion=player.getDeltaMovement();
            int radius=Math.clamp(mc.options.getEffectiveRenderDistance(),2,32);
            var missing=new ArrayList<Long>(ChunkDemand.MAX_POSITIONS);
            if(flight.observe(center.x(),center.z(),now)||Math.abs(motion.x)+Math.abs(motion.z)<.01){
                if(stationary==null||radius!=lastRadius){
                    stationary=ChunkDemand.stationaryOrder(radius);lastRadius=radius;
                }
                for(int offset:stationary){
                    int x=center.x()+(offset>>>8)-radius-1,z=center.z()+(offset&255)-radius-1;
                    if(net.minecraft.server.level.ChunkTrackingView.isWithinDistance(center.x(),center.z(),radius,x,z,true)
                        &&level.getChunkSource().getChunk(x,z,false)==null){
                        missing.add(net.minecraft.world.level.ChunkPos.pack(x,z));
                        if(missing.size()==ChunkDemand.MAX_POSITIONS)break;
                    }
                }
            }else{
                for(int dx=-radius-1;dx<=radius+1;dx++)for(int dz=-radius-1;dz<=radius+1;dz++){
                    int x=center.x()+dx,z=center.z()+dz;
                    if(net.minecraft.server.level.ChunkTrackingView.isWithinDistance(center.x(),center.z(),radius,x,z,true)
                        &&level.getChunkSource().getChunk(x,z,false)==null)missing.add(net.minecraft.world.level.ChunkPos.pack(x,z));
                }
                missing.sort(ChunkDemand.priority(center.x(),center.z(),motion.x,motion.z));
            }
            var positions=List.copyOf(missing.subList(0,Math.min(missing.size(),ChunkDemand.MAX_POSITIONS)));
            String dimension=level.dimension().identifier().toString();
            if(relief&&dimension.equals("minecraft:overworld"))arrival.observe(center.x(),center.z(),radius,now);
            if(generation!=null)generation.prioritize(dimension,positions,center.x(),center.z());
            if(dimension.equals(demandDimension)&&positions.equals(lastDemand)&&now<demandRefreshAt)return;
            demandRefreshAt=now+TimeUnit.SECONDS.toNanos(1);demandDimension=dimension;lastDemand=positions;
            control(new Frames.Message(Frames.DEMAND,0,new ChunkDemand(++demandSequence,dimension,positions,cache.hints(dimension,positions)).encodeAround(config,center.x(),center.z())));
        }
        final Map<Long,List<NativeUpdates.Copy>> nativeUpdates=new HashMap<>();int updateBytes,updateCount;
        void clearUpdates(long position){var updates=nativeUpdates.remove(position);if(updates!=null){updateCount-=updates.size();for(var update:updates)updateBytes-=update.bytes();}}
        void replayUpdates(long position){var updates=nativeUpdates.get(position);if(updates==null)return;clearUpdates(position);for(var update:updates)localPacket(update.packet());}
        private static final class Lease {
            final long request,started=System.nanoTime();
            CompletableFuture<ChunkSnapshots.Installable> job;
            CompletableFuture<Void> released=CompletableFuture.completedFuture(null);
            volatile boolean retired;
            Lease(long request){this.request=request;}
        }
        private static final class Candidate {
            final Proof.Context context;final long started=System.nanoTime();Snapshot snapshot;
            final Lease lease;ChunkSnapshots.Installable generated;
            boolean manifestSent,accepted,cached,requestedFull;byte[] initialUpdatesCommitment,pendingTag;
            boolean previewAllowed,previewed;
            net.minecraft.client.multiplayer.ClientLevel previewLevel;
            net.minecraft.world.level.chunk.LevelChunk previewChunk;
            net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket packet;
            Candidate(Proof.Context context){this(context,new Lease(context.request()));}
            Candidate(Proof.Context context,Lease lease){this.context=context;this.lease=lease;}
        }
        void onPacketThread(Runnable action) {
            var listener=connection.getPacketListener();
            if(!closed&&listener instanceof net.minecraft.network.protocol.game.ClientGamePacketListener game)
                Minecraft.getInstance().packetProcessor().scheduleIfPossible(game,new LocalAction(this,action));
        }
        final ArrayList<Frames.Message> controls=new ArrayList<>();
        void control(Frames.Message frame) {
            if(!strict){tls.send(frame);return;}
            controls.add(frame);
            if(controls.size()==1)onPacketThread(this::flushControls);
            else if(controls.size()==32)flushControls();
        }
        void flushControls(){
            if(controls.isEmpty())return;
            tls.sendBatch(controls);controls.clear();
        }
        void report(long id,ClientWork event) {
            if(closed)return;
            // Successful strict transitions are already represented by PROOF/RELEASE.
            // Keep local timings, but do not send an extra TLS record for each log event.
            if(!strict||event==ClientWork.FAILED||event==ClientWork.REJECTED_BUSY||event==ClientWork.REJECTED_CONTEXT)
                control(new Frames.Message(Frames.CLIENT_EVENT,id,event.encode()));
            var candidate=candidates.get(id);var lease=candidate==null?retiring.get(id):candidate.lease;
            Measurements.candidate(event.name().toLowerCase(Locale.ROOT),lease==null?System.nanoTime():lease.started);
        }
        void retire(Candidate c,ClientWork reason,boolean withdraw) {
            if(c.lease.retired||candidates.get(c.context.request())!=c)return;
            candidates.remove(c.context.request());ended.observe(c.context.request());
            if(withdraw){withdraw(c);clearUpdates(new net.minecraft.world.level.ChunkPos(c.context.x(),c.context.z()).pack());}
            c.lease.retired=true;
            retiring.put(c.lease.request,c.lease);
            report(c.context.request(),reason);
            if(c.lease.job!=null)c.lease.job.cancel(false);
            // Future cancellation alone is not a free worker: wait for the batch and RAM world to close.
            c.lease.released.whenComplete((v,error)->onPacketThread(()->{retiring.remove(c.lease.request);control(new Frames.Message(Frames.RELEASE,c.lease.request,new byte[0]));}));
        }
        void localPacket(net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> packet) {
            var listener=Minecraft.getInstance().getConnection();if(listener==null)return;
            localPacketDepth++;try{packet.handle(listener);}finally{localPacketDepth--;}
        }
        void install(Candidate candidate,net.minecraft.client.multiplayer.ClientLevel level) {
            if(closed||candidate.lease.retired||candidates.get(candidate.context.request())!=candidate)return;
            var minecraft=Minecraft.getInstance();
            if(minecraft.level!=level){retire(candidate,ClientWork.CANCELLED,true);return;}
            if(!candidate.accepted||candidate.packet==null||minecraft.getConnection()==null)throw new IllegalStateException("unprepared candidate installation");
            // Packet ownership, native light/load events and queued updates retain their order.
            if(!candidate.previewed)localPacket(candidate.packet);
            replayUpdates(new net.minecraft.world.level.ChunkPos(candidate.context.x(),candidate.context.z()).pack());
            if(strict)cache.remember(candidate.context,candidate.snapshot);
            retire(candidate,ClientWork.CONFIRMED,false);
            Measurements.candidate("installed",candidate.started);
            Measurements.journey(candidate.context,"client_installed");
        }
        void withdraw(Candidate c) {
            var level=Minecraft.getInstance().level;
            if(c.previewed&&level==c.previewLevel&&level!=null&&level.getChunkSource().getChunk(c.context.x(),c.context.z(),false)==c.previewChunk) {
                localPacket(new net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket(new net.minecraft.world.level.ChunkPos(c.context.x(),c.context.z())));
                report(c.context.request(),ClientWork.PREVIEW_REVOKED);
            }
            c.previewed=false;c.previewChunk=null;c.previewLevel=null;
        }
        boolean distant(Candidate c) {
            var player=Minecraft.getInstance().player;if(player==null)return false;var pos=player.chunkPosition();
            return Math.max(Math.abs((long)pos.x()-c.context.x()),Math.abs((long)pos.z()-c.context.z()))>2;
        }
        void preview(Candidate c) {
            var level=Minecraft.getInstance().level;
            if(!c.previewAllowed||c.previewed||c.packet==null||c.lease.retired||level==null||!distant(c)
                ||System.nanoTime()-c.lease.started>=TimeUnit.SECONDS.toNanos(4)
                ||!c.context.dimension().equals(level.dimension().identifier().toString())||level.getChunkSource().getChunk(c.context.x(),c.context.z(),false)!=null)return;
            localPacket(c.packet);
            var chunk=level.getChunkSource().getChunk(c.context.x(),c.context.z(),false);
            if(chunk!=null){c.previewed=true;c.previewLevel=level;c.previewChunk=chunk;report(c.context.request(),ClientWork.PREVIEW_SHOWN);}
        }
        void expirePreviews() {
            for(var c:List.copyOf(candidates.values()))if(c.previewed&&(!distant(c)||System.nanoTime()-c.lease.started>TimeUnit.SECONDS.toNanos(4))) {
                // Keep the candidate for an ACCEPT already in flight; only withdraw its provisional image.
                withdraw(c);c.previewAllowed=false;
            }
        }
        Session(Connection connection)throws Exception {
            this.connection=connection;
            javax.net.ssl.SSLContext identity;
            try{trust=ClientPrewarm.endpoint(connection);identity=TlsContexts.endpoint(trust);challenge=new ServiceProof.Challenge(ServiceProof.Phase.PLAY);}catch(Exception e){pools.close();throw e;}
            tls=new TlsPipe(identity,true,pools.io,b->AbtoNetwork.send(connection,b),m->{
                var listener=connection.getPacketListener();
                if(!(listener instanceof net.minecraft.network.protocol.game.ClientGamePacketListener game))throw new IllegalStateException("TLS outside play state");
                // 26.2 uses a dedicated packet queue. Minecraft.execute would allow vanilla updates to overtake ACCEPT.
                Minecraft.getInstance().packetProcessor().scheduleIfPossible(game,new Inbound(this,m));
            },this::authorize,this::fail,!Boolean.getBoolean("abto.legacyFullChunks"));
        }
        void message(Frames.Message message)throws Exception {
            if(config!=null){chunkMessage(message);return;}
            if(message.type()!=Frames.CONFIG||message.request()!=0||config!=null)throw new IllegalStateException("unexpected protocol state");
            Protocol.Config decoded;
            var bytes=message.body();
            try{decoded=challenge.open(bytes);}finally{Arrays.fill(bytes,(byte)0);message.erase();}
            configure(decoded);
        }
        void configure(Protocol.Config decoded)throws Exception {
            try{config=ClientPrewarm.resolveConfiguration(connection,decoded);}finally{if(config!=decoded)decoded.destroy();}
            strict=GenerationDescriptor.ordered(config.generator());
            boolean nativeDelivery=GenerationDescriptor.NATIVE.equals(config.generator());
            if(!strict&&!nativeDelivery&&!Distribution.DEVELOPMENT)throw new IllegalStateException("authorized generation required");
            var player=Minecraft.getInstance().player;
            if(player==null||!config.player().equals(player.getUUID()))
                throw new IllegalStateException("registry/account mismatch");
            boolean compatible=!nativeDelivery&&AbtoConfig.options().localGeneration()&&C2meGeneration.compatible()
                &&MessageDigest.isEqual(config.fingerprint(),GenerationDescriptor.fingerprint(config.generator()));
            if(strict&&!compatible)throw new IllegalStateException("ABTO strict generator unavailable/incompatible");
            ClientPrewarm.confirm(trust,challenge);
            if(strict)cache.bind(trust.scope(),config);
            relief=strict&&GenerationDescriptor.reliefOverworld(config.generator());
            boolean full=strict&&PREFER_FULL;
            if(compatible){
                generation=ClientPrewarm.take(connection,config);
                if(!full&&generation==null)generation=new MemoryGeneration(config.generator(),Minecraft.getInstance(),strict,strict);
            }
            var bound=config;
            config=new Protocol.Config(bound.session(),bound.player(),bound.world(),bound.key(),bound.fingerprint(),"");
            bound.destroy();
            var hello=Arrays.copyOf(config.fingerprint(),33);hello[32]=full?Protocol.VERIFIED_FULL:(byte)(compatible?3:0);
            tls.send(new Frames.Message(Frames.HELLO,0,hello));
            if(full){
                tls.send(new Frames.Message(Frames.READY,0,new byte[0]));
                generationReady=true;requestChunks();
                return;
            }
            if(generation!=null)generation.warmUp().whenComplete((v,error)->Minecraft.getInstance().execute(()->{
                if(closed)return;
                if(error!=null){if(strict){fail(error);return;}com.mojang.logging.LogUtils.getLogger().warn("ABTO generation warmup failed; retaining native synchronization",error);generation.close();return;}
                tls.send(new Frames.Message(Frames.READY,0,new byte[0]));
                generationReady=true;requestChunks();
            }));
        }
        void prove(Candidate candidate,int type){
            byte[] digest=candidate.snapshot.digest();
            byte[] tag=Proof.create(config.key(),candidate.context,digest);
            if(strict&&type==Frames.PROOF){
                candidate.pendingTag=tag;
                control(new Frames.Message(Frames.EXPECTED_PROOF,candidate.context.request(),tag));
            }else control(new Frames.Message(type,candidate.context.request(),new Protocol.Attestation(digest,tag).encode()));
        }
        void requestFull(Candidate candidate){
            if(candidate.requestedFull||candidate.accepted||candidate.context.revision()>=Recovery.REVISION)throw new IllegalStateException("invalid recovery request");
            candidate.requestedFull=true;
            control(new Frames.Message(Frames.REQUEST_FULL,candidate.context.request(),new byte[0]));
            Measurements.pipeline("full_requested",candidate.started);
        }
        void generate(Candidate candidate,net.minecraft.client.multiplayer.ClientLevel level){
            var minecraft=Minecraft.getInstance();var context=candidate.context;
            if(strict&&(PREFER_FULL||relief&&context.dimension().equals("minecraft:overworld")
                    &&arrival.take(context.x(),context.z(),System.nanoTime()))){
                requestFull(candidate);
                control(new Frames.Message(Frames.GENERATION_RELEASE,context.request(),new byte[0]));
                return;
            }
            try{
                int min=level.getMinSectionY(),sections=level.getSectionsCount();var registries=level.registryAccess();
                var submission=generation.requestInstallable(context.dimension(),context.x(),context.z());candidate.lease.job=submission.result();candidate.lease.released=submission.released();
                if(strict)submission.released().whenComplete((v,error)->onPacketThread(()->{


                    if(!candidate.lease.retired)control(new Frames.Message(Frames.GENERATION_RELEASE,context.request(),new byte[0]));
                }));
                candidate.lease.job.thenApplyAsync(generated->{
                    Measurements.journey(context,"client_candidate_ready");
                    var snapshot=generated.snapshot();candidate.generated=generated;
                    try {if(candidate.lease.retired)throw new CancellationException("retired candidate");



                        if(!strict)candidate.packet=ChunkSnapshots.packet(snapshot,registries,context.x(),context.z(),min,sections,generated);
                        return snapshot;}
                    catch(Exception e){throw new CompletionException(e);}
                },pools.codec).whenComplete((snapshot,error)->onPacketThread(()->{
                    if(closed||candidates.get(context.request())!=candidate)return;
                    if(error!=null||minecraft.level!=level){
                        if(strict&&minecraft.level==level){requestFull(candidate);return;}
                        if(error!=null)com.mojang.logging.LogUtils.getLogger().warn("ABTO candidate generation failed",error);
                        retire(candidate,ClientWork.FAILED,true);decline(context.request());return;
                    }
                    candidate.snapshot=snapshot;
                    report(context.request(),ClientWork.GENERATED);preview(candidate);
                    Measurements.journey(context,"client_proof_sent");
                    prove(candidate,Frames.PROOF);
                }));
            }catch(RuntimeException error){
                if(!strict)throw error;
                requestFull(candidate);
            }
        }
        void recover(Frames.Message message,Candidate previous,net.minecraft.client.multiplayer.ClientLevel level)throws Exception{
            byte[] wire=message.body();
            boolean compact=tls.compactRecovery();
            var context=Recovery.context(config,message.request(),previous.context,wire,compact);
            var candidate=new Candidate(context,previous.lease);
            candidates.put(message.request(),candidate);
            var registry=level.registryAccess();int min=level.getMinSectionY(),sections=level.getSectionsCount();
            CompletableFuture.supplyAsync(()->{
                try{
                    Snapshot snapshot=Recovery.decode(wire,compact);
                    candidate.packet=ChunkSnapshots.packet(snapshot,registry,context.x(),context.z(),min,sections);
                    return snapshot;
                }catch(Exception e){throw new CompletionException(e);}
            },pools.codec).whenComplete((snapshot,error)->onPacketThread(()->{
                if(closed||candidate.lease.retired||candidates.get(message.request())!=candidate)return;
                if(Minecraft.getInstance().level!=level){retire(candidate,ClientWork.CANCELLED,true);return;}
                if(error!=null){fail(error);return;}
                candidate.snapshot=snapshot;
                prove(candidate,Frames.PROOF);
                Measurements.pipeline("full_reproved",candidate.started);
            }));
        }
        void chunkMessage(Frames.Message message)throws Exception {
            if(strict&&(message.type()==Frames.DELTA||message.type()==Frames.BASELINE_REQUEST||message.type()==Frames.PREVIEW))throw new IllegalStateException("ABTO strict initial correction/preview forbidden");
            if(message.type()==Frames.CANCEL){offers.observe(message.request());var old=candidates.get(message.request());if(old!=null)retire(old,ClientWork.CANCELLED,true);return;}
            var minecraft=Minecraft.getInstance();
            if(Distribution.DEVELOPMENT&&message.type()==Frames.PREVIEW) {
                if(message.body().length!=0)throw new IllegalStateException("preview payload");
                var candidate=candidates.get(message.request());if(candidate!=null){candidate.previewAllowed=true;preview(candidate);}return;
            }
            if(Distribution.DEVELOPMENT&&message.type()==Frames.BASELINE_REQUEST) {
                var candidate=candidates.get(message.request());
                if(candidate==null||candidate.requestedFull||candidate.snapshot==null||!candidate.snapshot.hasDigest(message.body())){decline(message.request());return;}
                if(candidate.manifestSent)return;candidate.manifestSent=true;
                CompletableFuture.supplyAsync(()->Baseline.of(candidate.snapshot).encode(),pools.codec).whenComplete((bytes,error)->onPacketThread(()->{
                    if(closed||candidates.get(message.request())!=candidate)return;
                    if(error!=null){retire(candidate,ClientWork.FAILED,true);decline(message.request());return;}
                    byte[] mac=Proof.create(config.key(),candidate.context,Baseline.commitment(bytes));
                    tls.send(new Frames.Message(Frames.BASELINE,message.request(),Binary.write(out->{out.write(bytes);out.write(mac);})));
                }));return;
            }
            if(message.type()==Frames.PROOF_DETAIL){
                var candidate=candidates.get(message.request());
                if(candidate==null&&ended.observe(message.request())!=RequestWindow.Result.NEW)return;
                if(!strict||message.body().length!=0||candidate==null||candidate.accepted||candidate.requestedFull||candidate.pendingTag==null)
                    throw new IllegalStateException("unexpected proof detail request");
                var detail=new Protocol.Attestation(candidate.snapshot.digest(),candidate.pendingTag);
                candidate.pendingTag=null;
                control(new Frames.Message(Frames.PROOF,message.request(),detail.encode()));
                return;
            }
            if(message.type()==Frames.RECOVER||message.type()==Frames.REGENERATE){
                var previous=candidates.get(message.request());var level=minecraft.level;
                if(previous==null&&ended.observe(message.request())!=RequestWindow.Result.NEW)return;
                if(!strict||previous==null||previous.accepted||level==null||!previous.context.dimension().equals(level.dimension().identifier().toString()))
                    throw new IllegalStateException("unexpected recovery context");
                if(message.type()==Frames.REGENERATE){
                    byte[] challenge=message.body();var old=previous.context;
                    if(!previous.cached||challenge.length!=32||old.revision()!=0)throw new IllegalStateException("unexpected cache retry");
                    var next=new Candidate(Protocol.offer(config,message.request(),old.dimension(),old.x(),old.z(),0,challenge),previous.lease);
                    candidates.put(message.request(),next);generate(next,level);
                    Measurements.pipeline("cache_rejected",previous.started);
                }else{
                    if(previous.snapshot==null&&!previous.requestedFull||previous.cached&&previous.context.revision()!=0)throw new IllegalStateException("unexpected recovery");
                    recover(message,previous,level);
                }
                return;
            }
            if(message.type()==Frames.INITIAL_UPDATES) {
                if(!strict)throw new IllegalStateException("initial updates require pristine protocol");
                var previous=candidates.get(message.request());
                if(previous==null&&ended.observe(message.request())!=RequestWindow.Result.NEW)return;
                byte[] correction=message.body();byte[] commitment=Snapshot.sha256(correction);
                if(previous!=null&&previous.initialUpdatesCommitment!=null){
                    if(MessageDigest.isEqual(previous.initialUpdatesCommitment,commitment))return;
                    throw new IllegalStateException("conflicting initial updates");
                }
                if(previous==null||previous.requestedFull||previous.snapshot==null||previous.context.revision()!=0)throw new IllegalStateException("initial updates before baseline");
                var context=Correction.context(config,message.request(),previous.context,correction);
                var level=minecraft.level;if(level==null||!context.dimension().equals(level.dimension().identifier().toString()))throw new IllegalStateException("initial update dimension");
                var candidate=new Candidate(context,previous.lease);candidate.initialUpdatesCommitment=commitment;candidates.put(message.request(),candidate);
                Measurements.journey(context,"client_updates_received");
                var registry=level.registryAccess();int min=level.getMinSectionY(),sections=level.getSectionsCount();
                CompletableFuture.supplyAsync(()->{
                    try {var prepared=InitialChanges.prepare(previous.snapshot,Correction.expand(previous.snapshot,correction),registry,context.x(),context.z(),min,sections,previous.generated);
                        candidate.packet=prepared.packet();return prepared.snapshot();
                    }catch(Exception e){throw new CompletionException(e);}
                },pools.codec).whenComplete((snapshot,error)->onPacketThread(()->{
                    if(closed||candidates.get(message.request())!=candidate)return;
                    if(error!=null){requestFull(candidate);return;}if(minecraft.level!=level){retire(candidate,ClientWork.CANCELLED,true);return;}
                    candidate.snapshot=snapshot;Measurements.journey(context,"client_corrected_ready");prove(candidate,Frames.PROOF);
                }));return;
            }
            if(Distribution.DEVELOPMENT&&message.type()==Frames.DELTA) {
                var previous=candidates.get(message.request());
                if(previous==null||previous.snapshot==null){decline(message.request());return;}
                var in=Binary.input(message.body());var context=Protocol.decodeOffer(config,message.request(),Binary.bytes(in,1024));
                var compressed=Binary.bytes(in,Snapshot.MAX_BYTES);Binary.end(in);
                if(!context.dimension().equals(previous.context.dimension())||context.x()!=previous.context.x()||context.z()!=previous.context.z()
                    ||context.revision()<=previous.context.revision())throw new IllegalStateException("delta context");
                var level=minecraft.level;if(level==null||!context.dimension().equals(level.dimension().identifier().toString())){decline(message.request());return;}
                // Retract the unverified image before constructing a corrected snapshot.
                withdraw(previous);
                var candidate=new Candidate(context,previous.lease);candidates.put(message.request(),candidate);
                var registries=level.registryAccess();int min=level.getMinSectionY(),sections=level.getSectionsCount();
                CompletableFuture.supplyAsync(()->{
                    try {var snapshot=Delta.decode(Compression.decompress(compressed,Snapshot.MAX_BYTES)).apply(previous.snapshot);
                        candidate.packet=ChunkSnapshots.packet(snapshot,registries,context.x(),context.z(),min,sections);return snapshot;
                    }catch(Exception e){throw new CompletionException(e);}
                },pools.codec).whenComplete((snapshot,error)->onPacketThread(()->{
                    if(closed||candidates.get(message.request())!=candidate)return;
                    if(error!=null||minecraft.level!=level){retire(candidate,ClientWork.FAILED,true);decline(message.request());return;}
                    candidate.snapshot=snapshot;control(new Frames.Message(Frames.PROOF,message.request(),new Protocol.Attestation(snapshot.digest(),Proof.create(config.key(),context,snapshot.digest())).encode()));
                }));return;
            }
            if(message.type()==Frames.OFFER) {
                // Server snapshot jobs can finish out of request order. Old offers fall back, never kick a player.
                var freshness=offers.observe(message.request());
                if(freshness!=RequestWindow.Result.NEW){if(!candidates.containsKey(message.request())){decline(message.request());if(!retiring.containsKey(message.request()))control(new Frames.Message(Frames.RELEASE,message.request(),new byte[0]));}return;}
                var context=Protocol.decodeOffer(config,message.request(),message.body());
                var level=minecraft.level;
                if(level!=null&&context.dimension().equals(level.dimension().identifier().toString())&&level.getChunkSource().getChunk(context.x(),context.z(),false)!=null) {
                    report(message.request(),ClientWork.NATIVE_REPLACED);decline(message.request());control(new Frames.Message(Frames.RELEASE,message.request(),new byte[0]));return;
                }
                int capacity=strict?Protocol.MAX_CANDIDATE_WINDOW:4;
                if((generation==null&&!(strict&&PREFER_FULL))||candidates.size()>=capacity||level==null||!context.dimension().equals(level.dimension().identifier().toString())){
                    report(message.request(),candidates.size()>=capacity?ClientWork.REJECTED_BUSY:ClientWork.REJECTED_CONTEXT);decline(message.request());control(new Frames.Message(Frames.RELEASE,message.request(),new byte[0]));return;
                }
                var candidate=new Candidate(context);candidates.put(message.request(),candidate);
                Measurements.journey(context,"client_offer_received");
                report(message.request(),ClientWork.RECEIVED);
                if(strict){
                    if(context.revision()!=0)throw new IllegalStateException("unexpected offer revision");
                    var cached=cache.restore(context);
                    if(cached!=null){
                        candidate.snapshot=cached;candidate.cached=true;
                        prove(candidate,Frames.CACHE_PROOF);
                        Measurements.pipeline("cache_offered",candidate.started);
                        return;
                    }
                }
                generate(candidate,level);
                return;
            }
            if(message.type()==Frames.ACCEPT) {
                var candidate=candidates.get(message.request());
                if(candidate==null&&ended.observe(message.request())!=RequestWindow.Result.NEW)return;
                if(candidate==null||candidate.requestedFull||candidate.snapshot==null||!candidate.snapshot.hasDigest(message.body())||minecraft.level==null
                    ||!candidate.context.dimension().equals(minecraft.level.dimension().identifier().toString()))throw new IllegalStateException("invalid candidate acceptance");
                if(candidate.accepted)return;
                candidate.accepted=true;
                Measurements.journey(candidate.context,"client_accept_received");
                var level=minecraft.level;
                if(candidate.packet!=null){install(candidate,level);return;}
                // A baseline accepted without corrections is materialized only now. Keep
                // it unpublished and retain/defer native updates until the owner installs it.
                var registry=level.registryAccess();int min=level.getMinSectionY(),sections=level.getSectionsCount();
                CompletableFuture.supplyAsync(()->{
                    try{return ChunkSnapshots.packet(candidate.snapshot,registry,candidate.context.x(),candidate.context.z(),min,sections,candidate.generated);}
                    catch(Exception e){throw new CompletionException(e);}
                },pools.codec).whenComplete((packet,error)->onPacketThread(()->{
                    if(closed||candidate.lease.retired||candidates.get(message.request())!=candidate)return;
                    if(error!=null){fail(error);return;}
                    candidate.packet=packet;install(candidate,level);
                }));
                return;
            }
            throw new IllegalStateException("unexpected chunk message");
        }
        void decline(long request){control(new Frames.Message(Frames.DECLINE,request,new byte[0]));}
        void fail(Throwable error){
            com.mojang.logging.LogUtils.getLogger().error("ABTO client disconnected after a protocol/installation failure ({})",error.getClass().getSimpleName());
            close();connection.disconnect(Component.literal(trust.failure("ABTO: server authentication/protocol failed")));
        }
        @Override public void close(){if(!closeOnce.compareAndSet(false,true))return;closed=true;candidates.values().forEach(c->{if(c.lease.job!=null)c.lease.job.cancel(false);});candidates.clear();retiring.clear();nativeUpdates.clear();updateCount=0;updateBytes=0;challenge.close();tls.close();pools.close();if(generation!=null)ClientPrewarm.retire(generation);else C2meGeneration.stop();if(config!=null)config.destroy();}
    }
}

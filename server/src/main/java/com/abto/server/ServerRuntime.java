package com.abto.server;

import com.abto.core.*;
import com.abto.minecraft.*;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.SSLContext;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.network.CustomPayloadEvent;

/** Authority lives only here. Incoming client messages never write a world or a container. */
public final class ServerRuntime {
    private static final Map<Connection,Session> sessions=new ConcurrentHashMap<>();
    private static MinecraftServer server;
    private static WorkPools pools;
    private static SSLContext identity;
    private static AuthorityIssuer issuer;
    static void deliverConfig(TlsPipe pipe,ServiceProof.Phase phase,byte[] challenge,byte[] bytes){
        var sealed=issuer.present(phase,challenge,bytes);
        try{pipe.send(new Frames.Message(Frames.CONFIG,0,sealed));}
        finally{Arrays.fill(sealed,(byte)0);}
    }
    private static UUID world;
    private static AuthorityResidency residency;
    private static GenerationGovernor governor;
    private static com.abto.minecraft.generation.MemoryGeneration generation;
    private static Semaphore generationSlots=new Semaphore(8);
    private static CompletableFuture<Void> generationStopped=CompletableFuture.completedFuture(null);
    static com.abto.minecraft.generation.MemoryGeneration baselineGeneration(){
        if(generation==null)generation=new com.abto.minecraft.generation.MemoryGeneration(com.abto.minecraft.AuthorityDescriptor.of(server),server,true,true);
        return generation;
    }
    /** Admission happens on the server owner; slots live through worker cleanup, not publication. */
    record Baseline(Snapshot snapshot,boolean isolated){}
    static CompletableFuture<Baseline> tryBaseline(String dimension,int x,int z){return tryBaseline(dimension,x,z,false);}
    static CompletableFuture<Baseline> tryIndependentBaseline(String dimension,int x,int z){return tryBaseline(dimension,x,z,true);}
    private static CompletableFuture<Baseline> tryBaseline(String dimension,int x,int z,boolean isolated){
        var slots=generationSlots;
        if(!slots.tryAcquire())return null;
        var result=new CompletableFuture<Baseline>();
        var owner=server;
        try {
            var level=owner.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.Identifier.parse(dimension)));
            if(level==null)throw new IllegalArgumentException("unknown dimension");
            var nativeResult=isolated?CompletableFuture.<Snapshot>completedFuture(null):GeneratedBaselines.request(level,x,z);
            nativeResult.whenComplete((snapshot,error)->{
                Runnable complete=()->{
                    if(error!=null){slots.release();result.completeExceptionally(error);return;}
                    if(snapshot!=null){slots.release();result.complete(new Baseline(snapshot,false));return;}
                    if(server!=owner||result.isCancelled()){slots.release();result.cancel(false);return;}
                    // Existing saved chunks have no native pristine artifact. Reconstruct
                    // their baseline in isolation; never treat a modified world as pristine.
                    try {
                        var task=baselineGeneration().request(dimension,x,z);
                        task.released().whenComplete((v,failure)->slots.release());
                        task.result().whenComplete((value,failure)->{if(failure==null)result.complete(new Baseline(value,true));else result.completeExceptionally(failure);});
                        result.whenComplete((v,failure)->{if(result.isCancelled())task.result().cancel(false);});
                    }catch(Throwable failure){slots.release();result.completeExceptionally(failure);}
                };
                if(owner.isSameThread())complete.run();else owner.execute(complete);
            });
            return result;
        }catch(Throwable error){slots.release();throw error;}
    }
    public static void generationStopped(){generationStopped.whenComplete((v,e)->C2meGeneration.stop());}
    private ServerRuntime() {}
    static boolean orderedWorld(MinecraftServer owner) {
        if(!AbtoConfig.options().localGeneration())return false;
        // Protocol 19 negotiates a single transfer mode for the entire connection.
        for(var level:owner.getAllLevels())
            if(!(level.getChunkSource().getGenerator() instanceof OrderedNoiseGenerator))return false;
        var dimensions=owner.getWorldGenSettings().dimensions().dimensions();
        return !dimensions.isEmpty()&&dimensions.values().stream().allMatch(d->d.generator() instanceof OrderedNoiseGenerator);
    }
    static boolean authorized(MinecraftServer owner,net.minecraft.server.players.NameAndId account){
        if(!Distribution.restricted())return true;
        return owner.usesAuthentication()&&owner.getPlayerList().getWhiteList().isWhiteListed(account);
    }
    public static void start(MinecraftServer current) {
        generationStopped=CompletableFuture.completedFuture(null);generationSlots=new Semaphore(com.abto.core.ServerLoadPolicy.baselineCapacity(AbtoConfig.options().transferWindow()));server=current;world=UUID.randomUUID();pools=new WorkPools("server");
        governor=com.abto.server.DedicatedSettings.limits().adaptive()?new GenerationGovernor(AbtoConfig.options().generationThreads(),com.abto.server.DedicatedSettings.limits().targetMspt()):null;
        GeneratedBaselines.start();
        com.mojang.logging.LogUtils.getLogger().info("ABTO strict send priority: {}",StrictTransfers.priorityMode());
        residency=new AuthorityResidency(current);OrderedGeneration.decoratedObserver(residency::retain);
        // Native GameTestServer has no listener or player login surface.
        if(current instanceof net.minecraft.gametest.framework.GameTestServer)return;
        try {
            if(!current.usesAuthentication())throw new IllegalStateException("ABTO requires online-mode=true");
            var deployment=ServerIdentity.start(Path.of("config/abto"));
            issuer=deployment.issuer();identity=deployment.context();
            com.mojang.logging.LogUtils.getLogger().info("ABTO public fingerprints (TLS, service) {}",deployment.pins().strip().replace('\n',' '));
        } catch(Exception e){pools.close();throw new IllegalStateException("ABTO identity initialization failed",e);}

    }
    public static void join(ServerPlayer player) {
        var connection=player.connection.getConnection();
        if(!authorized(server,new net.minecraft.server.players.NameAndId(player.getGameProfile()))){
            connection.disconnect(Component.translatable("multiplayer.disconnect.not_whitelisted"));return;
        }
        ServerPrewarm.joined(connection);
        var session=new Session(player,connection);var previous=sessions.put(connection,session);if(previous!=null){previous.close();ServerTransfers.clear(previous);}refreshResidency();if(session.strict)StrictTransfers.seed(session);Frontier.start(session);session.tls.start();
    }
    public static void leave(ServerPlayer player){Frontier.restore();var s=sessions.remove(player.connection.getConnection());if(s!=null){s.close();ServerTransfers.clear(s);}refreshResidency();}
    private static void refreshResidency(){
        if(residency==null||server==null)return;
        var views=new ArrayList<>(ServerPrewarm.residencyViews());
        for(var s:sessions.values())if(!s.closed&&s.strict&&s.connection.isConnected()){
            var center=s.player.chunkPosition();
            int radius=Math.clamp(Math.min(s.player.requestedViewDistance(),server.getPlayerList().getViewDistance()),2,32);
            views.add(new AuthorityResidency.View(s.player.level(),center.x(),center.z(),radius+AuthorityResidency.HALO));
        }
        residency.views(views);
    }
    public static void resourcesReloaded() {
        // Existing candidates used the old generator/registry context. Reconnect to renegotiate.
        for(var s:sessions.values()) {
            if(s.strict){s.fail(new IllegalStateException("ABTO generator resources changed; reconnect required"));continue;}
            s.localGeneration=false;
            s.generationEligible=false;
            for(var p:s.pending.values()){p.full=true;p.matched=false;p.target=null;}
        }
    }
    public static void receive(AbtoNetwork.Record record,CustomPayloadEvent.Context context) {
        var s=sessions.get(context.getConnection());
        if(s==null){context.getConnection().disconnect(Component.literal("ABTO: unexpected authentication record"));return;}
        s.tls.receive(record.data());
    }
    public static boolean maySend(ServerPlayer player) {
        var s=sessions.get(player.connection.getConnection());return s!=null&&s.ready;
    }
    static Session session(ServerPlayer player){return sessions.get(player.connection.getConnection());}
    static Collection<Session> sessions(){return sessions.values();}
    static WorkPools pools(){return pools;}
    static MinecraftServer server(){return server;}
    static SSLContext identity(){return identity;}
    static UUID worldId(){return world;}
    public static void tick() {
        updateGenerationBudget(server.getAverageTickTimeNanos(),System.nanoTime());
        ServerPrewarm.tick();Frontier.tick();
        for(var s:List.copyOf(sessions.values())) {
            if(!s.connection.isConnected()){sessions.remove(s.connection);s.close();ServerTransfers.clear(s);continue;}
            if(!authorized(server,new net.minecraft.server.players.NameAndId(s.player.getGameProfile()))){
                s.close();s.connection.disconnect(Component.translatable("multiplayer.disconnect.not_whitelisted"));continue;
            }
            if(!s.ready&&System.nanoTime()>s.deadline){s.fail(new TimeoutException("authentication timeout"));continue;}
            s.inbound.nextTick();
            ServerTransfers.tick(s);
        }
        refreshResidency();
    }
    private static void updateGenerationBudget(long averageTickNanos,long now){
        if(governor==null)return;
        int previous=governor.limit();int limit=governor.sample(averageTickNanos,now);
        if(limit!=previous){C2meGeneration.concurrencyLimit(limit);com.mojang.logging.LogUtils.getLogger().info("ABTO generation admission limit {} -> {} (average MSPT={})",previous,limit,averageTickNanos/1_000_000.0);}
    }
    public static void stop(){
        governor=null;
        Frontier.restore();ServerPrewarm.stop();
        C2meGeneration.pristineObserver(null);
        OrderedGeneration.decoratedObserver(null);
        if(residency!=null){residency.close();residency=null;}
        // Mark sessions closed before cancellation invokes completion callbacks on this owner.
        sessions.values().forEach(s->{s.close();ServerTransfers.clear(s);});sessions.clear();StrictTransfers.cache.clear();
        if(generation!=null){generation.close();generationStopped=generation.terminated();generation=null;}
        // Shutdown is a lifecycle boundary: pump pending stages before vanilla removes tickets.
        if(server!=null)server.managedBlock(()->C2meGeneration.inFlight(server)==0);
        ServerTransfers.clear();Revisions.clear();if(pools!=null)pools.close();server=null;identity=null;issuer=null;
    }
    static final class Session implements AutoCloseable {
        final ServerPlayer player;final Connection connection;final TlsPipe tls;
        final OwnerMailbox<Frames.Message> inbound;
        final java.util.function.Consumer<Frames.Message> outbound;
        final long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
        final boolean strict;final Map<Long,StrictTransfers.Initial> initials=new LinkedHashMap<>();int updateCount,updateBytes;long priorityRefreshAt;
        int replenishedAt=Integer.MIN_VALUE;
        final Map<Long,StrictTransfers.Initial> offeredById=new HashMap<>();
        Protocol.Config config;boolean ready,localGeneration,generationEligible,modernClient,verifiedFull;volatile boolean closed;
        final AcceptanceBatch accepts=new AcceptanceBatch(this::sendBatch);
        final FlightWindow flight=new FlightWindow();
        final WorkCredits credits;
        final WorkCredits transfers=new WorkCredits(Protocol.MAX_CANDIDATE_WINDOW);
        Set<Long> cacheHints=Set.of();long demandSequence;String demandDimension="";final LinkedHashMap<Long,Integer> demand=new LinkedHashMap<>();
        final GenerationBudget budget=new GenerationBudget(AbtoConfig.options().candidateWaitMillis());
        final java.util.concurrent.atomic.AtomicBoolean closeOnce=new java.util.concurrent.atomic.AtomicBoolean();
        final Map<Long,ServerTransfers.Pending> pending=new HashMap<>();long nextRequest;
        final Map<Long,net.minecraft.server.level.ServerLevel> interests=new LinkedHashMap<>();
        Session(ServerPlayer player,Connection connection) {
            this(player,connection,identity);
        }
        Session(ServerPlayer player,Connection connection,SSLContext tlsIdentity) {
            this(player,connection,tlsIdentity,null);
        }
        Session(ServerPlayer player,Connection connection,SSLContext tlsIdentity,java.util.function.Consumer<Frames.Message> outbound) {
            this.player=player;this.connection=connection;this.strict=orderedWorld(player.level().getServer());
            // An optional urgent admission is additional to ordinary throughput, not
            // an idle reservation taken out of the user's configured normal window.
            int urgent=AbtoConfig.options().generationThreads()<Runtime.getRuntime().availableProcessors()?1:0;
            credits=new WorkCredits(strict?Math.min(Protocol.MAX_CANDIDATE_WINDOW,AbtoConfig.options().transferWindow()+urgent):4);
            inbound=new OwnerMailbox<>(256,128,player.level().getServer(),m->{if(!closed)message(m);},this::fail);
            tls=new TlsPipe(tlsIdentity,false,pools.io,bytes->AbtoNetwork.send(connection,bytes),inbound::submit,()->{},this::fail,!Boolean.getBoolean("abto.legacyFullChunks"));
            this.outbound=outbound;
        }
        void send(Frames.Message message){
            if(strict && server!=null && server.isSameThread() && accepts.append(message))return;
            if(outbound==null)tls.send(message);else outbound.accept(message);
        }
        void sendOffers(List<Frames.Message> batch){
            accepts.flush();
            sendBatch(batch);
        }
        private void sendBatch(List<Frames.Message> batch){
            if(outbound==null)tls.sendBatch(batch);else batch.forEach(outbound);
        }
        void opened(byte[] challenge) {
            if(closed)return;
            if(!authorized(server,new net.minecraft.server.players.NameAndId(player.getGameProfile()))){
                connection.disconnect(Component.translatable("multiplayer.disconnect.not_whitelisted"));close();return;
            }
            String descriptor=strict?com.abto.minecraft.AuthorityDescriptor.of(server):GenerationDescriptor.NATIVE;
            if(!strict)com.mojang.logging.LogUtils.getLogger().info("ABTO: using native chunk delivery for this connection");
            config=new Protocol.Config(UUID.randomUUID(),player.getUUID(),world,Proof.randomKey(),GenerationDescriptor.fingerprint(descriptor),descriptor);
            ServerPrewarm.playConfiguration(connection,config).whenComplete((bytes,error)->server.execute(()->{
                if(closed)return;
                if(error!=null){fail(error);return;}
                if(!authorized(server,new net.minecraft.server.players.NameAndId(player.getGameProfile()))){
                    Arrays.fill(bytes,(byte)0);close();connection.disconnect(Component.translatable("multiplayer.disconnect.not_whitelisted"));return;
                }
                try{deliverConfig(tls,ServiceProof.Phase.PLAY,challenge,bytes);}catch(Exception failure){fail(failure);}
            }));
        }
        void message(Frames.Message m)throws Exception {
            if(closed)return;
            if(config==null){opened(AuthorityIssuer.requireChallenge(m));return;}
            if(ready){
                if(m.type()==Frames.READY){
                    if(m.request()!=0||m.body().length!=0)throw new IllegalStateException("invalid generation readiness");
                    if(generationEligible&&!localGeneration){localGeneration=true;if(strict)StrictTransfers.tick(this);else ServerTransfers.seedInterests(this);}return;
                }
                if(strict)StrictTransfers.message(this,m);else ServerTransfers.message(this,m);return;
            }
            byte[] hello=m.body();
            if(m.type()!=Frames.HELLO||m.request()!=0||config==null||hello.length!=33||!MessageDigest.isEqual(Arrays.copyOf(hello,32),config.fingerprint()))
                throw new IllegalStateException("ABTO unexpected application state/registry mismatch");
            verifiedFull=strict&&hello[32]==Protocol.VERIFIED_FULL;
            if(hello[32]!=0&&hello[32]!=2&&hello[32]!=3&&!verifiedFull)
                throw new IllegalStateException("unsupported chunk capability");
            if(strict&&hello[32]!=3&&!verifiedFull)throw new IllegalStateException("strict generation capability required");
            modernClient=hello[32]==3||verifiedFull;generationEligible=(hello[32]==2||modernClient)&&!config.generator().equals(GenerationDescriptor.NATIVE);ready=true;
        }
        void fail(Throwable error) {
            com.mojang.logging.LogUtils.getLogger().error("ABTO server session failed",error);
            String category=error instanceof StrictTransfers.GenerationMismatch?"ABTO: verified full chunk recovery failed":"ABTO: authentication/protocol failed";
            close();connection.disconnect(Component.literal(category));
        }
        @Override public void close(){if(!closeOnce.compareAndSet(false,true))return;closed=true;ready=false;tls.close();inbound.close();if(config!=null)config.destroy();}
    }
}

package com.abto.server;

import com.abto.core.*;
import com.abto.minecraft.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/** Every initial transfer, including cache hits and recovery, requires proof before acceptance. */
public final class StrictTransfers {
    private static final boolean STAGE_ONLY_PRIORITY=Boolean.getBoolean("abto.diagnosticStageOnlySendPriority");
    static String priorityMode(){return STAGE_ONLY_PRIORITY?"stage-only-diagnostic":"native-ready-neighbors";}
    static final VerifiedCache cache=new VerifiedCache(4096,Math.clamp(Integer.getInteger("abto.cacheMiB",64),0,256)*1024L*1024L);
    static final int MAX_POSITIONS=4096, MAX_UPDATES=8192, MAX_UPDATE_BYTES=32*1024*1024;
    static final class Initial {
        final ServerLevel level;final long position,created=System.nanoTime();
        final ArrayList<NativeUpdates.Copy> updates=new ArrayList<>();
        long id,offeredAt;Proof.Context context,previousContext;byte[] target,proof,previousProof,pendingTag;boolean detailRequested;boolean captured,matched,preparing;
        boolean isolatedBaseline,rebuildBaseline,deferredBaseline,baselineUnavailable;
        boolean cacheProof,cacheTried,requestedFull,cacheBase;
        Snapshot baseline,authority;CompletableFuture<ServerRuntime.Baseline> generation;
        Initial(ServerLevel level,long position){this.level=level;this.position=position;}
    }
    static final class GenerationMismatch extends IllegalStateException {
        GenerationMismatch(String detail){super(detail);}
    }
    private StrictTransfers() {}
    static void interest(ServerRuntime.Session s,ChunkPos pos) {
        if(s.closed)return;
        var previous=s.initials.get(pos.pack());if(previous!=null&&previous.level!=s.player.level())remove(s,previous,true);
        if(s.initials.size()>=MAX_POSITIONS&&!s.initials.containsKey(pos.pack())){s.fail(new IllegalStateException("ABTO strict view limit"));return;}
        var p=s.initials.computeIfAbsent(pos.pack(),key->new Initial(s.player.level(),key));
        var chunk=p.level.getChunkSource().chunkMap.getChunkToSend(p.position);
        if(chunk!=null)capture(s,p,chunk);
    }
    static void seed(ServerRuntime.Session s){s.player.getChunkTrackingView().forEach(pos->interest(s,pos));}
    static void capture(ServerRuntime.Session s,Initial p,LevelChunk chunk) {
        if(p.id==0||p.captured||s.closed)return;
        if(chunk.getLevel()!=p.level||chunk.getPos().pack()!=p.position)throw new IllegalArgumentException("snapshot context");
        // Copy once, on the owner thread, before collecting subsequent native broadcasts.
        p.captured=true;
        try {
            var copy=ChunkSnapshots.capture(chunk,p.level.getLightEngine());
            CompletableFuture.supplyAsync(()->copy.canonical(p.level.registryAccess()),ServerRuntime.pools().codec).whenComplete((snapshot,error)->{
                var owner=ServerRuntime.server();if(owner==null)return;owner.execute(()->{
                    if(s.closed||s.initials.get(p.position)!=p)return;
                    if(error!=null){s.fail(error);return;}p.authority=snapshot;Measurements.journey(p.context,"server_authority_ready");compare(s,p);
                });
            });
        }catch(Exception error){s.fail(error);}
    }
    static void authorityReady(ServerRuntime.Session s,LevelChunk chunk) {
        var p=s.initials.get(chunk.getPos().pack());if(p!=null&&p.level==chunk.getLevel())capture(s,p,chunk);
    }
    static void compare(ServerRuntime.Session s,Initial p) {
        if(p.matched||p.preparing||p.authority==null)return;
        if(p.requestedFull){recover(s,p);return;}
        if(p.pendingTag!=null){
            if(p.detailRequested)return;
            if(p.context.revision()==0&&p.baseline==null&&!p.baselineUnavailable)return;
            byte[] expected=p.context.revision()==0?(p.baseline==null?null:p.baseline.digest()):p.target;
            if(expected==null||!Proof.verify(s.config.key(),p.context,expected,p.pendingTag)){
                p.detailRequested=true;
                s.send(new Frames.Message(Frames.PROOF_DETAIL,p.id,new byte[0]));
                return;
            }
            p.proof=expected;p.pendingTag=null;
        }
        if(p.proof==null)return;
        if(p.cacheProof){
            if(p.authority.hasDigest(p.proof)){
                p.target=p.authority.digest();p.matched=true;p.baseline=null;
                Measurements.journey(p.context,"server_matched");Measurements.pipeline("cache_hit",p.offeredAt);
                return;
            }
            cache.bindAuthority(s.config);
            var prior=cache.lookup(p.context,p.proof);
            if(prior==null){
                p.cacheProof=false;
                advance(s,p,0);
                s.send(new Frames.Message(Frames.REGENERATE,p.id,p.context.challenge()));
                Measurements.pipeline("cache_stale",p.offeredAt);
                if(p.deferredBaseline&&!s.verifiedFull){p.deferredBaseline=false;p.rebuildBaseline=true;}
                return;
            }
            p.baseline=prior;p.cacheBase=true;p.deferredBaseline=false;p.baselineUnavailable=false;
            Measurements.pipeline("cache_patch",p.offeredAt);
        }
        if(p.baselineUnavailable){recover(s,p);return;}
        if(p.context.revision()==0) {
            if(p.baseline==null)return;
            if(!p.baseline.hasDigest(p.proof)){
                if(p.isolatedBaseline){mismatch(s,p);return;}
                // A native proto may have crossed a save/reload or world lifecycle
                // boundary. It is only a fast candidate for the pristine baseline.
                // Reconstruct independently once; never accept the client's differing
                // hash or calculate corrections against an unconfirmed native baseline.
                p.baseline=null;p.rebuildBaseline=true;
                Measurements.pipeline("native_baseline_requires_isolation",p.offeredAt);return;
            }
            if(p.isolatedBaseline)Measurements.pipeline("independent_baseline_matched",p.offeredAt);
            if(!p.cacheBase)Measurements.pipeline("pristine_match",p.offeredAt);
            p.target=p.authority.digest();
            if(p.authority.sameContent(p.baseline)){p.matched=true;p.baseline=null;Measurements.journey(p.context,"server_matched");return;}
            p.preparing=true;
            var baseline=p.baseline;var authority=p.authority;
            CompletableFuture.supplyAsync(()->{
                try{return Correction.compress(baseline,com.abto.minecraft.AuthorityChanges.between(baseline,authority,p.level.registryAccess()));}
                catch(Exception e){throw new CompletionException(e);}
            },ServerRuntime.pools().codec).whenComplete((updates,error)->{
                var owner=ServerRuntime.server();if(owner==null)return;owner.execute(()->{
                    if(s.closed||s.initials.get(p.position)!=p)return;
                    p.preparing=false;p.baseline=null;
                    if(error!=null||updates.length>Snapshot.MAX_BYTES){recover(s,p);return;}
                    advance(s,p,1);
                    Measurements.journey(p.context,"server_updates_ready");
                    s.send(new Frames.Message(Frames.INITIAL_UPDATES,p.id,Correction.encode(p.context,updates)));
                    Measurements.pipeline("initial_native_updates",p.offeredAt);
                });
            });return;
        }
        if(p.target==null)return;
        if(!MessageDigest.isEqual(p.target,p.proof)){mismatch(s,p);return;}
        p.matched=true;Measurements.journey(p.context,"server_matched");Measurements.pipeline("strict_match",p.offeredAt);
    }
    private static void mismatch(ServerRuntime.Session s,Initial p) {
        Measurements.pipeline("strict_mismatch",p.offeredAt);
        if(p.context.revision()>=Recovery.REVISION){s.fail(new GenerationMismatch("ABTO full chunk did not verify"));return;}
        recover(s,p);
    }
    private static void advance(ServerRuntime.Session s,Initial p,int revision){
        p.previousContext=p.context;p.previousProof=p.proof;p.proof=null;p.cacheProof=false;
        p.context=Protocol.offer(s.config,p.id,p.context.dimension(),p.context.x(),p.context.z(),revision,Proof.randomKey());
    }
    private static void recover(ServerRuntime.Session s,Initial p){
        if(p.authority==null||p.context.revision()>=Recovery.REVISION||p.preparing||p.matched)
            throw new IllegalStateException("invalid recovery transition");
        p.preparing=true;p.requestedFull=false;p.cacheProof=false;p.rebuildBaseline=false;p.deferredBaseline=false;
        p.baseline=null;p.baselineUnavailable=false;
        var frozen=p.authority;p.target=frozen.digest();
        advance(s,p,Recovery.REVISION);
        var context=p.context;
        CompletableFuture.supplyAsync(()->Recovery.encode(context,frozen,s.tls.compactRecovery()),ServerRuntime.pools().codec).whenComplete((wire,error)->{
            var owner=ServerRuntime.server();if(owner==null)return;
            owner.execute(()->{
                if(s.closed||s.initials.get(p.position)!=p||p.context!=context)return;
                if(error!=null){s.fail(error);return;}
                p.preparing=false;
                s.send(new Frames.Message(Frames.RECOVER,p.id,wire));
                Measurements.pipeline("verified_full_sent",p.offeredAt);
            });
        });
    }
    static Comparator<Initial> priority(ServerRuntime.Session s){
        var playerPos=s.player.chunkPosition();
        return Comparator.<Initial>comparingInt(v->playerPos.getChessboardDistance((int)v.position,(int)(v.position>>32))<=3?0:1)
            .thenComparingInt(v->s.demand.getOrDefault(v.position,Integer.MAX_VALUE))
            .thenComparingInt(v->playerPos.getChessboardDistance((int)v.position,(int)(v.position>>32)))
            .thenComparingInt(v->playerPos.distanceSquared(v.position));
    }
    private static final boolean REFILL=!Boolean.getBoolean("abto.tickOnlyOffers");
    private static void refill(ServerRuntime.Session s){
        if(!REFILL||!s.ready||!s.localGeneration||s.closed||s.demand.isEmpty()
                ||s.credits.size()>AbtoConfig.options().transferWindow()/2||!s.transfers.available())return;
        int now=s.player.level().getServer().getTickCount();
        if(s.replenishedAt==now)return;
        // One extra admission pass per tick, with the same owner, ticket and work budgets.
        s.replenishedAt=now;
        tick(s);
    }
    static void message(ServerRuntime.Session s,Frames.Message m)throws Exception {
        if(m.type()==Frames.DEMAND){
            if(m.request()!=0)throw new IllegalStateException("demand request id");
            var demand=ChunkDemand.decode(s.config,m.body());
            if(demand.sequence()<=s.demandSequence)return;
            s.demandSequence=demand.sequence();s.demand.clear();s.demandDimension=demand.dimension();s.cacheHints=demand.cached();
            s.priorityRefreshAt=0;
            if(!s.demandDimension.equals(s.player.level().dimension().identifier().toString())){WorldgenPriorities.remove(s);return;}
            int order=0;for(long position:demand.positions()){
                var pos=new ChunkPos((int)position,(int)(position>>32));
                // No client-controlled generation coordinates or expanded view tickets.
                if(s.player.getChunkTrackingView().contains(pos))s.demand.put(position,order++);
            }
            return;
        }
        if(m.type()==Frames.RELEASE||m.type()==Frames.GENERATION_RELEASE||m.type()==Frames.CLIENT_EVENT) {
            if(m.request()<=0||m.request()>s.nextRequest)throw new IllegalStateException("unknown worker request");
            if(m.type()==Frames.RELEASE||m.type()==Frames.GENERATION_RELEASE){
                if(m.body().length!=0)throw new IllegalStateException("release payload");
                if(m.type()==Frames.RELEASE&&s.offeredById.containsKey(m.request()))
                    throw new IllegalStateException("transfer release before acceptance/cancellation");
                var started=s.credits.release(m.request());if(started!=null)Measurements.pipeline("worker_reservation_released",started);
                if(m.type()==Frames.RELEASE)s.transfers.release(m.request());
                if(started!=null)refill(s);
            }
            else {var event=ClientWork.decode(m.body());
                var offered=s.offeredById.get(m.request());
                boolean active=offered!=null&&offered.level==s.player.level();
                if(active&&(event==ClientWork.FAILED||event==ClientWork.REJECTED_BUSY||event==ClientWork.REJECTED_CONTEXT))throw new IllegalStateException("strict candidate "+event);}
            return;
        }
        if(m.type()!=Frames.PROOF&&m.type()!=Frames.EXPECTED_PROOF&&m.type()!=Frames.CACHE_PROOF&&m.type()!=Frames.REQUEST_FULL&&m.type()!=Frames.DECLINE)throw new IllegalStateException("strict initial protocol forbids terrain/manifest/delta");
        if(m.request()<=0)throw new IllegalStateException("invalid initial request");
        var p=s.offeredById.get(m.request());
        if(p==null){if(m.request()>0&&m.request()<=s.nextRequest)return;throw new IllegalStateException("unknown initial request");}
        if(p.level!=s.player.level()||!s.player.getChunkTrackingView().contains(new ChunkPos((int)p.position,(int)(p.position>>32)))){remove(s,p,true);return;}
        if(m.type()==Frames.DECLINE)throw new IllegalStateException("strict candidate declined");
        if(m.type()==Frames.EXPECTED_PROOF){
            byte[] tag=m.body();
            if(tag.length!=32||p.requestedFull||p.preparing||p.matched||p.proof!=null||p.context.revision()>Recovery.REVISION)
                throw new IllegalStateException("unexpected compact proof");
            if(p.pendingTag!=null){
                if(MessageDigest.isEqual(p.pendingTag,tag))return;
                throw new IllegalStateException("conflicting compact proof");
            }
            if(p.deferredBaseline&&s.verifiedFull&&p.context.revision()==0)throw new IllegalStateException("expected full request or cache proof");
            if(p.deferredBaseline){p.deferredBaseline=false;p.rebuildBaseline=true;}
            p.pendingTag=tag;Measurements.journey(p.context,"server_proof_received");compare(s,p);return;
        }
        if(m.type()==Frames.REQUEST_FULL){
            if(m.body().length!=0||p.matched||p.preparing||p.proof!=null||p.pendingTag!=null||p.requestedFull||p.context.revision()>=Recovery.REVISION)
                throw new IllegalStateException("invalid full chunk request");
            p.requestedFull=true;p.rebuildBaseline=false;compare(s,p);return;
        }
        var proof=Protocol.Attestation.decode(m.body());
        if(!Proof.verify(s.config.key(),p.context,proof.digest(),proof.mac())) {
            if(p.previousContext!=null&&p.previousProof!=null&&MessageDigest.isEqual(p.previousProof,proof.digest())&&Proof.verify(s.config.key(),p.previousContext,proof.digest(),proof.mac()))return;
            throw new IllegalStateException("strict chunk HMAC mismatch");
        }
        boolean cache=m.type()==Frames.CACHE_PROOF;
        if(p.pendingTag!=null){
            if(cache||!p.detailRequested||!MessageDigest.isEqual(p.pendingTag,proof.mac()))
                throw new IllegalStateException("proof detail does not match pending tag");
            p.pendingTag=null;p.detailRequested=false;
        }
        if(p.proof!=null){
            if(p.cacheProof==cache&&MessageDigest.isEqual(p.proof,proof.digest()))return;
            throw new IllegalStateException("conflicting proof");
        }
        if(p.requestedFull||p.preparing||p.matched||cache&&(p.cacheTried||p.context.revision()!=0))throw new IllegalStateException("unexpected proof");
        if(cache){p.cacheTried=true;p.cacheProof=true;}
        else if(p.deferredBaseline){
            if(s.verifiedFull)throw new IllegalStateException("expected full request or cache proof");
            p.deferredBaseline=false;p.rebuildBaseline=true;
        }
        p.proof=proof.digest();Measurements.journey(p.context,"server_proof_received");compare(s,p);
    }
    // Bound speculative offers when the authority lags. Dual generation still
    // gets up to one ordinary window of headroom to overlap server work.
    private static final class Readiness {
        private int remaining;
        Readiness(int pending,int limit){remaining=limit-pending;}
        boolean admit(Initial item){
            if(item.level.getChunkSource().chunkMap.getChunkToSend(item.position)!=null)return true;
            if(remaining<=0)return false;
            remaining--;
            return true;
        }
    }
    static void tick(ServerRuntime.Session s) {
        for(var p:List.copyOf(s.initials.values())) {
            if(p.level!=s.player.level()||!s.player.getChunkTrackingView().contains(new ChunkPos((int)p.position,(int)(p.position>>32)))){remove(s,p,true);continue;}
            if(p.id!=0&&System.nanoTime()-p.offeredAt>TimeUnit.SECONDS.toNanos(120)){s.fail(new TimeoutException("strict generation timed out"));return;}
        }
        if(s.closed||!s.ready||!s.localGeneration)return;
        int waiting=0,offered=0,baselines=0,authorities=0,proofs=0,preparing=0,matched=0;
        for(var p:s.initials.values())if(p.id==0)waiting++;else{
            offered++;if(p.generation!=null||p.rebuildBaseline)baselines++;
            if(!p.captured||p.context.revision()==0&&p.authority==null&&!p.matched)authorities++;
            if(p.proof==null)proofs++;if(p.preparing)preparing++;if(p.matched)matched++;
        }
        Measurements.strictQueue(waiting,s.credits.size(),offered,baselines,authorities,proofs,preparing,matched);
        var playerPos=s.player.chunkPosition();
        if(!s.demandDimension.equals(s.player.level().dimension().identifier().toString()))s.demand.clear();
        long now=System.nanoTime();
        boolean flying=s.flight.observe(playerPos.x(),playerPos.z(),now)
            && s.player.level().getChunkSource().getGenerator() instanceof ReliefGenerator;
        if(now>=s.priorityRefreshAt){
            s.priorityRefreshAt=now+TimeUnit.MILLISECONDS.toNanos(200);
            var demanded=s.demand.keySet().stream().filter(position->s.initials.containsKey(position)
                &&s.player.getChunkTrackingView().contains(new ChunkPos((int)(long)position,(int)(position>>32)))).toList();
            if(STAGE_ONLY_PRIORITY)WorldgenPriorities.update(s,s.player.level(),demanded,playerPos.x(),playerPos.z(),true);
            else WorldgenPriorities.updateReadyToSend(s,s.player.level(),demanded,playerPos.x(),playerPos.z());
        }
        // The server decides urgency from the authoritative position, never a client flag.
        var priority=priority(s);
        for(var p:s.offeredById.values().stream().filter(v->v.rebuildBaseline&&v.generation==null).sorted(priority).toList()){
            var work=ServerRuntime.tryIndependentBaseline(p.level.dimension().identifier().toString(),(int)p.position,(int)(p.position>>32));
            if(work==null)break;
            p.rebuildBaseline=false;awaitBaseline(s,p,work);
        }
        if(waiting==0||s.demand.isEmpty()||!s.credits.available()||!s.transfers.available())return;
        var batch=new ArrayList<Frames.Message>();
        int capacity=Math.min(s.credits.remaining(),s.transfers.remaining());
        // Do not fill the last transfer slots with work that is already
        // falling behind the player. Preserve the standard generation budget.
        int radius=flying && s.player.getChunkTrackingView() instanceof ChunkTrackingView.Positioned view
            ? view.viewDistance() : 0;
        int ordinary=AbtoConfig.options().transferWindow()-s.credits.size();
        if(flying)ordinary=Math.min(ordinary,40-s.transfers.size());
        int limit=s.verifiedFull?4:Math.clamp(AbtoConfig.options().transferWindow(),4,16);
        var readiness=s.tls.compactRecovery()&&(s.verifiedFull||flying)?new Readiness(authorities,limit):null;
        var ready=ChunkDemand.admission(s.demand.sequencedKeySet(),s.initials,
            v->v.id==0 && (!flying || !s.flight.receding((int)v.position,(int)(v.position>>32),radius,now-v.created))
                && (readiness==null||readiness.admit(v)),
            v->playerPos.getChessboardDistance((int)v.position,(int)(v.position>>32))<=3,
            capacity,ordinary);
        for(var p:ready) {
            if(!s.credits.available()||!s.transfers.available())break;
            boolean urgent=playerPos.getChessboardDistance((int)p.position,(int)(p.position>>32))<=3;
            // Extra urgency capacity (if available) is never spent on background work.
            // No worker is pinned, no running task is preempted, and spatial locks remain.
            if(!urgent&&s.credits.size()>=AbtoConfig.options().transferWindow())break;
            p.deferredBaseline=s.verifiedFull||s.cacheHints.contains(p.position);
            if(!p.deferredBaseline){
                p.generation=ServerRuntime.tryBaseline(p.level.dimension().identifier().toString(),(int)p.position,(int)(p.position>>32));
                if(p.generation==null)break;
            }
            p.id=++s.nextRequest;p.offeredAt=System.nanoTime();
            p.context=Protocol.offer(s.config,p.id,p.level.dimension().identifier().toString(),(int)p.position,(int)(p.position>>32),0,Proof.randomKey());
            Measurements.journey(p.context,"server_offered");
            s.offeredById.put(p.id,p);
            s.credits.reserve(p.id,p.offeredAt);
            s.transfers.reserve(p.id,p.offeredAt);
            if(!p.deferredBaseline)awaitBaseline(s,p,p.generation);
            var chunk=p.level.getChunkSource().chunkMap.getChunkToSend(p.position);if(chunk!=null)capture(s,p,chunk);
            batch.add(new Frames.Message(Frames.OFFER,p.id,Protocol.encodeOffer(p.context)));
            Measurements.pipeline("interest_to_offer",p.created);
            Measurements.pipeline("strict_offered",p.offeredAt);
            if(urgent)Measurements.pipeline("urgent_offered",p.offeredAt);
        }
        if(!s.closed&&!batch.isEmpty())s.sendOffers(batch);
    }
    private static void awaitBaseline(ServerRuntime.Session s,Initial p,CompletableFuture<ServerRuntime.Baseline> work){
        p.generation=work;
        work.whenComplete((baseline,error)->{
            var owner=ServerRuntime.server();if(owner==null)return;owner.execute(()->{
                if(s.closed||s.initials.get(p.position)!=p)return;p.generation=null;
                if(p.matched||p.requestedFull||p.cacheBase||p.context.revision()!=0)return;
                if(error!=null){p.baselineUnavailable=true;compare(s,p);return;}
                p.baseline=baseline.snapshot();p.isolatedBaseline=baseline.isolated();Measurements.journey(p.context,"server_baseline_ready");compare(s,p);
            });
        });
    }
    public static boolean enabled(ServerPlayer player) {
        var session=ServerRuntime.session(player);return session!=null&&session.strict;
    }
    public static List<LevelChunk> select(ServerPlayer player,ChunkMap map,it.unimi.dsi.fastutil.longs.LongSet pending,ChunkPos origin,int limit){
        var session=ServerRuntime.session(player);
        if(session==null||!session.strict||session.closed||limit<=0)return List.of();
        var ready=new ArrayList<LevelChunk>();
        for(var item:session.offeredById.values()){
            if(!item.matched||!pending.contains(item.position)||item.level!=player.level())continue;
            var chunk=map.getChunkToSend(item.position);
            if(chunk!=null&&chunk.getLevel()==item.level)ready.add(chunk);
        }
        ready.sort(Comparator.<LevelChunk>comparingInt(chunk->origin.getChessboardDistance(chunk.getPos().x(),chunk.getPos().z()))
            .thenComparingInt(chunk->origin.distanceSquared(chunk.getPos())));
        if(ready.size()>limit)ready.subList(limit,ready.size()).clear();
        if(ready.size()>1)session.accepts.begin();
        for(var chunk:ready)pending.remove(chunk.getPos().pack());
        return ready;
    }
    public static boolean ready(ServerPlayer player,LevelChunk chunk) {
        var s=ServerRuntime.session(player);if(s==null||!s.strict)return true;
        var p=s.initials.get(chunk.getPos().pack());return p!=null&&p.level==chunk.getLevel()&&p.matched&&!s.closed;
    }
    public static void finishBatch(ServerPlayer player) {
        var session=ServerRuntime.session(player);
        if(session!=null&&session.strict)session.accepts.finish();
    }
    static void send(ServerRuntime.Session s,LevelChunk chunk) {
        var p=s.initials.get(chunk.getPos().pack());
        if(p==null||!p.matched||p.level!=chunk.getLevel()){s.fail(new IllegalStateException("strict initial send before verification"));return;}
        // TLS writes and vanilla updates use the same ordered connection. The client also queues
        // native updates until decrypted ACCEPT is processed on the native packet thread.
        if(p.authority!=null){cache.bindAuthority(s.config);cache.remember(p.context,p.authority);}
        Measurements.journey(p.context,"server_accept_sent");s.send(new Frames.Message(Frames.ACCEPT,p.id,p.target));
        if(!p.updates.isEmpty())s.accepts.flush();
        for(var update:p.updates)s.connection.send(update.packet());
        Measurements.transfer("strict_match",p.offeredAt);remove(s,p,false);
    }
    static void remove(ServerRuntime.Session s,Initial p,boolean cancel) {
        if(cancel)s.priorityRefreshAt=0;
        if(p.id!=0)s.offeredById.remove(p.id,p);
        s.initials.remove(p.position,p);if(p.generation!=null)p.generation.cancel(false);p.baseline=null;p.authority=null;s.updateCount-=p.updates.size();for(var update:p.updates)s.updateBytes-=update.bytes();p.updates.clear();
        if(cancel&&p.id!=0&&!s.closed)s.send(new Frames.Message(Frames.CANCEL,p.id,new byte[0]));
    }
    /** Include initial-wait recipients so native ChunkHolder does not discard their live changes. */
    public static List<ServerPlayer> recipients(ServerLevel level,ChunkPos pos,List<ServerPlayer> nativePlayers) {
        var result=new ArrayList<>(nativePlayers);
        for(var s:ServerRuntime.sessions()) {
            var p=s.initials.get(pos.pack());
            if(s.strict&&!s.closed&&p!=null&&p.level==level&&p.captured&&!result.contains(s.player))result.add(s.player);
        }
        return result;
    }
    public static boolean defer(ServerPlayer player,Packet<?> packet) {
        var s=ServerRuntime.session(player);
        // A native packet (including the end of a batch or a mod watch event)
        // must never overtake an acceptance on this connection.
        if(s!=null&&s.strict&&player.level().getServer().isSameThread())s.accepts.flush();
        if(s!=null&&s.strict&&packet instanceof net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket){s.fail(new IllegalStateException("ABTO strict terrain packet forbidden"));return true;}
        if(s!=null&&s.strict&&packet instanceof net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket biomes&&biomes.chunkBiomeData().size()>1) {
            // A native biome packet may span both installed and initial-wait chunks.
            for(var data:biomes.chunkBiomeData()) {
                var single=new net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket(List.of(data));
                if(!defer(player,single))s.connection.send(single);
            }
            return true;
        }
        var position=NativeUpdates.position(packet);
        var p=s==null||position==null?null:s.initials.get(position);
        if(s==null||!s.strict||p==null||p.level!=player.level())return false;
        if(s.closed||!p.captured)return true;
        try {
            var copy=NativeUpdates.copy(packet,p.level.registryAccess());
            if(s.updateCount>=MAX_UPDATES||s.updateBytes+copy.bytes()>MAX_UPDATE_BYTES)throw new IllegalStateException("strict initial update queue limit");
            p.updates.add(copy);s.updateCount++;s.updateBytes+=copy.bytes();
        }catch(Exception error){s.fail(error);}return true;
    }
    static void clear(ServerRuntime.Session s){WorldgenPriorities.remove(s);for(var p:List.copyOf(s.initials.values()))remove(s,p,false);s.initials.clear();s.offeredById.clear();s.updateBytes=0;s.updateCount=0;s.credits.clear();s.transfers.clear();s.demand.clear();}
}

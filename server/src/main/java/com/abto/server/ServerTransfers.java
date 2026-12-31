package com.abto.server;

import com.abto.core.*;
import com.abto.minecraft.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/** Only substitutes the initial terrain packet. All subsequent native tracking stays untouched. */
public final class ServerTransfers {
    private record CaptureKey(ServerLevel level,long position,long revision){}
    private static InFlight<CaptureKey,Snapshot> captures=new InFlight<>(32);
    private ServerTransfers() {}
    static final class Pending {
        final Revisions.Watch watch;
        final long id,position,deadline,started=System.nanoTime(),holdUntil=started+TimeUnit.SECONDS.toNanos(5);long epoch,correctionDeadline;final ServerLevel level;Proof.Context context,previousContext;
        Snapshot target;boolean offered,full,matched,refreshed,refreshing,awaitingBaseline,capturing,previewAuthorized;byte[] baseDigest,candidateDigest;int captureAttempts;
        long workDeadline(){return matched?holdUntil:refreshed||awaitingBaseline?correctionDeadline:candidateDigest!=null?holdUntil:deadline;}
        Pending(long id,LevelChunk chunk,ServerRuntime.Session s) {this(id,s.player.level(),chunk.getPos(),s);}
        Pending(long id,ServerLevel level,ChunkPos pos,ServerRuntime.Session s) {
            this.id=id;this.position=pos.pack();this.level=level;watch=Revisions.watch(level,position);epoch=watch.version();
            deadline=s.budget.deadline(started);
            context=Protocol.offer(s.config,id,level.dimension().identifier().toString(),pos.x(),pos.z(),epoch,Proof.randomKey());
        }
    }
    public static void interest(ServerPlayer player,ChunkPos position) {
        var s=ServerRuntime.session(player);if(s!=null&&s.strict){StrictTransfers.interest(s,position);return;}if(s!=null&&s.interests.size()<512)s.interests.put(position.pack(),player.level());
    }
    public static void trackingUpdated(ServerPlayer player) {
        var s=ServerRuntime.session(player);if(s!=null){if(s.strict)StrictTransfers.tick(s);else pumpInterests(s);}
    }
    static void seedInterests(ServerRuntime.Session s) {
        s.player.getChunkTrackingView().forEach(pos->{if(s.interests.size()<512)s.interests.put(pos.pack(),s.player.level());});
        pumpInterests(s);
    }
    static void pumpInterests(ServerRuntime.Session s) {
        s.interests.entrySet().removeIf(e->e.getValue()!=s.player.level()||!s.player.getChunkTrackingView().contains((int)(long)e.getKey(),(int)(e.getKey()>>32)));
        if(s.closed||!s.ready||!s.localGeneration||!s.budget.mayOffer(System.nanoTime())||s.pending.size()>=4||(s.modernClient&&!s.credits.available()))return;
        var playerPos=s.player.chunkPosition();
        var candidates=s.interests.keySet().stream().sorted(Comparator.comparingInt(playerPos::distanceSquared)).toList();
        ChunkPos anchor=null;
        for(long packed:candidates) {
            if(s.pending.size()>=4||(s.modernClient&&!s.credits.available()))break;
            // Completed chunks are sent natively. This queue contains positions, never stored terrain.
            if(s.player.level().getChunkSource().chunkMap.getChunkToSend(packed)!=null){s.interests.remove(packed);continue;}
            if(s.pending.values().stream().anyMatch(p->p.level==s.player.level()&&p.position==packed)){s.interests.remove(packed);continue;}
            int x=(int)packed,z=(int)(packed>>32);
            if(anchor!=null&&(Math.abs((long)x-anchor.x())>2||Math.abs((long)z-anchor.z())>2))continue;
            var pos=new ChunkPos(x,z);if(anchor==null)anchor=pos;
            s.interests.remove(packed);begin(s,s.player.level(),pos);
        }
    }
    static Pending begin(ServerRuntime.Session s,ServerLevel level,ChunkPos pos) {
        if(s.closed||!s.ready||!s.localGeneration||level!=s.player.level()||!s.player.getChunkTrackingView().contains(pos)||s.pending.size()>=4||(s.modernClient&&!s.credits.available()))return null;
        if(s.pending.values().stream().anyMatch(p->p.level==level&&p.position==pos.pack()))return null;
        var p=new Pending(++s.nextRequest,level,pos,s);s.pending.put(p.id,p);p.offered=true;
        if(s.modernClient)s.credits.reserve(p.id,p.started);
        s.send(new Frames.Message(Frames.OFFER,p.id,Protocol.encodeOffer(p.context)));
        Measurements.pipeline("offered_before_ready",p.started);return p;
    }
    /** Successful missing-storage reads only. Errors and existing chunks never permit preview. */
    public static void storageRead(ServerLevel level,ChunkPos pos,Optional<net.minecraft.nbt.CompoundTag> tag) {
        if(level.getServer()!=ServerRuntime.server())return;
        for(var s:ServerRuntime.sessions())storageRead(s,level,pos,tag);
    }
    static void storageRead(ServerRuntime.Session s,ServerLevel level,ChunkPos pos,Optional<net.minecraft.nbt.CompoundTag> tag) {
        if(tag.isPresent()||s.closed||!s.ready||!s.modernClient||s.player.level()!=level||!s.player.getChunkTrackingView().contains(pos))return;
        for(var p:s.pending.values())
            if(!p.full&&!p.previewAuthorized&&p.level==level&&p.position==pos.pack()) {
                p.previewAuthorized=true;
                s.send(new Frames.Message(Frames.PREVIEW,p.id,new byte[0]));
                Measurements.pipeline("preview_authorized_fresh",p.started);
            }
    }
    public static void authorityReady(LevelChunk chunk) {
        if(!(chunk.getLevel() instanceof ServerLevel level)||level.getServer()!=ServerRuntime.server())return;
        for(var s:ServerRuntime.sessions())if(s.strict)StrictTransfers.authorityReady(s,chunk);
        for(var s:ServerRuntime.sessions())for(var p:s.pending.values())
            if(p.level==level&&p.position==chunk.getPos().pack()&&!p.full&&p.target==null&&!p.capturing)prepare(s,p,chunk);
    }
    private record Correction(Snapshot target,Compression.Choice choice){}
    private static void refresh(ServerRuntime.Session s,Pending p,LevelChunk chunk) {
        // The first proof established this exact baseline in the same live task. Never regenerate one.
        Snapshot baseline=p.target;p.matched=false;p.offered=false;p.refreshed=true;p.refreshing=true;
        p.epoch=p.watch.version();p.candidateDigest=null;p.correctionDeadline=Math.min(p.holdUntil,s.budget.deadline(System.nanoTime()));
        p.previousContext=p.context;
        p.context=Protocol.offer(s.config,p.id,p.context.dimension(),p.context.x(),p.context.z(),Math.max(p.epoch,p.context.revision()+1),Proof.randomKey());
        try {
            var capture=ChunkSnapshots.capture(chunk,p.level.getLightEngine());
            var full=new net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket(chunk,p.level.getLightEngine(),null,null);
            int threshold=ServerRuntime.server().getCompressionThreshold();
            CompletableFuture.supplyAsync(()->{
                var target=capture.canonical(p.level.registryAccess());
                return new Correction(target,Compression.chooseForVanilla(baseline,target,ChunkSnapshots.wire(full,p.level.registryAccess()),threshold,Protocol.encodeOffer(p.context).length+8));
            },ServerRuntime.pools().codec).whenComplete((correction,error)->{
                var owner=ServerRuntime.server();if(owner==null)return;owner.execute(()->{
                    if(s.closed||p.full||s.pending.get(p.id)!=p)return;p.refreshing=false;
                    if(error!=null||p.epoch!=p.watch.version()||correction.choice.kind()!=Compression.Kind.DELTA||s.budget.expired(System.nanoTime(),p.workDeadline())){p.full=true;return;}
                    p.target=correction.target;p.offered=true;
                    s.send(new Frames.Message(Frames.DELTA,p.id,Binary.write(out->{Binary.bytes(out,Protocol.encodeOffer(p.context));Binary.bytes(out,correction.choice.compressed());})));
                });
            });
        }catch(Exception e){p.full=true;}
    }
    static void prepare(ServerRuntime.Session s,Pending p,LevelChunk chunk) {
        if(p.capturing||p.full||p.target!=null)return;
        if(chunk.getPos().pack()!=p.position||chunk.getLevel()!=p.level){p.full=true;return;}
        p.capturing=true;p.captureAttempts++;p.epoch=p.watch.version();
        Measurements.pipeline("authority_ready",p.started);
        try {
            var key=new CaptureKey(p.level,p.position,p.epoch);
            captures.submit(key,()->{
                var capture=ChunkSnapshots.capture(chunk,p.level.getLightEngine());
                return CompletableFuture.supplyAsync(()->capture.canonical(p.level.registryAccess()),ServerRuntime.pools().codec);
            }).whenComplete((snapshot,error)->{
                var owner=ServerRuntime.server();if(owner==null)return;
                owner.execute(()->{
                    if(s.closed||p.full||s.pending.get(p.id)!=p)return;
                    p.capturing=false;
                    if(error!=null||s.budget.expired(System.nanoTime(),p.holdUntil)){p.full=true;return;}
                    if(p.epoch!=p.watch.version()){if(p.captureAttempts>=2)p.full=true;return;}
                    p.target=snapshot;evaluateCandidate(s,p);
                });
            });
        }catch(Exception error){p.full=true;}
    }
    static void message(ServerRuntime.Session s,Frames.Message message)throws Exception {
        if(message.type()==Frames.RELEASE||message.type()==Frames.CLIENT_EVENT) {
            if(!s.modernClient||message.request()<=0||message.request()>s.nextRequest)throw new IllegalStateException("unnegotiated worker report");
            if(message.type()==Frames.RELEASE) {
                if(message.body().length!=0)throw new IllegalStateException("release payload");
                var started=s.credits.release(message.request());if(started!=null)Measurements.pipeline("worker_released",started);
            }else {
                var event=ClientWork.decode(message.body());var started=s.credits.started(message.request());
                if(started!=null){Measurements.pipeline("client_"+event.name().toLowerCase(Locale.ROOT),started);if(event==ClientWork.FAILED||event==ClientWork.REJECTED_BUSY)s.budget.slow(System.nanoTime());}
            }
            return;
        }
        var p=s.pending.get(message.request());
        // Late responses to cancelled/timed-out offers are harmless and cannot load coordinates.
        if(p==null){if(message.request()>0&&message.request()<=s.nextRequest)return;throw new IllegalStateException("unknown request");}
        if(p.full)return;
        if(s.budget.expired(System.nanoTime(),p.workDeadline())){p.full=true;return;}
        if(p.refreshing)return;
        if(message.type()==Frames.BASELINE) {
            if(!p.awaitingBaseline)return;
            var body=message.body();if(body.length<68||body.length>Baseline.MAX_BYTES+32)throw new IllegalStateException("baseline size");
            byte[] encoded=Arrays.copyOf(body,body.length-32),mac=Arrays.copyOfRange(body,body.length-32,body.length);
            if(!Proof.verify(s.config.key(),p.context,Baseline.commitment(encoded),mac))throw new IllegalStateException("baseline MAC mismatch");
            var baseline=Baseline.decode(encoded);
            if(!java.security.MessageDigest.isEqual(baseline.digest(),p.baseDigest))throw new IllegalStateException("baseline commitment mismatch");
            correctFromManifest(s,p,baseline,body.length);p.awaitingBaseline=false;return;
        }
        if(message.type()==Frames.DECLINE){if(message.body().length!=0)throw new IllegalStateException("invalid decline");Measurements.pipeline("client_declined",p.started);if(!s.modernClient)s.budget.slow(System.nanoTime());p.full=true;return;}
        if(message.type()!=Frames.PROOF||!p.offered)throw new IllegalStateException("unexpected chunk proof");
        var proof=Protocol.Attestation.decode(message.body());
        if(!Proof.verify(s.config.key(),p.context,proof.digest(),proof.mac())) {
            if(p.previousContext!=null&&Proof.verify(s.config.key(),p.previousContext,proof.digest(),proof.mac()))return;
            throw new IllegalStateException("chunk MAC mismatch");
        }
        if(p.matched||p.awaitingBaseline)return;
        if(p.candidateDigest!=null&&!java.security.MessageDigest.isEqual(p.candidateDigest,proof.digest())){p.full=true;return;}
        p.candidateDigest=proof.digest();
        Measurements.pipeline(p.target==null?"proof_before_authority":"proof_after_authority",p.started);
        evaluateCandidate(s,p);
    }
    private static void evaluateCandidate(ServerRuntime.Session s,Pending p) {
        if(p.target==null||p.candidateDigest==null||p.full||p.awaitingBaseline)return;
        p.matched=p.target.hasDigest(p.candidateDigest);
        Measurements.pipeline(p.matched?"proof_match":"proof_mismatch",p.started);
        if(!p.matched) {
            if(p.refreshed){p.full=true;return;}
            p.awaitingBaseline=true;p.baseDigest=p.candidateDigest;p.correctionDeadline=Math.min(p.holdUntil,s.budget.deadline(System.nanoTime()));
            s.send(new Frames.Message(Frames.BASELINE_REQUEST,p.id,p.baseDigest));
        }
    }

    private static void correctFromManifest(ServerRuntime.Session s,Pending p,Baseline baseline,int uploadBytes) {
        try {
            if(p.epoch!=p.watch.version()||s.budget.expired(System.nanoTime(),p.workDeadline())){p.full=true;return;}
            var chunk=p.level.getChunkSource().chunkMap.getChunkToSend(p.position);
            if(chunk==null){p.full=true;return;}
            var full=new net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket(chunk,p.level.getLightEngine(),null,null);
            var target=p.target;p.previousContext=p.context;p.candidateDigest=null;
            p.context=Protocol.offer(s.config,p.id,p.context.dimension(),p.context.x(),p.context.z(),p.context.revision()+1,Proof.randomKey());
            p.refreshed=true;p.refreshing=true;p.offered=false;
            int threshold=ServerRuntime.server().getCompressionThreshold(),envelope=uploadBytes+Protocol.encodeOffer(p.context).length+128;
            CompletableFuture.supplyAsync(()->Compression.choosePatchForVanilla(Delta.fromBaseline(baseline,target),ChunkSnapshots.wire(full,p.level.registryAccess()),threshold,envelope),ServerRuntime.pools().codec)
                .whenComplete((choice,error)->{
                    var owner=ServerRuntime.server();if(owner==null)return;owner.execute(()->{
                        if(s.closed||p.full||s.pending.get(p.id)!=p)return;p.refreshing=false;
                        if(error!=null||choice.kind()!=Compression.Kind.DELTA||p.epoch!=p.watch.version()||s.budget.expired(System.nanoTime(),p.workDeadline())){p.full=true;return;}
                        p.offered=true;s.send(new Frames.Message(Frames.DELTA,p.id,Binary.write(out->{Binary.bytes(out,Protocol.encodeOffer(p.context));Binary.bytes(out,choice.compressed());})));
                    });
                });
        }catch(Exception error){p.full=true;}
    }
    public static void sendVerified(ServerGamePacketListenerImpl connection,LevelChunk chunk) {
        var s=ServerRuntime.session(connection.player);
        if(s==null||!s.strict)throw new IllegalStateException("missing strict session");
        StrictTransfers.send(s,chunk);
    }
    public static void send(ServerGamePacketListenerImpl connection,ServerLevel level,LevelChunk chunk,Packet<?> vanilla) {
        var s=ServerRuntime.session(connection.player);
        if(s!=null&&s.strict){StrictTransfers.send(s,chunk);return;}
        if(s!=null)s.interests.remove(chunk.getPos().pack());
        var p=s==null?null:s.pending.values().stream().filter(v->v.level==level&&v.position==chunk.getPos().pack()).findFirst().orElse(null);
        if(p!=null) {
            s.pending.remove(p.id);
            try {
            if(!p.matched)Measurements.pipeline(p.candidateDigest==null?"native_won_before_proof":"native_won_before_verification",p.started);
            if(p.matched&&!p.full&&p.epoch==p.watch.version()&&!s.budget.expired(System.nanoTime(),p.holdUntil)
                &&s.tls.sendImmediate(new Frames.Message(Frames.ACCEPT,p.id,p.target.digest()))) {
                Measurements.transfer(p.refreshed?"delta":"match",p.started);return;
            }
            Measurements.transfer("full_fallback",p.started);
            var cancel=new Frames.Message(Frames.CANCEL,p.id,new byte[0]);
            if(!s.tls.sendImmediate(cancel))s.send(cancel);
            }finally{p.watch.close();}
        }
        if(p==null)Measurements.transfer("native_full",System.nanoTime());
        connection.send(vanilla);
    }
    public static void drop(ServerPlayer player,ChunkPos position) {
        var s=ServerRuntime.session(player);if(s==null)return;if(s.strict){var p=s.initials.get(position.pack());if(p!=null)StrictTransfers.remove(s,p,true);return;}s.interests.remove(position.pack());
        var obsolete=s.pending.values().stream().filter(p->p.position==position.pack()).toList();
        for(var p:obsolete){Measurements.pipeline("cancel_unloaded",p.started);s.pending.remove(p.id);p.watch.close();s.send(new Frames.Message(Frames.CANCEL,p.id,new byte[0]));}
    }
    static void tick(ServerRuntime.Session s) {
        if(s.closed){clear(s);return;}
        if(s.strict){StrictTransfers.tick(s);return;}
        for(var p:List.copyOf(s.pending.values())) {
            if(p.level!=s.player.level()){Measurements.pipeline("cancel_dimension",p.started);s.pending.remove(p.id);p.watch.close();s.send(new Frames.Message(Frames.CANCEL,p.id,new byte[0]));}
            else if(p.full||s.budget.expired(System.nanoTime(),p.workDeadline())){
                if(!p.full){s.budget.slow(System.nanoTime());Measurements.transfer("speculation_expired",p.started);}
                s.pending.remove(p.id);p.watch.close();p.target=null;s.send(new Frames.Message(Frames.CANCEL,p.id,new byte[0]));
            }else if(p.target==null&&!p.capturing){
                var chunk=p.level.getChunkSource().chunkMap.getChunkToSend(p.position);if(chunk!=null)prepare(s,p,chunk);
            }else if(p.matched&&p.epoch!=p.watch.version()&&!p.refreshed){
                var chunk=p.level.getChunkSource().chunkMap.getChunkToSend(p.position);if(chunk==null)p.full=true;else refresh(s,p,chunk);
            }
        }
        pumpInterests(s);
    }
    static void clear(ServerRuntime.Session s){StrictTransfers.clear(s);s.interests.clear();s.credits.clear();s.pending.values().forEach(p->p.watch.close());s.pending.clear();}
    static void clear(){captures.close();captures=new InFlight<>(32);}
}

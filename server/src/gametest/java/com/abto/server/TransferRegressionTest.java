package com.abto.server;

import com.abto.core.*;
import com.abto.minecraft.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import javax.net.ssl.SSLContext;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/** Exercises the actual authority handler; the transport is intentionally never connected. */
public final class TransferRegressionTest {
    public static void run(GameTestHelper test) {
        try {
            var level=test.getLevel();
            var player=new ServerPlayer(level.getServer(),level,new GameProfile(UUID.randomUUID(),"ABTO-test"),ClientInformation.createDefault());
            var sent=new ArrayList<Frames.Message>();
            try(var s=new ServerRuntime.Session(player,new Connection(PacketFlow.SERVERBOUND),SSLContext.getDefault(),sent::add)) {
                s.config=new Protocol.Config(UUID.randomUUID(),player.getUUID(),UUID.randomUUID(),Proof.randomKey(),new byte[32],"test-generator");
                var hello=Arrays.copyOf(s.config.fingerprint(),33);hello[32]=2;
                s.message(new Frames.Message(Frames.HELLO,0,hello));
                check(s.ready&&!s.localGeneration,"native terrain must be ready before candidate warmup");
                s.message(new Frames.Message(Frames.READY,0,new byte[0]));
                s.message(new Frames.Message(Frames.READY,0,new byte[0]));
                check(s.localGeneration,"idempotent warmup readiness");
                var chunk=new LevelChunk(level,new ChunkPos(77,-19));
                var p=new ServerTransfers.Pending(++s.nextRequest,chunk,s);
                p.target=ChunkSnapshots.capture(chunk,level.getLightEngine()).canonical(level.registryAccess());p.offered=true;s.pending.put(p.id,p);
                var first=proof(s,p,p.context,p.target.digest());
                ServerTransfers.message(s,first);check(p.matched&&!p.full,"matching proof");
                ServerTransfers.message(s,first);check(p.matched&&!p.full,"duplicate proof must be harmless");
                p.previousContext=p.context;p.context=Protocol.offer(s.config,p.id,p.context.dimension(),77,-19,p.epoch+1,Proof.randomKey());p.matched=false;
                ServerTransfers.message(s,first);check(!p.matched&&!p.full,"old proof cannot validate a new correction");
                ServerTransfers.message(s,proof(s,p,p.context,p.target.digest()));check(p.matched,"corrected proof");
                s.pending.remove(p.id);ServerTransfers.message(s,first); // unload/late proof
                s.pending.put(p.id,p);p.matched=false;p.full=true;p.target=null;
                ServerTransfers.message(s,first);check(!p.matched,"timeout must not revive candidate");
                p.full=false;p.candidateDigest=null;p.target=new Snapshot(Map.of(0,new byte[]{1}));p.offered=true;
                var wrong=new Snapshot(Map.of(0,new byte[]{2}));
                p.refreshed=false;
                ServerTransfers.message(s,proof(s,p,p.context,wrong.digest()));check(p.awaitingBaseline&&!p.matched&&!p.full,"different building must request a baseline manifest");
                check(sent.getLast().type()==Frames.BASELINE_REQUEST,"missing baseline request");
                var manifest=Baseline.of(wrong).encode();
                var forged=Binary.write(o->{o.write(manifest);o.write(new byte[32]);});
                try{ServerTransfers.message(s,new Frames.Message(Frames.BASELINE,p.id,forged));throw new AssertionError("forged manifest accepted");}
                catch(IllegalStateException expected){check(expected.getMessage().equals("baseline MAC mismatch"),"unexpected manifest rejection");}
                var valid=Binary.write(o->{o.write(manifest);o.write(Proof.create(s.config.key(),p.context,Baseline.commitment(manifest)));});
                ServerTransfers.message(s,new Frames.Message(Frames.BASELINE,p.id,valid));
                check(p.full,"unavailable authoritative native chunk must fall back");
                p.full=false;
                try{ServerTransfers.message(s,new Frames.Message(Frames.PROOF,p.id,new Protocol.Attestation(p.target.digest(),new byte[32]).encode()));throw new AssertionError("forged MAC accepted");}
                catch(IllegalStateException expected){check(expected.getMessage().equals("chunk MAC mismatch"),"unexpected rejection");}
                check(chunk.getBlockEntities().isEmpty(),"proof processing modified authority");
                ServerTransfers.clear(s);
                s.modernClient=true;s.ready=true;s.localGeneration=true;
                player.setPos(1600,80,-1600);var origin=new ChunkPos(100,-100);player.setChunkTrackingView(ChunkTrackingView.of(origin,2));
                for(int i=0;i<4;i++)check(ServerTransfers.begin(s,level,new ChunkPos(100+i%2,-100+i/2))!=null,"credit offer");
                check(!s.credits.available(),"worker credits overbooked");
                long previews=sent.stream().filter(m->m.type()==Frames.PREVIEW).count();
                ServerTransfers.storageRead(s,level,origin,Optional.of(new net.minecraft.nbt.CompoundTag()));
                check(sent.stream().filter(m->m.type()==Frames.PREVIEW).count()==previews,"existing or corrupt nonempty storage authorized preview");
                ServerTransfers.storageRead(s,level,origin,Optional.empty());ServerTransfers.storageRead(s,level,origin,Optional.empty());
                check(sent.stream().filter(m->m.type()==Frames.PREVIEW).count()==previews+1,"missing storage preview must be idempotent");
                long firstId=s.pending.keySet().iterator().next();
                s.pending.values().forEach(work->work.full=true);ServerTransfers.tick(s);
                check(s.pending.isEmpty()&&s.credits.size()==4,"network cancellation prematurely released workers");
                check(ServerTransfers.begin(s,level,origin)==null,"cancel/reoffer storm was not stopped");
                ServerTransfers.message(s,new Frames.Message(Frames.RELEASE,firstId,new byte[0]));
                ServerTransfers.message(s,new Frames.Message(Frames.RELEASE,firstId,new byte[0]));
                check(s.credits.size()==3,"duplicate release created extra credit");
                check(ServerTransfers.begin(s,level,origin)!=null&&s.credits.size()==4,"released worker cannot accept replacement");
                ServerTransfers.clear(s);
            }
            int before=Revisions.activeCount();long watched=ChunkPos.pack(11,12),unrelated=ChunkPos.pack(13,14);
            long previous;
            try(var watch=Revisions.watch(level,watched);var peer=Revisions.watch(level,watched)) {
                previous=watch.version();Revisions.changed(level,unrelated);check(previous==watch.version(),"unrelated change invalidated candidate");
                Revisions.changed(level,watched);check(previous<watch.version()&&watch.version()==peer.version(),"same chunk revisions must be shared");previous=watch.version();
            }
            check(before==Revisions.activeCount(),"revision history was retained");
            try(var again=Revisions.watch(level,watched)){check(previous<again.version(),"old asynchronous capture could alias a new task");}
            System.out.println("ABTO_TRANSFER_REGRESSION_PASS warmup duplicate-proof stale-proof unload timeout full-fallback forged-MAC");test.succeed();
        }catch(Throwable e){e.printStackTrace();test.fail("ABTO transfer regression: "+e);}
    }
    private static Frames.Message proof(ServerRuntime.Session s,ServerTransfers.Pending p,Proof.Context context,byte[] digest) {
        return new Frames.Message(Frames.PROOF,p.id,new Protocol.Attestation(digest,Proof.create(s.config.key(),context,digest)).encode());
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}

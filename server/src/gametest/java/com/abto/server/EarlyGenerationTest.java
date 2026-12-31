package com.abto.server;

import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.core.*;
import com.abto.minecraft.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.SSLContext;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

public final class EarlyGenerationTest {
    public static void run(GameTestHelper test) {
        var level=test.getLevel();var owner=level.getServer();var pos=new ChunkPos(8100,-8100);
        var engine=new MemoryGeneration(com.abto.minecraft.AuthorityDescriptor.of(owner),owner);
        var warm=engine.warmUp();var sent=new ArrayList<Frames.Message>();
        final ServerRuntime.Session[] session={null};final ServerTransfers.Pending[] pending={null};
        final CompletableFuture<Snapshot>[] job=new CompletableFuture[]{null};
        var handled=new java.util.concurrent.atomic.AtomicBoolean();var stage=new int[]{0};
        test.onEachTick(()->{
            if(handled.get()||!warm.isDone())return;
            try {
                warm.join();
                if(stage[0]==0) {
                    if(level.getChunkSource().getChunkNow(pos.x(),pos.z())!=null)throw new AssertionError("fixture was not a fresh chunk");
                    var player=new ServerPlayer(owner,level,new GameProfile(UUID.randomUUID(),"ABTO-fresh"),ClientInformation.createDefault());
                    player.setPos(pos.x()*16.0,80,pos.z()*16.0);player.setChunkTrackingView(ChunkTrackingView.of(pos,2));
                    var s=new ServerRuntime.Session(player,new Connection(PacketFlow.SERVERBOUND),SSLContext.getDefault(),sent::add);session[0]=s;
                    s.config=new Protocol.Config(UUID.randomUUID(),player.getUUID(),UUID.randomUUID(),Proof.randomKey(),new byte[32],"test");s.ready=true;s.localGeneration=true;
                    if(ServerTransfers.begin(s,level,new ChunkPos(pos.x()+20,pos.z()))!=null||!sent.isEmpty())throw new AssertionError("unauthorized early offer");
                    // Exercise the real interest pump with ONE position and no ready native send queue.
                    s.interests.put(pos.pack(),level);ServerTransfers.pumpInterests(s);
                    if(s.pending.size()!=1||sent.getLast().type()!=Frames.OFFER)throw new AssertionError("fresh interest failed to launch without a send backlog");
                    var p=s.pending.values().iterator().next();pending[0]=p;
                    if(p.target!=null||level.getChunkSource().getChunkNow(pos.x(),pos.z())!=null)throw new AssertionError("offer loaded or generated authority");
                    if(ServerTransfers.begin(s,level,pos)!=null)throw new AssertionError("duplicate active offer");
                    job[0]=engine.generate("minecraft:overworld",pos.x(),pos.z());stage[0]=1;return;
                }
                var s=session[0];var p=pending[0];
                if(stage[0]==1) {
                    ServerTransfers.tick(s);
                    if(s.pending.get(p.id)!=p)throw new AssertionError("fresh candidate exceeded the live background budget");
                    if(!job[0].isDone())return;var candidate=job[0].join();
                    ServerTransfers.message(s,proof(s,p,candidate));
                    if(p.candidateDigest==null||p.target!=null||p.matched||p.full)throw new AssertionError("early proof must wait for authority without approving it");
                    for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)level.getChunkSource().getChunk(pos.x()+dx,pos.z()+dz,ChunkStatus.FULL,true);
                    var authority=(LevelChunk)level.getChunkSource().getChunk(pos.x(),pos.z(),ChunkStatus.FULL,true);authority.postProcessGeneration(level);
                    var lighting=level.getChunkSource().getLightEngine();lighting.tryScheduleUpdate();
                    var lit=lighting.waitForPendingTasks(pos.x(),pos.z());owner.managedBlock(lit::isDone);lit.join();
                    var nativePacket=new net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket(authority,level.getLightEngine(),null,null);
                    var candidatePacket=ChunkSnapshots.packet(candidate,level.registryAccess(),pos.x(),pos.z(),level.getMinSectionY(),level.getSectionsCount());
                    com.abto.gametest.NoiseGenerationTest.comparePackets(nativePacket,candidatePacket,level.registryAccess(),level.getSectionsCount());
                    ServerTransfers.prepare(s,p,authority);stage[0]=2;return;
                }
                ServerTransfers.tick(s);
                if(p.full)throw new AssertionError("fresh matching candidate fell back");
                if(!p.matched)return;
                if(s.pending.get(p.id)!=p||p.target==null)throw new AssertionError("fresh target released too early");
                ServerTransfers.clear(s);ServerTransfers.message(s,proof(s,p,job[0].join()));
                if(!s.pending.isEmpty()||!s.interests.isEmpty())throw new AssertionError("late proof revived an unloaded request");
                System.out.println("ABTO_EARLY_GENERATION_PASS fresh=true send_backlog=0 offer_before_authority=true proof_before_authority=true fields_equal=true");
                handled.set(true);s.close();engine.close();test.succeed();
            }catch(Throwable e){handled.set(true);if(session[0]!=null){ServerTransfers.clear(session[0]);session[0].close();}engine.close();e.printStackTrace();test.fail("ABTO early generation: "+e);}
        });
    }
    private static Frames.Message proof(ServerRuntime.Session s,ServerTransfers.Pending p,Snapshot snapshot){return new Frames.Message(Frames.PROOF,p.id,new Protocol.Attestation(snapshot.digest(),Proof.create(s.config.key(),p.context,snapshot.digest())).encode());}
}

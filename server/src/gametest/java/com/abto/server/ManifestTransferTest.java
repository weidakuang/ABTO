package com.abto.server;

import com.abto.core.*;
import com.abto.minecraft.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import javax.net.ssl.SSLContext;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;

/** Real native chunk -> mismatch -> authenticated manifest -> compressed delta -> final proof. */
public final class ManifestTransferTest {
    public static void run(GameTestHelper test) {
        var level=test.getLevel();
        var chunk=(LevelChunk)level.getChunkAt(test.absolutePos(BlockPos.ZERO));
        final Snapshot[] base={null};
        var sent=new ArrayList<Frames.Message>();var handled=new java.util.concurrent.atomic.AtomicBoolean();
        final long testStarted=System.nanoTime();
        final ServerRuntime.Session[] session={null};final ServerTransfers.Pending[] pending={null};
        var ticks=new int[]{0};
        test.onEachTick(()->{
            if(handled.get())return;
            try {
                // GameTest runs accelerated ticks; 400 ticks can elapse before an async job runs.
                // Bound fixture setup with real time; production transfer deadlines stay unchanged.
                if(System.nanoTime()-testStarted>java.util.concurrent.TimeUnit.SECONDS.toNanos(10))throw new AssertionError("manifest fixture timed out");
                if(session[0]==null) {
                    if(++ticks[0]<5||level.getChunkSource().chunkMap.getChunkToSend(chunk.getPos().pack())==null)return;
                    // Capture only after native send readiness. This fixture runs in its own environment
                    // because other 3x3 test structures can share this 16x16 watched chunk.
                    var random=new Random(19);
                    var blocks=List.of(Blocks.STONE,Blocks.DIRT,Blocks.COBBLESTONE,Blocks.GRANITE,Blocks.DIORITE,Blocks.ANDESITE,Blocks.GLASS,Blocks.OBSIDIAN);
                    for(int section=5;section<8;section++)for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)
                        chunk.getSection(section).setBlockState(x,y,z,blocks.get(random.nextInt(blocks.size())).defaultBlockState());
                    base[0]=ChunkSnapshots.capture(chunk,level.getLightEngine()).canonical(level.registryAccess());
                    chunk.getSection(8).setBlockState(3,3,3,Blocks.GOLD_BLOCK.defaultBlockState());
                    var player=new ServerPlayer(level.getServer(),level,new GameProfile(UUID.randomUUID(),"ABTO-delta"),ClientInformation.createDefault());
                    var s=new ServerRuntime.Session(player,new Connection(PacketFlow.SERVERBOUND),SSLContext.getDefault(),sent::add);session[0]=s;
                    s.config=new Protocol.Config(UUID.randomUUID(),player.getUUID(),UUID.randomUUID(),Proof.randomKey(),new byte[32],"test");s.ready=true;
                    var p=new ServerTransfers.Pending(++s.nextRequest,chunk,s);pending[0]=p;s.pending.put(p.id,p);
                    p.target=ChunkSnapshots.capture(chunk,level.getLightEngine()).canonical(level.registryAccess());p.offered=true;
                    ServerTransfers.message(s,new Frames.Message(Frames.PROOF,p.id,new Protocol.Attestation(base[0].digest(),Proof.create(s.config.key(),p.context,base[0].digest())).encode()));
                    if(sent.getLast().type()!=Frames.BASELINE_REQUEST)throw new AssertionError("mismatch skipped manifest negotiation");
                    var manifest=Baseline.of(base[0]).encode();
                    ServerTransfers.message(s,new Frames.Message(Frames.BASELINE,p.id,Binary.write(o->{o.write(manifest);o.write(Proof.create(s.config.key(),p.context,Baseline.commitment(manifest)));})));
                    return;
                }
                var s=session[0];var p=pending[0];
                if(p.full)throw new AssertionError("small change did not produce a delta");
                var delta=sent.stream().filter(m->m.type()==Frames.DELTA).findFirst();if(delta.isEmpty())return;
                var in=Binary.input(delta.get().body());var context=Protocol.decodeOffer(s.config,p.id,Binary.bytes(in,1024));
                var patch=Binary.bytes(in,Snapshot.MAX_BYTES);Binary.end(in);
                var result=Delta.decode(Compression.decompress(patch,Snapshot.MAX_BYTES)).apply(base[0]);
                var expected=new net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket(chunk,level.getLightEngine(),null,null);
                var actual=ChunkSnapshots.packet(result,level.registryAccess(),chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),chunk.getSectionsCount());
                com.abto.gametest.NoiseGenerationTest.comparePackets(expected,actual,level.registryAccess(),chunk.getSectionsCount());
                ServerTransfers.message(s,new Frames.Message(Frames.PROOF,p.id,new Protocol.Attestation(result.digest(),Proof.create(s.config.key(),context,result.digest())).encode()));
                if(!p.matched||p.full)throw new AssertionError("corrected candidate was not approved");
                System.out.println("ABTO_MANIFEST_TRANSFER_PASS patch_bytes="+patch.length+" baseline_bytes="+Baseline.of(base[0]).encode().length);
                handled.set(true);ServerTransfers.clear(s);s.close();test.succeed();
            }catch(Throwable e){handled.set(true);if(session[0]!=null){ServerTransfers.clear(session[0]);session[0].close();}e.printStackTrace();test.fail("ABTO manifest transfer: "+e);}
        });
    }
}

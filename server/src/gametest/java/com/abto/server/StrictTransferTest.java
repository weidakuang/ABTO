package com.abto.server;

import com.abto.core.*;
import com.abto.minecraft.*;
import com.abto.minecraft.generation.MemoryGeneration;
import com.mojang.authlib.GameProfile;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.SSLContext;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

/** Native sender/broadcast integration; transport is recorded, not a real TLS connection. */
public final class StrictTransferTest {
    private static final int X=Boolean.getBoolean("abto.auditSpawn")?-2:8,Z=Boolean.getBoolean("abto.auditSpawn")?0:-8;
    public static volatile Snapshot captured;
    private static void checkSectionRoundTrip(net.minecraft.core.RegistryAccess registries) {
        var factory=net.minecraft.world.level.chunk.PalettedContainerFactory.create(registries);
        var strategy=factory.blockStatesStrategy();
        var air=net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        var stone=net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var water=net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
        for(var initial:java.util.List.of(air,stone,water)){
            var states=new net.minecraft.world.level.chunk.PalettedContainer<>(initial,strategy);
            for(int mixed=0;mixed<2;mixed++){
                if(mixed!=0)states.getAndSet(13,1,11,initial==air?stone:air);
                var packed=states.pack(strategy);
                if(mixed==0 && (packed.bitsPerEntry()!=0||!packed.paletteEntries().equals(java.util.List.of(initial))))
                    throw new AssertionError("unexpected single-value section");
                var decoded=net.minecraft.world.level.chunk.PalettedContainer.unpack(strategy,packed).getOrThrow();
                var codec=factory.blockStatesContainerCodec();
                var ops=net.minecraft.nbt.NbtOps.INSTANCE;
                var nbt=codec.encodeStart(ops,states).getOrThrow();
                var restored=codec.parse(ops,nbt).getOrThrow();
                for(int i=0;i<4096;i++){
                    int x=i&15,y=i>>8,z=(i>>4)&15;
                    if(states.get(x,y,z)!=decoded.get(x,y,z)||states.get(x,y,z)!=restored.get(x,y,z))
                        throw new AssertionError("section round trip at "+i);
                }
            }
        }
    }
    public static void run(GameTestHelper test) {
        checkSectionRoundTrip(test.getLevel().registryAccess());
        var level=test.getLevel();var owner=level.getServer();var pos=new ChunkPos(X,Z);
        var hold=new TicketType(TicketType.NO_TIMEOUT,TicketType.FLAG_LOADING);
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)level.getChunkSource().addTicket(new Ticket(hold,32),new ChunkPos(X+dx,Z+dz));
        var engine=new MemoryGeneration(com.abto.minecraft.AuthorityDescriptor.of(owner),owner,true,true);
        var candidate=com.abto.gametest.NoiseGenerationTest.generateReleased(engine,"minecraft:overworld",X,Z);
        var authority=com.abto.gametest.AuthorityDeterminismTest.authority(level,X,Z);
        var wire=new ArrayList<Object>();var packets=new ArrayList<Packet<?>>();
        var connection=new Connection(PacketFlow.SERVERBOUND){
            private boolean live=true;
            @Override public boolean isConnected(){return live;}
            @Override public void disconnect(net.minecraft.network.chat.Component reason){live=false;wire.add(reason);}
            @Override public void send(Packet<?> packet){packets.add(packet);wire.add(packet);}
            @Override public void send(Packet<?> packet,io.netty.channel.ChannelFutureListener listener,boolean flush){send(packet);}
        };
        ServerRuntime.Session[] session={null};StrictTransfers.Initial[] initial={null};
        int[] stage={0},ticks={0};boolean[] finished={false};
        test.onEachTick(()->{
            if(finished[0])return;
            try {
                if(stage[0]==0) {
                    if(System.getProperty("abto.auditWorldFixture")!=null) {
                        if(!authority.isDone())return;
                        // A pre-existing boundary-spanning building and public block entity data.
                        for(int x=X*16+12;x<X*16+20;x++)for(int z=2;z<10;z++)for(int y=120;y<124;y++)
                            level.setBlock(new BlockPos(x,y,z),Blocks.BRICKS.defaultBlockState(),3);
                        var savedChest=new BlockPos(X*16+14,124,4);
                        level.setBlock(savedChest,Blocks.CHEST.defaultBlockState(),3);
                        ((net.minecraft.world.level.block.entity.ChestBlockEntity)level.getBlockEntity(savedChest)).setItem(0,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND,37));
                        var savedSign=savedChest.above();level.setBlock(savedSign,Blocks.OAK_SIGN.defaultBlockState(),3);
                        var sign=(net.minecraft.world.level.block.entity.SignBlockEntity)level.getBlockEntity(savedSign);
                        sign.setText(sign.getFrontText().setMessage(0,net.minecraft.network.chat.Component.literal("ABTO 初始建筑")),true);
                    }
                    var profile=new GameProfile(UUID.randomUUID(),"ABTO-strict");
                    var player=new ServerPlayer(owner,level,profile,ClientInformation.createDefault());player.setPos(X*16,80,Z*16);
                    player.setChunkTrackingView(ChunkTrackingView.of(pos,2));
                    new ServerGamePacketListenerImpl(owner,connection,player,CommonListenerCookie.createInitial(profile,false));
                    var s=new ServerRuntime.Session(player,connection,SSLContext.getDefault(),wire::add);session[0]=s;
                    check(s.strict,"ordered world did not select strict transport");
                    s.config=new Protocol.Config(UUID.randomUUID(),player.getUUID(),UUID.randomUUID(),Proof.randomKey(),new byte[32],com.abto.minecraft.AuthorityDescriptor.of(owner));
                    s.ready=true;s.localGeneration=true;s.modernClient=true;
                    sessions().put(connection,s);
                    StrictTransfers.interest(s,pos);initial[0]=s.initials.get(pos.pack());
                    StrictTransfers.tick(s);check(initial[0].id==0,"unsolicited chunk offered without client demand");
                    var nearby=new StrictTransfers.Initial(level,ChunkPos.pack(X+3,Z));var farther=new StrictTransfers.Initial(level,ChunkPos.pack(X+4,Z));
                    s.demand.put(farther.position,0);s.demand.put(nearby.position,1);
                    check(StrictTransfers.priority(s).compare(nearby,farther)<0,"client ordering overrode server urgent ring");s.demand.clear();
                    var requested=new ChunkDemand(2,level.dimension().identifier().toString(),List.of(pos.pack(),ChunkPos.pack(900000,900000)));
                    StrictTransfers.message(s,new Frames.Message(Frames.DEMAND,0,requested.encode(s.config)));
                    check(s.demand.size()==1&&s.demand.containsKey(pos.pack()),"demand escaped tracking permission");
                    StrictTransfers.message(s,new Frames.Message(Frames.DEMAND,0,new ChunkDemand(1,requested.dimension(),List.of()).encode(s.config)));
                    check(s.demand.size()==1,"stale demand replaced newer batch");
                    StrictTransfers.message(s,new Frames.Message(Frames.DEMAND,0,new ChunkDemand(3,"minecraft:the_nether",List.of(pos.pack())).encode(s.config)));
                    check(s.demand.isEmpty(),"wrong dimension demand retained positions");
                    StrictTransfers.message(s,new Frames.Message(Frames.DEMAND,0,new ChunkDemand(4,requested.dimension(),requested.positions()).encode(s.config)));
                    var capacityField=ServerRuntime.class.getDeclaredField("generationSlots");capacityField.setAccessible(true);
                    var capacity=(Semaphore)capacityField.get(null);int slots=capacity.drainPermits();check(slots>0,"unexpected baseline work before test");
                    try{StrictTransfers.tick(s);check(initial[0].id==0&&!s.closed,"busy global generator must wait without kicking");}finally{capacity.release(slots);}
                    StrictTransfers.tick(s);
                    check(s.credits.size()==1&&s.transfers.size()==1,"missing separate generation/transfer reservation");
                    check(s.offeredById.get(initial[0].id)==initial[0],"missing offered request");
                    try{StrictTransfers.message(s,new Frames.Message(Frames.RELEASE,initial[0].id,new byte[0]));throw new AssertionError("early transfer release bypassed snapshot limit");}
                    catch(IllegalStateException expected){check(expected.getMessage().contains("before acceptance"),"wrong early release rejection");}
                    StrictTransfers.message(s,new Frames.Message(Frames.GENERATION_RELEASE,initial[0].id,new byte[0]));
                    StrictTransfers.message(s,new Frames.Message(Frames.GENERATION_RELEASE,initial[0].id,new byte[0]));
                    check(s.credits.size()==0&&s.transfers.size()==1,"generation release freed an unverified snapshot or duplicate minted capacity");
                    if(System.getProperty("abto.auditWorldFixture")==null)check(!initial[0].captured,"fixture did not offer before native readiness");
                    stage[0]=1;return;
                }
                if(!authority.isDone()||!candidate.isDone())return;
                if(stage[0]==1) {
                    if(initial[0].baseline==null||initial[0].authority==null)return;
                    var comparison=com.abto.gametest.DeterminismAuditTest.compare(initial[0].baseline,candidate.join(),level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                    System.out.println("ABTO_STRICT_BASELINE_FIELDS "+new com.google.gson.Gson().toJson(comparison));
                    check(Boolean.TRUE.equals(comparison.get("equal")),"independent pristine baselines differ");
                    captured=Snapshot.decode(initial[0].authority.encode());
                    var player=session[0].player;
                    var chunk=level.getChunkSource().chunkMap.getChunkToSend(pos.pack());
                    check(chunk!=null&&initial[0].captured,"capture must precede simulation changes");
                    if(System.getProperty("abto.auditWorldFixture")==null){
                        check(((BaselineCarrier)chunk).abto$baseline()!=null,"new native chunk lost its pristine artifact");
                        var field=ServerRuntime.class.getDeclaredField("generation");field.setAccessible(true);
                        check(field.get(null)==null,"fresh terrain unnecessarily opened a second server generation world");
                        System.out.println("ABTO_NATIVE_BASELINE_REUSE_PASS independent_fields=true duplicate_server_world=false");
                    }
                    player.connection.chunkSender.markChunkPendingToSend(chunk);
                    player.connection.chunkSender.sendNextChunks(player);
                    check(packets.isEmpty()&&player.connection.chunkSender.isPending(pos.pack()),"native terrain escaped before proof");
                    // Actual world mutation: native ChunkHolder must retain changes for an untracked recipient.
                    var block=new BlockPos(X*16+2,100,Z*16+2);level.setBlock(block,Blocks.GOLD_BLOCK.defaultBlockState(),3);
                    level.getChunkSource().blockChanged(block);
                    var chest=block.east();level.setBlock(chest,Blocks.CHEST.defaultBlockState(),3);level.getChunkSource().blockChanged(chest);
                    var sign=block.above();level.setBlock(sign,Blocks.OAK_SIGN.defaultBlockState(),3);level.getChunkSource().blockChanged(sign);
                    player.connection.send(new ClientboundBlockEventPacket(block,Blocks.NOTE_BLOCK,0,0));
                    // The pending part of a native multi-chunk biome broadcast must stay queued.
                    var biomeData=new ClientboundChunksBiomesPacket.ChunkBiomeData(chunk);
                    var biomePacket=new ClientboundChunksBiomesPacket(List.of(biomeData,biomeData));
                    player.connection.send(biomePacket);
                    stage[0]=2;return;
                }
                var s=session[0];var p=initial[0];
                check(!s.closed,"strict session failed");
                if(stage[0]==2) {
                    if(++ticks[0]<8||p.baseline==null||p.authority==null)return;
                    check(!p.updates.isEmpty(),"native changes were dropped while initial chunk was pending");
                    check(p.updates.stream().anyMatch(v->v.packet() instanceof ClientboundBlockEventPacket),"direct native block event was not queued");
                    check(p.updates.stream().anyMatch(v->v.packet() instanceof ClientboundBlockEntityDataPacket),"block entity update missing");
                    check(p.updates.stream().filter(v->v.packet() instanceof ClientboundChunksBiomesPacket).count()==2,"multi-chunk biome update missing");
                    var digest=candidate.join().digest();
                    check(p.baseline.hasDigest(digest),"wrong pristine baseline");
                    try{StrictTransfers.message(s,new Frames.Message(Frames.PROOF,p.id,new Protocol.Attestation(digest,new byte[32]).encode()));throw new AssertionError("forged HMAC accepted");}catch(IllegalStateException expected){check(expected.getMessage().contains("HMAC"),"wrong forged proof rejection");}
                    if(Boolean.getBoolean("abto.auditRebuildBaseline")){
                        // Model a native generation artifact that differs across a world
                        // lifecycle boundary. The real world and client remain untouched.
                        var parts=new TreeMap<Integer,byte[]>();for(var key:p.baseline.keys())parts.put(key,p.baseline.part(key));
                        java.nio.ByteBuffer.wrap(parts.get(1)).putInt(net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY.getId(Blocks.GOLD_BLOCK.defaultBlockState()));
                        p.baseline=new Snapshot(parts);
                    }
                    var proof=new Frames.Message(Frames.PROOF,p.id,new Protocol.Attestation(digest,Proof.create(s.config.key(),p.context,digest)).encode());
                    StrictTransfers.message(s,proof);StrictTransfers.message(s,proof);
                    stage[0]=3;return;
                }
                if(stage[0]==3) {
                    if(p.context.revision()==0&&!p.matched)return;
                    if(p.context.revision()==1) {
                        Frames.Message catchup=wire.stream().filter(v->v instanceof Frames.Message m&&m.type()==Frames.INITIAL_UPDATES).map(v->(Frames.Message)v).findFirst().orElseThrow();
                        var ctx=Correction.context(s.config,p.id,p.previousContext,catchup.body());
                        byte[] changes=Correction.expand(candidate.join(),catchup.body());
                        var reconstructedInitial=InitialChanges.apply(candidate.join(),changes,level.registryAccess());
                        var result=com.abto.gametest.DeterminismAuditTest.compare(captured,reconstructedInitial,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                        check(Boolean.TRUE.equals(result.get("equal")),"catch-up does not reconstruct captured authority");
                        // Replaying an authenticated baseline proof after the revision advances is harmless.
                        StrictTransfers.message(s,new Frames.Message(Frames.PROOF,p.id,new Protocol.Attestation(candidate.join().digest(),Proof.create(s.config.key(),p.previousContext,candidate.join().digest())).encode()));
                        StrictTransfers.message(s,new Frames.Message(Frames.PROOF,p.id,new Protocol.Attestation(reconstructedInitial.digest(),Proof.create(s.config.key(),ctx,reconstructedInitial.digest())).encode()));
                    }
                    check(p.matched,"matching proof failed after native mutations");
                    if(Boolean.getBoolean("abto.auditRebuildBaseline")){
                        check(p.isolatedBaseline,"native disagreement was accepted without independent generation");
                        System.out.println("ABTO_BASELINE_RECONSTRUCTION_PASS independent_proof=true authority_unchanged=true full=0");
                    }
                    try{StrictTransfers.message(s,new Frames.Message(Frames.BASELINE,p.id,new byte[0]));throw new AssertionError("baseline accepted");}catch(IllegalStateException expected){check(expected.getMessage().contains("forbids"),"wrong baseline rejection");}
                    // Regression: quota=1 with the nearest chunk still unverified must
                    // transmit the farther verified chunk without releasing the blocked one.
                    var blockedPos=new ChunkPos(X+1,Z);
                    var blockedChunk=level.getChunkSource().getChunk(X+1,Z,true);
                    s.initials.put(blockedPos.pack(),new StrictTransfers.Initial(level,blockedPos.pack()));
                    var sender=s.player.connection.chunkSender;
                    sender.markChunkPendingToSend(blockedChunk);
                    s.player.setPos((X+1)*16,80,Z*16);
                    setSenderFloat(sender,"desiredChunksPerTick",1);setSenderFloat(sender,"batchQuota",0);
                    s.player.connection.chunkSender.sendNextChunks(s.player);
                    check(sender.isPending(blockedPos.pack()),"unverified nearest chunk was released");
                    check(!sender.isPending(pos.pack()),"unverified nearest chunk starved a verified chunk");
                    s.initials.remove(blockedPos.pack());
                    sender.dropChunk(s.player,blockedPos);
                    System.out.println("ABTO_READY_SELECTION_PASS quota=1 blocked_nearest_retained=true verified_farther_sent=true");
                    check(!s.player.connection.chunkSender.isPending(pos.pack()),"native tracking did not advance");
                    check(packets.stream().noneMatch(v->v instanceof ClientboundLevelChunkWithLightPacket),"full terrain packet escaped");
                    check(wire.stream().noneMatch(v->v instanceof Frames.Message m&&(m.type()==Frames.DELTA||m.type()==Frames.BASELINE_REQUEST)),"forbidden legacy correction escaped");
                    int accept=-1,update=-1;
                    for(int i=0;i<wire.size();i++){var value=wire.get(i);if(value instanceof Frames.Message m&&m.type()==Frames.ACCEPT)accept=i;if(value instanceof Packet<?> packet&&NativeUpdates.position(packet)!=null&&update==-1)update=i;}
                    check(accept>=0&&update>accept,"native updates sent before acceptance");
                    var reconstructed=new HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
                    for(var packet:packets){if(packet instanceof ClientboundBlockUpdatePacket b)reconstructed.put(b.getPos().immutable(),b.getBlockState());if(packet instanceof ClientboundSectionBlocksUpdatePacket b)b.runUpdates((where,state)->reconstructed.put(where.immutable(),state));}
                    check(Blocks.GOLD_BLOCK.defaultBlockState().equals(reconstructed.get(new BlockPos(X*16+2,100,Z*16+2))),"gold update lost");
                    check(reconstructed.get(new BlockPos(X*16+3,100,Z*16+2)).is(Blocks.CHEST),"chest update lost");
                    check(s.initials.isEmpty()&&s.offeredById.isEmpty()&&s.updateBytes==0&&s.updateCount==0,"initial data retained after install");
                    if(System.getProperty("abto.auditWorldFixture")!=null) {
                        var savedChest=(net.minecraft.world.level.block.entity.ChestBlockEntity)level.getBlockEntity(new BlockPos(X*16+14,124,4));
                        check(savedChest.getItem(0).is(net.minecraft.world.item.Items.DIAMOND)&&savedChest.getItem(0).getCount()==37,"authority inventory was modified by initial reconstruction");
                        System.out.println("ABTO_INITIAL_BUILDING_PASS boundary=true sign=true authority_inventory_preserved=true global_backpressure=true");
                    }
                    StrictTransfers.message(s,new Frames.Message(Frames.CLIENT_EVENT,p.id,ClientWork.FAILED.encode()));
                    StrictTransfers.message(s,new Frames.Message(Frames.PROOF,p.id,new Protocol.Attestation(p.target,Proof.create(s.config.key(),p.context,p.target)).encode())); // late duplicate
                    check(s.initials.isEmpty(),"late proof revived initial state");
                    StrictTransfers.message(s,new Frames.Message(Frames.RELEASE,p.id,new byte[0]));
                    check(s.transfers.size()==0&&s.credits.size()==0,"final release leaked transfer capacity");
                    System.out.println("ABTO_DEMAND_ADMISSION_PASS requested_only=true tracked_only=true stale_ignored=true split_credits=true duplicate_release=true");
                    var cached=add(s,level,pos,0);
                    cached.deferredBaseline=true;
                    attest(s,cached,Frames.CACHE_PROOF,captured.digest());
                    check(cached.matched&&cached.generation==null&&!cached.rebuildBaseline,"cache hit generated or not authenticated");
                    StrictTransfers.remove(s,cached,false);
                    var stale=add(s,level,pos,0);
                    stale.deferredBaseline=true;
                    var nonce=stale.context.challenge();
                    attest(s,stale,Frames.CACHE_PROOF,new byte[32]);
                    check(!stale.matched&&stale.rebuildBaseline&&!Arrays.equals(nonce,stale.context.challenge()),"stale cache accepted");
                    check(wire.getLast() instanceof Frames.Message retry&&retry.type()==Frames.REGENERATE,"no stale refresh");
                    StrictTransfers.remove(s,stale,false);
                    System.out.println("ABTO_CACHE_PASS exact=true stale_rechallenged=true");
                    var early=add(s,level,pos,0);
                    early.authority=null;early.deferredBaseline=true;
                    var tag=Proof.create(s.config.key(),early.context,captured.digest());
                    var shortProof=new Frames.Message(Frames.EXPECTED_PROOF,early.id,tag);
                    StrictTransfers.message(s,shortProof);StrictTransfers.message(s,shortProof);
                    check(early.rebuildBaseline&&!early.matched&&early.proof==null,"pending tag released before capture");
                    early.authority=captured;StrictTransfers.compare(s,early);
                    check(!early.matched&&!early.detailRequested,"pending baseline treated as mismatch");
                    early.baseline=captured;StrictTransfers.compare(s,early);
                    check(early.matched&&early.pendingTag==null&&captured.hasDigest(early.proof),"delayed compact proof lost");
                    StrictTransfers.remove(s,early,false);
                    var correction=add(s,level,pos,1);correction.target=captured.digest();
                    StrictTransfers.message(s,new Frames.Message(Frames.EXPECTED_PROOF,correction.id,Proof.create(s.config.key(),correction.context,correction.target)));
                    check(correction.matched,"corrected compact proof refused");
                    StrictTransfers.remove(s,correction,false);
                    var mismatch=add(s,level,pos,0);initial[0]=mismatch;
                    mismatch.baseline=candidate.join();mismatch.isolatedBaseline=true;
                    var invalid=new Frames.Message(Frames.EXPECTED_PROOF,mismatch.id,new byte[31]);
                    try{StrictTransfers.message(s,invalid);throw new AssertionError("short tag accepted");}
                    catch(IllegalStateException expected){check(mismatch.pendingTag==null,"invalid tag retained");}
                    var another=Proof.create(s.config.key(),mismatch.context,new byte[32]);
                    var different=new Frames.Message(Frames.EXPECTED_PROOF,mismatch.id,another);
                    StrictTransfers.message(s,different);StrictTransfers.message(s,different);StrictTransfers.compare(s,mismatch);
                    check(mismatch.detailRequested&&!mismatch.matched&&wire.stream().filter(v->v instanceof Frames.Message m&&m.request()==mismatch.id&&m.type()==Frames.PROOF_DETAIL).count()==1,"missing or repeated detail request");
                    try{attest(s,mismatch,Frames.PROOF,candidate.join().digest());throw new AssertionError("switched proof accepted");}
                    catch(IllegalStateException expected){check(!mismatch.matched&&mismatch.detailRequested,"detail state lost");}
                    attest(s,mismatch,Frames.PROOF,new byte[32]);
                    check(!s.closed&&!initial[0].matched&&initial[0].context.revision()==Recovery.REVISION,"no recovery after independent mismatch");
                    System.out.println("ABTO_INDEPENDENT_MISMATCH_REJECTED valid_hmac=true accepted=false recovery=true");
                    stage[0]=4;return;
                }
                if(stage[0]>=4){
                    if(p.preparing)return;
                    check(!p.matched&&!s.closed&&p.context.revision()==2,"recovery not pending");
                    check(wire.stream().noneMatch(v->v instanceof Frames.Message m&&m.request()==p.id&&m.type()==Frames.ACCEPT),"premature acceptance");
                    var frame=wire.stream().filter(v->v instanceof Frames.Message m&&m.type()==Frames.RECOVER&&m.request()==p.id)
                        .map(v->(Frames.Message)v).findFirst().orElseThrow();
                    var ctx=Recovery.context(s.config,p.id,p.previousContext,frame.body());
                    var full=Recovery.decode(frame.body());
                    check(Arrays.equals(ctx.encode(),p.context.encode())&&captured.sameContent(full),"recovery changed the frozen snapshot");
                    ChunkSnapshots.packet(full,level.registryAccess(),X,Z,level.getMinSectionY(),level.getSectionsCount());
                    if(stage[0]==7){
                        attest(s,p,Frames.PROOF,new byte[32]);
                        check(s.closed&&!p.matched,"second mismatch accepted or retried");
                        check(wire.stream().filter(v->v instanceof Frames.Message m&&m.type()==Frames.RECOVER&&m.request()==p.id).count()==1,"unbounded recovery");
                    }else{
                        attest(s,p,Frames.PROOF,full.digest());
                        check(p.matched,"correct recovery proof refused");
                        StrictTransfers.remove(s,p,false);
                        int next=++stage[0];
                        var item=add(s,level,pos,next==5?1:0);initial[0]=item;
                        if(next==5){item.target=captured.digest();attest(s,item,Frames.PROOF,new byte[32]);}
                        else if(next==6){
                            item.authority=null;
                            StrictTransfers.message(s,new Frames.Message(Frames.REQUEST_FULL,item.id,new byte[0]));
                            check(!item.matched&&item.requestedFull&&item.context.revision()==0,"premature full");
                            item.authority=captured;StrictTransfers.compare(s,item);
                        }else{item.baselineUnavailable=true;attest(s,item,Frames.PROOF,new byte[32]);}
                        return;
                    }
                    System.out.println("ABTO_VERIFIED_RECOVERY_PASS isolated=true correction=true local_failure=true bounded_retry=true");
                    System.out.println("ABTO_STRICT_TRANSFER_PASS full=0 delta=0 hmac=true snapshot_frozen=true native_updates_ordered=true queue_released=true");
                    finished[0]=true;sessions().remove(connection);ServerTransfers.clear(s);s.close();engine.close();release(level,hold);test.succeed();
                }
            }catch(Throwable error){finished[0]=true;try{sessions().remove(connection);}catch(Exception ignored){}if(session[0]!=null){ServerTransfers.clear(session[0]);session[0].close();}engine.close();release(level,hold);error.printStackTrace();test.fail("strict initial integration: "+error);}
        });
    }
    private static StrictTransfers.Initial add(ServerRuntime.Session s,ServerLevel level,ChunkPos pos,int revision){
        var item=new StrictTransfers.Initial(level,pos.pack());item.id=++s.nextRequest;
        item.context=Protocol.offer(s.config,item.id,"minecraft:overworld",X,Z,revision,Proof.randomKey());
        item.captured=true;item.authority=captured;item.offeredAt=System.nanoTime();
        s.initials.put(pos.pack(),item);s.offeredById.put(item.id,item);
        return item;
    }
    private static void attest(ServerRuntime.Session s,StrictTransfers.Initial item,int type,byte[] digest)throws Exception{
        StrictTransfers.message(s,new Frames.Message(type,item.id,new Protocol.Attestation(digest,Proof.create(s.config.key(),item.context,digest)).encode()));
    }
    private static void release(ServerLevel level,TicketType hold){var access=(com.abto.minecraft.mixin.GenerationRequests)level.getChunkSource();for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)access.abto$tickets().removeTicket(new Ticket(hold,32),new ChunkPos(X+dx,Z+dz));}
    @SuppressWarnings("unchecked") private static Map<Connection,ServerRuntime.Session> sessions()throws Exception {var field=ServerRuntime.class.getDeclaredField("sessions");field.setAccessible(true);return (Map<Connection,ServerRuntime.Session>)field.get(null);}
    private static void setSenderFloat(PlayerChunkSender sender,String name,float value)throws Exception {
        var field=PlayerChunkSender.class.getDeclaredField(name);field.setAccessible(true);field.setFloat(sender,value);
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}

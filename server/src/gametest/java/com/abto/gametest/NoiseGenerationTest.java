package com.abto.gametest;

import com.abto.minecraft.generation.MemoryGeneration;
import com.abto.core.Snapshot;
import com.abto.core.*;
import com.abto.minecraft.ChunkSnapshots;
import com.mojang.serialization.JsonOps;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

public final class NoiseGenerationTest {
    /** Independent runs must wait for teardown, not resubscribe to the just-published live batch. */
    public static CompletableFuture<Snapshot> generateReleased(MemoryGeneration engine,String dimension,int x,int z) {
        var request=engine.request(dimension,x,z);
        return request.result().thenCombine(request.released(),(snapshot,ignored)->snapshot);
    }
    public static void run(GameTestHelper test) {
        var owner=test.getLevel().getServer();var registry=owner.registryAccess();
        var dimensions=registry.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions();
        var engines=new ArrayList<MemoryGeneration>();
        CompletableFuture<Void> chain=CompletableFuture.completedFuture(null);
        for(long seed:new long[]{0,42}) {
            String descriptor=WorldGenSettings.CODEC.encodeStart(registry.createSerializationContext(JsonOps.INSTANCE),new WorldGenSettings(new WorldOptions(seed,true,false),dimensions)).getOrThrow().toString();
            var engine=new MemoryGeneration(descriptor,owner);engines.add(engine);
            for(String dimension:List.of("minecraft:overworld","minecraft:the_nether","minecraft:the_end")) {
                chain=chain.thenCompose(v->generateReleased(engine,dimension,8,-8).thenCompose(first->{
                    var center=generateReleased(engine,dimension,8,-8);var adjacent=generateReleased(engine,dimension,9,-8);
                    return CompletableFuture.allOf(center,adjacent).thenRun(()->{
                    var second=center.join();
                    try {
                        var level=owner.getLevel(net.minecraft.resources.ResourceKey.create(Registries.DIMENSION,net.minecraft.resources.Identifier.parse(dimension)));
                        try {
                            compare(first,second,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                            System.out.println("ABTO_NOISE_MATCH_PASS seed="+seed+" dimension="+dimension);
                        } catch(AssertionError difference) {
                            // Vanilla cross-chunk generation/order is not always repeatable. Final synchronization must still be exact.
                            if(first.hasDigest(second.digest()))throw new AssertionError("digest accepted independently different fields",difference);
                            var target=ChunkSnapshots.packet(second,level.registryAccess(),8,-8,level.getMinSectionY(),level.getSectionsCount());
                            // Exercise correction of actual vanilla order differences, including cross-chunk features.
                            var patch=Delta.fromBaseline(Baseline.of(first),second);
                            var corrected=patch.apply(first);
                            compare(corrected,second,level.registryAccess(),level.getMinSectionY(),level.getSectionsCount());
                            var correctedChoice=Compression.choosePatchForVanilla(patch,ChunkSnapshots.wire(target,level.registryAccess()),256,Baseline.of(first).encode().length+128);
                            System.out.println("ABTO_NOISE_KNOWN_BASELINE_PASS seed="+seed+" dimension="+dimension+" selected="+correctedChoice.kind()+" compressed_bytes="+correctedChoice.compressed().length);
                            var choice=Compression.chooseForVanilla(null,second,ChunkSnapshots.wire(target,level.registryAccess()),256,0);
                            if(choice.kind()!=Compression.Kind.FULL)throw new AssertionError("unknown baseline selected delta");
                            var context=new Proof.Context(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),dimension,8,-8,1,0,new byte[32],Proof.randomKey());
                            var key=Proof.randomKey();var transfer=new Transfer(context,second,Long.MAX_VALUE);
                            if(transfer.acceptProof(key,first.digest(),Proof.create(key,context,first.digest()),System.nanoTime()))throw new AssertionError("wrong candidate accepted");
                            byte[] payload=ChunkSnapshots.wire(target,level.registryAccess()).length>=256?Compression.decompress(choice.compressed(),Snapshot.MAX_BYTES):choice.compressed();
                            var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(payload),level.registryAccess());
                            try {
                                var decoded=net.minecraft.network.protocol.game.GameProtocols.CLIENTBOUND_TEMPLATE.bind(net.minecraft.network.RegistryFriendlyByteBuf.decorator(level.registryAccess())).codec().decode(buffer);
                                if(!(decoded instanceof net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket restored)||buffer.isReadable())throw new AssertionError("invalid full fallback packet");
                                comparePackets(target,restored,level.registryAccess(),level.getSectionsCount());
                            }finally{buffer.release();}
                            transfer.installed(second.digest(),System.nanoTime());
                            System.out.println("ABTO_NOISE_FULL_FALLBACK_PASS seed="+seed+" dimension="+dimension+" reason="+difference.getMessage());
                        }
                    }catch(Exception e){throw new CompletionException(e);}
                });}));
            }
        }
        var done=chain.orTimeout(180,TimeUnit.SECONDS);var handled=new java.util.concurrent.atomic.AtomicBoolean();
        test.onEachTick(()->{
            if(!done.isDone()||!handled.compareAndSet(false,true))return;
            try{done.join();
                if(com.abto.minecraft.AbtoConfig.options().parallelGeneration()&&com.abto.minecraft.C2meGeneration.submittedTasks()==0)
                    throw new AssertionError("parallel scheduler was never exercised");
                System.out.println("ABTO_NOISE_MATRIX_PASS scheduled="+com.abto.minecraft.C2meGeneration.submittedTasks());test.succeed();}
            catch(Throwable e){e.printStackTrace();test.fail("ABTO noise matrix: "+e);}
            finally{engines.forEach(MemoryGeneration::close);}
        });
    }
    private static void compare(Snapshot first,Snapshot second,net.minecraft.core.RegistryAccess registry,int min,int sections)throws Exception {
        var a=ChunkSnapshots.packet(first,registry,8,-8,min,sections);
        var b=ChunkSnapshots.packet(second,registry,8,-8,min,sections);
        comparePackets(a,b,registry,sections);
        // Independent field equality, not the production digest, is the acceptance criterion.
        if(!first.keys().equals(second.keys()))throw new AssertionError("snapshot field set");
        for(int key:first.keys())if(!Arrays.equals(first.part(key),second.part(key)))throw new AssertionError("snapshot field differs: "+key);
    }
    public static void comparePackets(net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket a,net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket b,net.minecraft.core.RegistryAccess registry,int sections)throws Exception {
        var aa=a.getChunkData().getReadBuffer();var bb=b.getChunkData().getReadBuffer();
        try {
            var factory=PalettedContainerFactory.create(registry);
            for(int s=0;s<sections;s++) {
                var x=new LevelChunkSection(factory);var y=new LevelChunkSection(factory);x.read(aa);y.read(bb);
                for(int by=0;by<16;by++)for(int bz=0;bz<16;bz++)for(int bx=0;bx<16;bx++)if(x.getBlockState(bx,by,bz)!=y.getBlockState(bx,by,bz))throw new AssertionError("noise block mismatch at section="+s+" xyz="+bx+","+by+","+bz+" values="+x.getBlockState(bx,by,bz)+" / "+y.getBlockState(bx,by,bz));
                for(int by=0;by<4;by++)for(int bz=0;bz<4;bz++)for(int bx=0;bx<4;bx++)if(!x.getNoiseBiome(bx,by,bz).unwrapKey().equals(y.getNoiseBiome(bx,by,bz).unwrapKey()))throw new AssertionError("noise biome mismatch");
            }
        }finally{aa.release();bb.release();}
        if(a.getX()!=b.getX()||a.getZ()!=b.getZ())throw new AssertionError("native coordinates differ");
        var ah=a.getChunkData().getHeightmaps();var bh=b.getChunkData().getHeightmaps();
        if(!ah.keySet().equals(bh.keySet()))throw new AssertionError("heightmap keys differ");
        for(var key:ah.keySet())if(!Arrays.equals(ah.get(key),bh.get(key)))throw new AssertionError("heightmap values differ");
        var al=a.getLightData();var bl=b.getLightData();
        if(!al.getSkyYMask().equals(bl.getSkyYMask())||!al.getBlockYMask().equals(bl.getBlockYMask())
            ||!al.getEmptySkyYMask().equals(bl.getEmptySkyYMask())||!al.getEmptyBlockYMask().equals(bl.getEmptyBlockYMask()))throw new AssertionError("light masks differ");
        compareLight(al.getSkyUpdates(),bl.getSkyUpdates());compareLight(al.getBlockUpdates(),bl.getBlockUpdates());
        var at=new HashMap<net.minecraft.core.BlockPos,java.util.List<Object>>();var bt=new HashMap<net.minecraft.core.BlockPos,java.util.List<Object>>();
        a.getChunkData().getBlockEntitiesTagsConsumer(a.getX(),a.getZ()).accept((pos,type,tag)->at.put(pos.immutable(),Arrays.asList(type,tag)));
        b.getChunkData().getBlockEntitiesTagsConsumer(b.getX(),b.getZ()).accept((pos,type,tag)->bt.put(pos.immutable(),Arrays.asList(type,tag)));
        if(!at.equals(bt))throw new AssertionError("block entity fields differ");
    }
    private static void compareLight(List<byte[]> a,List<byte[]> b) {
        if(a.size()!=b.size())throw new AssertionError("light array count differs");
        for(int i=0;i<a.size();i++)if(!Arrays.equals(a.get(i),b.get(i)))throw new AssertionError("light values differ");
    }
}

package com.abto.gametest;

import com.abto.minecraft.ChunkSnapshots;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;

/** Rebuild local install packets in memory. No packet is sent over a connection. */
final class NativeFeaturePacketTest {
    static void run(NativeFeaturesPrototype.Base base,ProtoChunk expected,LevelLightEngine expectedLight,ProtoChunk candidate,LevelLightEngine candidateLight){
        var reference=capture(expected,expectedLight).canonical(base.registries());
        var generated=capture(candidate,candidateLight).installable(base.registries());
        var comparison=DeterminismAuditTest.compare(reference,generated.snapshot(),base.registries(),candidate.getMinSectionY(),candidate.getSectionsCount());
        if(!Boolean.TRUE.equals(comparison.get("equal")))throw new AssertionError("bounded lit snapshot differs from wider region: "+comparison);
        long blocks=0,biomes=0;
        try{
            for(boolean reuse:new boolean[]{false,true}){
                var packet=ChunkSnapshots.packet(generated.snapshot(),base.registries(),candidate.getPos().x(),candidate.getPos().z(),candidate.getMinSectionY(),candidate.getSectionsCount(),reuse?generated:null);
                var input=packet.getChunkData().getReadBuffer();
                try{
                    var factory=PalettedContainerFactory.create(base.registries());
                    for(int s=0;s<expected.getSectionsCount();s++){
                        var decoded=new LevelChunkSection(factory);decoded.read(input);var original=expected.getSection(s);
                        for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                            if(decoded.getBlockState(x,y,z)!=original.getBlockState(x,y,z))throw new AssertionError("native install block mismatch");blocks++;
                        }
                        for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++){
                            if(!decoded.getNoiseBiome(x,y,z).unwrapKey().equals(original.getNoiseBiome(x,y,z).unwrapKey()))throw new AssertionError("native install biome mismatch");biomes++;
                        }
                    }
                    if(input.isReadable())throw new AssertionError("native section trailing bytes");
                }finally{input.release();}
                var maps=packet.getChunkData().getHeightmaps();int count=0;
                for(var item:expected.getHeightmaps())if(item.getKey().sendToClient()){
                    if(!Arrays.equals(item.getValue().getRawData(),maps.get(item.getKey())))throw new AssertionError("native install heightmap mismatch");count++;
                }
                if(maps.size()!=count)throw new AssertionError("unexpected install heightmap");
                packet.getChunkData().getBlockEntitiesTagsConsumer(packet.getX(),packet.getZ()).accept((p,t,n)->{throw new AssertionError("unsupported block entity entered feature prototype");});
                var referenceLight=new ClientboundLightUpdatePacketData(expected.getPos(),expectedLight,null,null);var actual=packet.getLightData();
                if(!referenceLight.getSkyYMask().equals(actual.getSkyYMask())||!referenceLight.getBlockYMask().equals(actual.getBlockYMask())
                    ||!referenceLight.getEmptySkyYMask().equals(actual.getEmptySkyYMask())||!referenceLight.getEmptyBlockYMask().equals(actual.getEmptyBlockYMask()))throw new AssertionError("native install light masks mismatch");
                arrays(referenceLight.getSkyUpdates(),actual.getSkyUpdates());arrays(referenceLight.getBlockUpdates(),actual.getBlockUpdates());
            }
        }catch(java.io.IOException error){throw new AssertionError("private feature install packet",error);}
        System.out.println("ABTO_NATIVE_FEATURE_PACKET_PASS paths=2 blocks="+blocks+" biomes="+biomes+" heights_and_light_masks=true network_packets=0");
    }
    private static void arrays(List<byte[]> a,List<byte[]> b){
        if(a.size()!=b.size())throw new AssertionError("native install light array count");
        for(int i=0;i<a.size();i++)if(!Arrays.equals(a.get(i),b.get(i)))throw new AssertionError("native install light array mismatch");
    }
    static ChunkSnapshots.Capture capture(ProtoChunk chunk,LevelLightEngine light){
        if(!chunk.getBlockEntitiesPos().isEmpty())throw new IllegalArgumentException("prototype excludes block entities");
        var maps=new EnumMap<Heightmap.Types,long[]>(Heightmap.Types.class);
        for(var entry:chunk.getHeightmaps())if(entry.getKey().sendToClient())maps.put(entry.getKey(),entry.getValue().getRawData().clone());
        var buffer=new FriendlyByteBuf(Unpooled.buffer());
        try{
            new ClientboundLightUpdatePacketData(chunk.getPos(),light,null,null).write(buffer);
            byte[] bytes=new byte[buffer.readableBytes()];buffer.readBytes(bytes);
            return new ChunkSnapshots.Capture(chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),Arrays.stream(chunk.getSections()).map(LevelChunkSection::copy).toArray(LevelChunkSection[]::new),maps,List.of(),bytes);
        }finally{buffer.release();}
    }
}

package com.abto.gametest;

import com.abto.core.Snapshot;
import com.abto.minecraft.ChunkSnapshots;
import com.google.gson.Gson;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.chunk.*;

/** Test artifact only: independently decoded fields for comparison across JVMs/worker counts. */
public final class AuditFields {
    public static void write(String name,Snapshot snapshot,RegistryAccess registry,int min,int sections) {
        try {
            var packet=ChunkSnapshots.packet(snapshot,registry,8,-8,min,sections);
            var result=new TreeMap<String,Object>();var decoded=new ArrayList<Object>();
            var buffer=packet.getChunkData().getReadBuffer();
            try {
                var factory=PalettedContainerFactory.create(registry);
                for(int s=0;s<sections;s++) {
                    var section=new LevelChunkSection(factory);section.read(buffer);
                    var blocks=new LinkedHashMap<String,Integer>();var biomes=new LinkedHashMap<String,Integer>();
                    int[] blockValues=new int[4096],biomeValues=new int[64];int i=0;
                    for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++) {
                        String state=section.getBlockState(x,y,z).toString();blockValues[i++]=blocks.computeIfAbsent(state,k->blocks.size());
                    }
                    i=0;
                    for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++) {
                        String biome=section.getNoiseBiome(x,y,z).unwrapKey().orElseThrow().identifier().toString();
                        biomeValues[i++]=biomes.computeIfAbsent(biome,k->biomes.size());
                    }
                    decoded.add(Map.of("y",min+s,"block_palette",blocks.keySet(),"blocks",blockValues,"biome_palette",biomes.keySet(),"biomes",biomeValues));
                }
                if(buffer.isReadable())throw new AssertionError("unread audit sections");
            }finally{buffer.release();}
            result.put("sections",decoded);var heights=new TreeMap<String,long[]>();
            packet.getChunkData().getHeightmaps().forEach((key,value)->heights.put(key.toString(),value));result.put("heightmaps",heights);
            var light=packet.getLightData();
            result.put("light",Map.of("sky_mask",light.getSkyYMask().toLongArray(),"block_mask",light.getBlockYMask().toLongArray(),
                "empty_sky",light.getEmptySkyYMask().toLongArray(),"empty_block",light.getEmptyBlockYMask().toLongArray(),
                "sky",encode(light.getSkyUpdates()),"block",encode(light.getBlockUpdates())));
            var entities=new TreeMap<String,Object>();
            packet.getChunkData().getBlockEntitiesTagsConsumer(8,-8).accept((pos,type,tag)->entities.put(pos.toShortString(),
                Arrays.asList(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).toString(),tag==null?null:tag.toString())));
            result.put("block_entities",entities);
            var directory=Path.of("audit-fields");Files.createDirectories(directory);
            try(var writer=new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(directory.resolve(name+".json.gz"))),java.nio.charset.StandardCharsets.UTF_8)) {
                new Gson().toJson(result,writer);
            }
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static List<String> encode(List<byte[]> arrays){return arrays.stream().map(Base64.getEncoder()::encodeToString).toList();}
}

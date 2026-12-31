package com.abto.gametest;

import com.abto.core.Snapshot;
import com.abto.minecraft.ChunkSnapshots;
import com.abto.minecraft.mixin.PaletteWriteAccess;
import com.abto.minecraft.mixin.SectionCountAccess;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;

final class ServiceCpuTest {
    private static volatile Object sink;

    static void run(ServerLevel level) {
        var factory=PalettedContainerFactory.create(level.registryAccess());
        var sections=new LevelChunkSection[24];
        for(int n=0;n<sections.length;n++){
            sections[n]=new LevelChunkSection(factory);
            if(n<10)fill(sections[n],false,n);
        }
        var capture=new ChunkSnapshots.Capture(0,0,-4,sections,new EnumMap<>(Heightmap.Types.class),List.of(),new byte[6]);
        var reference=capture.canonical(level.registryAccess());
        var meta=reference.part(0);
        Supplier<Snapshot> previous=()->{
            var parts=new TreeMap<Integer,byte[]>();parts.put(0,meta.clone());
            for(int n=0;n<sections.length;n++)parts.put(n+1,legacy(sections[n]));
            parts.put(255,new byte[6]);return new Snapshot(parts);
        };
        if(!previous.get().sameContent(reference))throw new AssertionError("snapshot replay");
        for(int n=0;n<10;n++){
            var direct=new LevelChunkSection(factory);fill(direct,true,n);
            var original=sections[n];
            if(!Arrays.equals(legacy(original),legacy(direct))||original.hasFluid()!=direct.hasFluid()
                    ||original.isRandomlyTicking()!=direct.isRandomlyTicking()
                    ||((SectionCountAccess)(Object)original).abto$nonEmpty()!=((SectionCountAccess)(Object)direct).abto$nonEmpty())
                throw new AssertionError("section replay "+n);
        }
        benchmark("snapshot",previous,()->capture.canonical(level.registryAccess()),16);
        benchmark("section",()->sample(factory,false),()->sample(factory,true),96);
    }

    private static LevelChunkSection sample(PalettedContainerFactory factory,boolean direct){
        var section=new LevelChunkSection(factory);fill(section,direct,4);return section;
    }

    @SuppressWarnings("unchecked")
    private static void fill(LevelChunkSection section,boolean direct,int layer){
        var states=(PaletteWriteAccess<BlockState>)(Object)section.getStates();
        int rocks=0;
        for(int y=15;y>=0;y--)for(int x=0;x<16;x++)for(int z=0;z<16;z++){
            int p=x*19+z*17+y*13+layer;
            if(p%11==0)continue;
            BlockState state;
            if(p%39==0)state=Blocks.WATER.defaultBlockState();
            else if(p%71==0)state=Blocks.LAVA.defaultBlockState();
            else if(p%97==0)state=Blocks.GRASS_BLOCK.defaultBlockState();
            else if(layer==0&&y==0)state=Blocks.BEDROCK.defaultBlockState();
            else state=(layer<4?Blocks.DEEPSLATE:Blocks.STONE).defaultBlockState();
            if(direct&&(state==Blocks.STONE.defaultBlockState()||state==Blocks.DEEPSLATE.defaultBlockState()||state==Blocks.BEDROCK.defaultBlockState())){
                states.abto$store(y<<8|z<<4|x,state);rocks++;
            }else section.setBlockState(x,y,z,state,false);
        }
        if(direct){
            var counts=(SectionCountAccess)(Object)section;
            counts.abto$nonEmpty((short)(counts.abto$nonEmpty()+rocks));
        }
    }

    private static void benchmark(String name,Supplier<?> before,Supplier<?> after,int count){
        if(!(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean)
                ||!bean.isThreadCpuTimeEnabled()||!bean.isThreadAllocatedMemoryEnabled())return;
        long[] time0=new long[9],time1=new long[9],alloc0=new long[9],alloc1=new long[9];
        for(int round=-6;round<9;round++)for(int i=0;i<2;i++){
            boolean old=((i+round)&1)==0;
            var task=old?before:after;
            long bytes=bean.getCurrentThreadAllocatedBytes(),start=bean.getCurrentThreadCpuTime();
            for(int n=0;n<count;n++)sink=task.get();
            long elapsed=bean.getCurrentThreadCpuTime()-start;
            long allocated=bean.getCurrentThreadAllocatedBytes()-bytes;
            if(round>=0){
                (old?time0:time1)[round]=elapsed/count;
                (old?alloc0:alloc1)[round]=allocated/count;
            }
        }
        for(long[] a:List.of(time0,time1,alloc0,alloc1))Arrays.sort(a);
        System.out.println("ABTO_SERVICE_REPLAY "+name+" cpu_ns_before="+time0[4]+" cpu_ns_after="+time1[4]
                +" bytes_before="+alloc0[4]+" bytes_after="+alloc1[4]+" rounds=9 batch="+count);
    }

    // Version 59 canonical writer, used only as the independent test reference.
    private static byte[] legacy(LevelChunkSection section) {
        var names = new byte[64][];
        int size = 4096 * Integer.BYTES;
        Holder<Biome> lastBiome = null;
        byte[] lastName = null;
        int index = 0;
        for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) {
            var biome = section.getNoiseBiome(x, y, z);
            if (biome != lastBiome) {
                lastBiome = biome;
                lastName = biome.unwrapKey().orElseThrow().identifier().toString().getBytes(StandardCharsets.UTF_8);
            }
            names[index++] = lastName;
            size = Math.addExact(size, Math.addExact(Integer.BYTES, lastName.length));
        }
        byte[] result = new byte[size];
        BlockState lastState = null;
        int lastId = 0, offset = 0;
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            var state = section.getBlockState(x, y, z);
            if (state != lastState) {
                lastState = state;
                lastId = Block.BLOCK_STATE_REGISTRY.getId(state);
            }
            putInt(result, offset, lastId);
            offset += Integer.BYTES;
        }
        for (var name : names) {
            putInt(result, offset, name.length);
            offset += Integer.BYTES;
            System.arraycopy(name, 0, result, offset, name.length);
            offset += name.length;
        }
        return result;
    }

    private static void putInt(byte[] target, int offset, int value) {
        target[offset] = (byte)(value >>> 24);
        target[offset + 1] = (byte)(value >>> 16);
        target[offset + 2] = (byte)(value >>> 8);
        target[offset + 3] = (byte)value;
    }
}

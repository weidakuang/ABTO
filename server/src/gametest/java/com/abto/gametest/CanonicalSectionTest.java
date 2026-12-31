package com.abto.gametest;

import com.abto.minecraft.CanonicalSectionEncoding;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.*;

final class CanonicalSectionTest {
    private static volatile Object sink;

    static void run(RegistryAccess registries) throws Exception {
        var factory = PalettedContainerFactory.create(registries);
        var biomes = registries.lookupOrThrow(Registries.BIOME);
        var choices = List.of(biomes.getOrThrow(Biomes.PLAINS), biomes.getOrThrow(Biomes.DESERT), biomes.getOrThrow(Biomes.FOREST));
        var frequent = List.of(Blocks.STONE.defaultBlockState(), Blocks.WATER.defaultBlockState(),
            Blocks.OAK_STAIRS.defaultBlockState(), Blocks.REDSTONE_WIRE.defaultBlockState(), Blocks.AIR.defaultBlockState());
        var random = new Random(173921);
        long compared = 0;
        for (int pattern = 0; pattern < 6; pattern++) {
            var section = new LevelChunkSection(factory);
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                int index = y * 256 + z * 16 + x;
                var state = switch (pattern) {
                    case 0 -> Blocks.AIR.defaultBlockState();
                    case 1 -> (index % 2 == 0 ? Blocks.CAVE_AIR : Blocks.VOID_AIR).defaultBlockState();
                    case 2 -> frequent.get(y % frequent.size());
                    case 3 -> frequent.get(index % frequent.size());
                    case 4 -> Block.BLOCK_STATE_REGISTRY.byId(index % Block.BLOCK_STATE_REGISTRY.size());
                    default -> Block.BLOCK_STATE_REGISTRY.byId(random.nextInt(Block.BLOCK_STATE_REGISTRY.size()));
                };
                section.setBlockState(x, y, z, state);
            }
            int mode = pattern;
            section.fillBiomesFromNoise((x,y,z,sampler) -> choices.get(mode < 3 ? 0 : Math.floorMod(x+3*y+7*z, choices.size())), null, 0, 0, 0);
            byte[] expected = oracle(section), actual = CanonicalSectionEncoding.encode(section);
            check(Arrays.equals(expected, actual), "canonical section bytes differ, pattern=" + pattern);
            compared += actual.length;
            // Check parsed values independently of the encoder's byte order and indexing.
            try (var input = new DataInputStream(new ByteArrayInputStream(actual))) {
                for (int y=0;y<16;y++) for (int z=0;z<16;z++) for (int x=0;x<16;x++)
                    check(Block.BLOCK_STATE_REGISTRY.byId(input.readInt()) == section.getBlockState(x,y,z), "decoded state differs");
                for (int y=0;y<4;y++) for (int z=0;z<4;z++) for (int x=0;x<4;x++) {
                    int length = input.readInt();
                    check(new String(input.readNBytes(length), StandardCharsets.UTF_8).equals(section.getNoiseBiome(x,y,z).unwrapKey().orElseThrow().identifier().toString()), "decoded biome differs");
                }
                check(input.read() == -1, "trailing canonical bytes");
            }
            cost(section, pattern);
            section.setBlockState(7,8,9,Blocks.DIAMOND_BLOCK.defaultBlockState());
            check(Arrays.equals(actual, expected), "published bytes changed with source");
            check(Arrays.equals(oracle(section), CanonicalSectionEncoding.encode(section)), "mutation missing");
        }
        System.out.println("ABTO_SECTION_ENCODING_PASS patterns=6 blocks=24576 biomes=384 bytes=" + compared + " direct_palette=true mixed_air=true immutable=true enabled=" + Boolean.parseBoolean(System.getProperty("abto.experimentalSectionEncoding", "true")));
    }

    /** Original representation, deliberately independent of ABTO Binary/putInt helpers. */
    private static byte[] oracle(LevelChunkSection section) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            for (int y=0;y<16;y++) for (int z=0;z<16;z++) for (int x=0;x<16;x++)
                output.writeInt(Block.BLOCK_STATE_REGISTRY.getId(section.getBlockState(x,y,z)));
            for (int y=0;y<4;y++) for (int z=0;z<4;z++) for (int x=0;x<4;x++) {
                var name = section.getNoiseBiome(x,y,z).unwrapKey().orElseThrow().identifier().toString().getBytes(StandardCharsets.UTF_8);
                output.writeInt(name.length); output.write(name);
            }
        }
        return bytes.toByteArray();
    }

    private static void cost(LevelChunkSection section, int pattern) throws Exception {
        var bean = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        bean.setThreadCpuTimeEnabled(true); bean.setThreadAllocatedMemoryEnabled(true);
        long thread = Thread.currentThread().threadId();
        for (int i=0;i<160;i++) sink = (i&1)==0 ? oracle(section) : CanonicalSectionEncoding.encode(section);
        long[][] cpu = new long[2][9], allocations = new long[2][9];
        for (int round=0;round<9;round++) for (int turn=0;turn<2;turn++) {
            int mode = (round+turn)&1;
            long start=bean.getCurrentThreadCpuTime(), bytes=bean.getThreadAllocatedBytes(thread);
            for (int i=0;i<40;i++) sink = mode==0 ? oracle(section) : CanonicalSectionEncoding.encode(section);
            cpu[mode][round]=(bean.getCurrentThreadCpuTime()-start)/40;
            allocations[mode][round]=(bean.getThreadAllocatedBytes(thread)-bytes)/40;
        }
        for (int mode=0;mode<2;mode++) {Arrays.sort(cpu[mode]);Arrays.sort(allocations[mode]);}
        System.out.println("ABTO_SECTION_ENCODING_COST pattern="+pattern+" old_cpu_ns="+cpu[0][4]+" new_cpu_ns="+cpu[1][4]+" old_bytes="+allocations[0][4]+" new_bytes="+allocations[1][4]);
        sink=null;
    }
    private static void check(boolean okay,String message){if(!okay)throw new AssertionError(message);}
}

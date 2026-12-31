package com.abto.gametest;

import com.abto.minecraft.*;
import com.abto.core.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.*;
import net.minecraftforge.gametest.*;

@GameTestNamespace("abto")
public final class NativeSnapshotTests {
    @GameTest(maxTicks=200000) public static void isolatedNativeGeneration(GameTestHelper test)throws Exception {
        var level=test.getLevel();var owner=level.getServer();
        var engine=new com.abto.minecraft.generation.MemoryGeneration(com.abto.minecraft.AuthorityDescriptor.of(owner),owner);
        var expected=(LevelChunk)level.getChunkSource().getChunk(7000,7000,net.minecraft.world.level.chunk.status.ChunkStatus.FULL,true);
        var future=engine.generate("minecraft:overworld",7000,7000).orTimeout(90,java.util.concurrent.TimeUnit.SECONDS);
        test.onEachTick(()->{
            if(!future.isDone())return;
            try {
                var snapshot=future.join();
                var packet=ChunkSnapshots.packet(snapshot,level.registryAccess(),7000,7000,level.getMinSectionY(),level.getSectionsCount());
                var buffer=packet.getChunkData().getReadBuffer();
                try {
                    var factory=PalettedContainerFactory.create(level.registryAccess());
                    for(int s=0;s<expected.getSectionsCount();s++) {
                        var actual=new LevelChunkSection(factory);actual.read(buffer);
                        for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)check(expected.getSection(s).getBlockState(x,y,z)==actual.getBlockState(x,y,z),"generated block differs");
                    }
                }finally{buffer.release();}
                System.out.println("ABTO_MEMORY_GENERATION_PASS");test.succeed();
            }catch(Throwable e){e.printStackTrace();test.fail("ABTO generation: "+e);}
            finally{engine.close();}
        });
    }
    @GameTest public static void nativePacketRoundTrip(GameTestHelper test)throws Exception {
        var level=test.getLevel();
        CanonicalSectionTest.run(level.registryAccess());
        for(var dimension:level.getServer().getAllLevels()) {
            var source=new LevelChunk(dimension,new ChunkPos(73,-29));
            var blocks=List.of(Blocks.STONE.defaultBlockState(),Blocks.GLASS.defaultBlockState(),Blocks.OAK_STAIRS.defaultBlockState(),Blocks.WATER.defaultBlockState(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            for(int s=0;s<source.getSectionsCount();s++) {
                var section=source.getSection(s);
                for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)section.setBlockState(x,y,z,blocks.get(Math.floorMod(x+13*y+7*z+s,blocks.size())));
            }
            var nativePacket=new ClientboundLevelChunkWithLightPacket(source,dimension.getLightEngine(),null,null);
            var capture=ChunkSnapshots.capture(source,dimension.getLightEngine());
            var generated=capture.installable(dimension.registryAccess());var snapshot=generated.snapshot();
            // Mutating the detached input after publication must not affect the transfer.
            capture.sections()[0].setBlockState(0,0,0,Blocks.DIAMOND_BLOCK.defaultBlockState());
            var rebuilt=ChunkSnapshots.packet(snapshot,dimension.registryAccess(),73,-29,source.getMinSectionY(),source.getSectionsCount(),generated);
            // Decode through native section readers and compare every value, independently of ABTO digest/encoder.
            var a=nativePacket.getChunkData().getReadBuffer();var b=rebuilt.getChunkData().getReadBuffer();
            try {
                var factory=PalettedContainerFactory.create(dimension.registryAccess());
                for(int s=0;s<source.getSectionsCount();s++) {
                    var expected=new LevelChunkSection(factory);var actual=new LevelChunkSection(factory);
                    expected.read(a);actual.read(b);
                    for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)check(expected.getBlockState(x,y,z)==actual.getBlockState(x,y,z),"block field differs");
                    for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)check(expected.getNoiseBiome(x,y,z).unwrapKey().equals(actual.getNoiseBiome(x,y,z).unwrapKey()),"biome differs");
                }
                check(!a.isReadable()&&!b.isReadable(),"trailing native data");
            }finally{a.release();b.release();}
            check(nativePacket.getLightData().getSkyYMask().equals(rebuilt.getLightData().getSkyYMask()),"sky mask");
            check(nativePacket.getLightData().getBlockYMask().equals(rebuilt.getLightData().getBlockYMask()),"block mask");
            check(nativePacket.getLightData().getEmptySkyYMask().equals(rebuilt.getLightData().getEmptySkyYMask()),"empty sky mask");
            check(nativePacket.getLightData().getEmptyBlockYMask().equals(rebuilt.getLightData().getEmptyBlockYMask()),"empty block mask");
            arrays(nativePacket.getLightData().getSkyUpdates(),rebuilt.getLightData().getSkyUpdates());
            arrays(nativePacket.getLightData().getBlockUpdates(),rebuilt.getLightData().getBlockUpdates());
            NativeInstallableBenchmark.run(snapshot,generated,dimension.registryAccess(),73,-29,source.getMinSectionY(),source.getSectionsCount());
        }
        System.out.println("ABTO_NATIVE_SNAPSHOT_PASS installable=true detached_mutation=true");test.succeed();
    }
    @GameTest public static void canonicalCompoundOrder(GameTestHelper test)throws Exception {
        var a=new net.minecraft.nbt.CompoundTag();a.putString("sign","hello");a.putInt("x",5);
        var b=new net.minecraft.nbt.CompoundTag();b.putInt("x",5);b.putString("sign","hello");
        check(Arrays.equals(CanonicalNbt.encode(a),CanonicalNbt.encode(b)),"compound order");
        check(a.equals(CanonicalNbt.decode(CanonicalNbt.encode(a))),"compound round trip");test.succeed();
    }
    private static void arrays(List<byte[]> a,List<byte[]> b){check(a.size()==b.size(),"light count");for(int i=0;i<a.size();i++)check(Arrays.equals(a.get(i),b.get(i)),"light values");}
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}

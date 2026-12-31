package com.abto.gametest;

import com.abto.core.*;
import com.abto.minecraft.ChunkSnapshots;
import com.abto.minecraft.InitialChanges;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;

/** Detached chunks: tests transmission without altering the GameTest world's buildings. */
public final class BuildingFixtureTest {
    public static void run(GameTestHelper test) {
        try {
            var level=test.getLevel();var chunks=new ArrayList<LevelChunk>();
            var chests=new ArrayList<ChestBlockEntity>();var emptyBaselines=new HashMap<ChunkPos,Snapshot>();
            for(int cz=0;cz<2;cz++)for(int cx=0;cx<2;cx++) {
                var chunk=new LevelChunk(level,new ChunkPos(100+cx,100+cz));chunks.add(chunk);
                Heightmap.primeHeightmaps(chunk,EnumSet.allOf(Heightmap.Types.class));
                emptyBaselines.put(chunk.getPos(),ChunkSnapshots.capture(chunk,level.getLightEngine()).withDeferredLighting().canonical(level.registryAccess()));
                int bx=chunk.getPos().x()*16,bz=chunk.getPos().z()*16;
                // Continuous floors, walls and roof spanning four chunks, with detailed block states.
                for(int y=64;y<=83;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++) {
                    BlockState state=(y==64||y==83)?Blocks.STONE_BRICKS.defaultBlockState()
                        :(x==0||z==0)?Blocks.GLASS.defaultBlockState():Blocks.AIR.defaultBlockState();
                    set(chunk,new BlockPos(bx+x,y,bz+z),state);
                }
                set(chunk,new BlockPos(bx+4,65,bz+4),Blocks.REDSTONE_WIRE.defaultBlockState().setValue(RedStoneWireBlock.POWER,11));
                set(chunk,new BlockPos(bx+5,65,bz+4),Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING,Direction.EAST));
                set(chunk,new BlockPos(bx+6,65,bz+4),Blocks.WATER.defaultBlockState());
                var signPos=new BlockPos(bx+3,65,bz+3);var signState=Blocks.OAK_SIGN.defaultBlockState();
                set(chunk,signPos,signState);
                var sign=new SignBlockEntity(signPos,signState);
                chunk.setBlockEntity(sign);
                sign.setText(new SignText().setMessage(0,Component.literal("ABTO 跨区块建筑")),true);
                sign.setText(new SignText().setMessage(1,Component.literal("back "+cx+":"+cz)),false);
                if(cz==0) {
                    var pos=new BlockPos(bx+(cx==0?15:0),65,bz+7);
                    var state=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE,cx==0?ChestType.LEFT:ChestType.RIGHT);
                    set(chunk,pos,state);var chest=new ChestBlockEntity(pos,state);
                    chest.setItem(0,new ItemStack(Items.DIAMOND,37+cx));chests.add(chest);chunk.setBlockEntity(chest);
                }
                Heightmap.primeHeightmaps(chunk,EnumSet.allOf(Heightmap.Types.class));
            }
            for(var chunk:chunks) {
                var generated=ChunkSnapshots.capture(chunk,level.getLightEngine()).installable(level.registryAccess());
                var snapshot=generated.snapshot();
                var vanilla=new ClientboundLevelChunkWithLightPacket(chunk,level.getLightEngine(),null,null);
                var rebuilt=ChunkSnapshots.packet(snapshot,level.registryAccess(),chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),chunk.getSectionsCount());
                compare(chunk,vanilla,rebuilt);
                var empty=emptyBaselines.get(chunk.getPos());
                var initial=com.abto.minecraft.AuthorityChanges.between(empty,snapshot,level.registryAccess());
                var prepared=InitialChanges.prepare(empty,initial,level.registryAccess(),chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),chunk.getSectionsCount());
                compare(chunk,vanilla,prepared.packet());
                var deferredNative=ChunkSnapshots.capture(chunk,level.getLightEngine()).withDeferredLighting().installable(level.registryAccess());
                var deferred=deferredNative.snapshot();
                compare(chunk,vanilla,InitialChanges.prepare(deferred,com.abto.minecraft.AuthorityChanges.between(deferred,snapshot,level.registryAccess()),level.registryAccess(),chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),chunk.getSectionsCount(),deferredNative).packet());
                // A subsequent structural change is applied to a temporary baseline, then installed atomically.
                set(chunk,new BlockPos(chunk.getPos().x()*16+8,70,chunk.getPos().z()*16+8),Blocks.COBBLESTONE.defaultBlockState());
                Heightmap.primeHeightmaps(chunk,EnumSet.allOf(Heightmap.Types.class));
                var target=ChunkSnapshots.capture(chunk,level.getLightEngine()).canonical(level.registryAccess());
                var manifest=Baseline.decode(Baseline.of(snapshot).encode());
                var corrected=Delta.decode(Delta.fromBaseline(manifest,target).encode()).apply(snapshot);
                var packet=ChunkSnapshots.packet(corrected,level.registryAccess(),chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),chunk.getSectionsCount());
                compare(chunk,new ClientboundLevelChunkWithLightPacket(chunk,level.getLightEngine(),null,null),packet);
                // Sparse edits plus a biome change exercise lazy creation of both changed
                // and unchanged sections, including a repeated update in the same section.
                var biome=level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.DESERT);
                chunk.getSection(chunk.getSectionIndex(70)).fillBiomesFromNoise((x,y,z,sampler)->biome,null,0,0,0);
                var biomeTarget=ChunkSnapshots.capture(chunk,level.getLightEngine()).canonical(level.registryAccess());
                var mixed=com.abto.minecraft.AuthorityChanges.between(snapshot,biomeTarget,level.registryAccess());
                var mixedPrepared=InitialChanges.prepare(snapshot,mixed,level.registryAccess(),chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),chunk.getSectionsCount(),generated);
                compare(chunk,new ClientboundLevelChunkWithLightPacket(chunk,level.getLightEngine(),null,null),mixedPrepared.packet());
                try {InitialChanges.prepare(snapshot,mixed,level.registryAccess(),chunk.getPos().x()+1,chunk.getPos().z(),chunk.getMinSectionY(),chunk.getSectionsCount(),generated);throw new AssertionError("wrong client context accepted");}
                catch(java.io.IOException expected){}
                var tampered=mixed.clone();tampered[32]^=1;
                try{InitialChanges.prepare(snapshot,tampered,level.registryAccess(),chunk.getPos().x(),chunk.getPos().z(),chunk.getMinSectionY(),chunk.getSectionsCount(),generated);throw new AssertionError("corrupt target accepted");}catch(java.io.IOException expected){}
            }
            for(int i=0;i<chests.size();i++) {
                var stack=chests.get(i).getItem(0);
                check(stack.is(Items.DIAMOND)&&stack.getCount()==37+i,"authoritative container changed");
            }
            System.out.println("ABTO_BUILDING_FIXTURE_PASS: 4 chunks, double chest, sign fronts/backs, public NBT, heightmaps, block states, delta; inventory unchanged");
            System.out.println("ABTO_INSTALLABLE_BUILDING_PASS light_only=true mixed_block_biome=true public_metadata=true immutable_source=true corrupt_target_rejected=true");
            System.out.println("ABTO_STRICT_BUILDING_FIXTURE_PASS strict_initial_changes=true empty_to_building=true light_only=true mixed_block_biome=true corrupt_target_rejected=true");
            test.succeed();
        }catch(Exception e){throw new RuntimeException(e);}
    }
    private static void set(LevelChunk chunk,BlockPos pos,BlockState state) {
        chunk.getSection(chunk.getSectionIndex(pos.getY())).setBlockState(pos.getX()&15,pos.getY()&15,pos.getZ()&15,state);
    }
    private record EntityTag(BlockEntityType<?> type,net.minecraft.nbt.CompoundTag tag){}
    private static Map<BlockPos,EntityTag> tags(ClientboundLevelChunkWithLightPacket packet) {
        var result=new HashMap<BlockPos,EntityTag>();
        packet.getChunkData().getBlockEntitiesTagsConsumer(packet.getX(),packet.getZ()).accept((pos,type,tag)->result.put(pos.immutable(),new EntityTag(type,tag)));
        return result;
    }
    private static void compare(LevelChunk source,ClientboundLevelChunkWithLightPacket expected,ClientboundLevelChunkWithLightPacket actual) {
        var buffer=actual.getChunkData().getReadBuffer();
        try {
            var factory=PalettedContainerFactory.create(source.getLevel().registryAccess());
            for(int s=0;s<source.getSectionsCount();s++) {
                var section=new LevelChunkSection(factory);section.read(buffer);
                for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)
                    check(source.getSection(s).getBlockState(x,y,z)==section.getBlockState(x,y,z),"building block state differs");
                for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)
                    check(source.getSection(s).getNoiseBiome(x,y,z).unwrapKey().equals(section.getNoiseBiome(x,y,z).unwrapKey()),"building biome differs");
            }
            check(!buffer.isReadable(),"trailing sections");
        }finally{buffer.release();}
        var heights=expected.getChunkData().getHeightmaps();var restored=actual.getChunkData().getHeightmaps();
        check(heights.keySet().equals(restored.keySet()),"heightmap keys");
        heights.forEach((key,value)->check(Arrays.equals(value,restored.get(key)),"heightmap values"));
        check(tags(expected).equals(tags(actual)),"public block entity data differs");
        var a=expected.getLightData();var b=actual.getLightData();
        check(a.getSkyYMask().equals(b.getSkyYMask())&&a.getBlockYMask().equals(b.getBlockYMask())&&a.getEmptySkyYMask().equals(b.getEmptySkyYMask())&&a.getEmptyBlockYMask().equals(b.getEmptyBlockYMask()),"building light masks differ");
        light(a.getSkyUpdates(),b.getSkyUpdates());light(a.getBlockUpdates(),b.getBlockUpdates());
        for(var entry:tags(actual).values())if(entry.type()==BlockEntityTypes.CHEST&&entry.tag()!=null)
            check(!entry.tag().contains("Items"),"inventory leaked into initial chunk packet");
    }
    private static void light(List<byte[]> a,List<byte[]> b){check(a.size()==b.size(),"building light array count");for(int i=0;i<a.size();i++)check(Arrays.equals(a.get(i),b.get(i)),"building light values");}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}

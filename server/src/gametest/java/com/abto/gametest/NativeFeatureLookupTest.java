package com.abto.gametest;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;

/** Independent section oracle, native copy semantics, and old-map source control. */
final class NativeFeatureLookupTest {
    private static final BlockState[] STATES={Blocks.STONE.defaultBlockState(),Blocks.DIRT.defaultBlockState(),Blocks.WATER.defaultBlockState(),Blocks.CAVE_AIR.defaultBlockState()};
    static void run(NativeFeaturesPrototype.Base real,int cx,int cz,long seed){
        long fields=0;int sources=0;
        for(var root:List.of(new ChunkPos(-2,-3),new ChunkPos(0,0),new ChunkPos(134217726,-134217727))){
            var input=new HashMap<Long,LevelChunkSection[]>();int minY=-64;
            var factory=PalettedContainerFactory.create(real.registries());
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                var sections=new LevelChunkSection[]{new LevelChunkSection(factory),new LevelChunkSection(factory)};
                for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                    sections[0].setBlockState(x,y,z,STATES[Math.floorMod(dx*7+dz*3+x+z+y,STATES.length)]);
                    sections[1].setBlockState(x,y,z,Blocks.CAVE_AIR.defaultBlockState());
                }
                input.put(ChunkPos.pack(root.x()+dx,root.z()+dz),sections);
            }
            var base=new NativeFeaturesPrototype.Base(input,minY,32,real.registries(),false);
            // The lookup reference is safe to retain only if the map is frozen.
            input.clear();if(base.chunks().size()!=9)throw new AssertionError("base retained mutable caller map");
            var old=new NativeFeaturesPrototype.Scratch(base,seed,root.x(),root.z(),false);
            var indexed=new NativeFeaturesPrototype.Scratch(base,seed,root.x(),root.z(),true);
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                int bx=(root.x()+dx)*16,bz=(root.z()+dz)*16;
                for(int y=-1;y<=32;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                    var p=new BlockPos(bx+x,minY+y,bz+z);
                    var expected=y<0||y>=32?Blocks.VOID_AIR.defaultBlockState():y>=16?Blocks.CAVE_AIR.defaultBlockState():STATES[Math.floorMod(dx*7+dz*3+x+z+y,STATES.length)];
                    if(old.block(p)!=expected||indexed.block(p)!=expected)throw new AssertionError("base slot/read mismatch "+p);fields++;
                }
            }
            if(!old.chunks.isEmpty()||!indexed.chunks.isEmpty())throw new AssertionError("read materialized a private chunk");
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                int x=root.x()+dx,z=root.z()+dz;var a=old.view.getChunk(x,z);var b=indexed.view.getChunk(x,z);
                if(indexed.view.getChunk(x,z)!=b)throw new AssertionError("same private slot copied twice");
                for(var copy:List.of(a,b)){
                    copy.getSection(0).setBlockState(1,2,3,Blocks.GOLD_BLOCK.defaultBlockState());
                    // This bypasses setBlock, so a last-value/height dirty cache would fail.
                    copy.getSection(0).getStates().set(4,5,6,Blocks.LAVA.defaultBlockState());
                }
                for(int y=-1;y<=32;y++)for(int lz=0;lz<16;lz++)for(int lx=0;lx<16;lx++){
                    var p=new BlockPos(x*16+lx,minY+y,z*16+lz);
                    if(indexed.block(p)!=a.getBlockState(p)||old.block(p)!=a.getBlockState(p))throw new AssertionError("private copy semantics changed "+p);fields++;
                }
                for(var type:Heightmap.Types.values())for(int column=0;column<16;column++)
                    if(old.height(type,x*16+column,z*16+column)!=indexed.height(type,x*16+column,z*16+column))throw new AssertionError("height result changed");
                if(base.sections(x,z)[0].getBlockState(1,2,3)==Blocks.GOLD_BLOCK.defaultBlockState()||base.sections(x,z)[0].getBlockState(4,5,6)==Blocks.LAVA.defaultBlockState())throw new AssertionError("private writes changed frozen base");
            }
            if(indexed.chunks.size()!=9||!old.diff().equals(indexed.diff()))throw new AssertionError("indexed private diff changed");
            for(var scratch:List.of(old,indexed)){
                reject(()->scratch.view.hasChunk(root.x()+2,root.z()),"halo");
                reject(()->scratch.view.hasChunk(root.x(),root.z()-2),"halo");
            }
            // Construction and out-of-height reads must not eagerly fetch missing neighbors.
            var sparse=new NativeFeaturesPrototype.Base(Map.of(root.pack(),base.sections(root.x(),root.z())),minY,32,real.registries(),false);
            var empty=new NativeFeaturesPrototype.Scratch(sparse,seed,root.x(),root.z(),true);
            var neighbor=new BlockPos((root.x()+1)*16,minY-1,root.z()*16);
            if(empty.block(neighbor)!=Blocks.VOID_AIR.defaultBlockState())throw new AssertionError("out-of-height lookup fetched missing base");
            reject(()->empty.block(neighbor.above()),"missing base");
        }
        for(int x:new int[]{Integer.MIN_VALUE,Integer.MAX_VALUE}){
            var scratch=new NativeFeaturesPrototype.Scratch(real,seed,x,0,true);
            reject(()->scratch.view.hasChunk(x==Integer.MIN_VALUE?Integer.MAX_VALUE:Integer.MIN_VALUE,0),"coordinate wrap");
        }
        for(long worldSeed:new long[]{seed,seed^0x597ba742L})for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
            var a=NativeFeaturesPrototype.source(real,worldSeed,cx+dx,cz+dz,false);
            var b=NativeFeaturesPrototype.source(real,worldSeed,cx+dx,cz+dz,true);
            if(!a.writes().equals(b.writes())||!a.ticks().equals(b.ticks())||a.successfulTrees()!=b.successfulTrees()||a.successfulOres()!=b.successfulOres()||a.privateChunks()!=b.privateChunks())throw new AssertionError("native feature changed under indexed lookup");sources++;
        }
        System.out.println("ABTO_NATIVE_FEATURE_LOOKUP_PASS fields="+fields+" sources="+sources+" negative_and_edge_coordinates=true raw_palette_mutations=true private_copy_semantics=true lazy_missing_base=true map_frozen=true");
    }
    private static void reject(Runnable action,String label){try{action.run();throw new AssertionError("missing "+label+" rejection");}catch(IllegalStateException expected){}}
}

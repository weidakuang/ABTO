package com.abto.gametest;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;

/** Manual edit oracle, independent of palette membership and diff traversal. */
final class NativeFeatureDiffTest {
    static void run(NativeFeaturesPrototype.Base fixture){
        var root=new ChunkPos(-2,-3);int minY=-64;
        var factory=PalettedContainerFactory.create(fixture.registries());
        var sections=new LevelChunkSection[6];
        for(int s=0;s<sections.length;s++){
            sections[s]=new LevelChunkSection(factory);
            for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                var state=s==0?Blocks.STONE.defaultBlockState():s==3?Blocks.CAVE_AIR.defaultBlockState()
                    :s==4&&((x+y+z)&1)==0?Blocks.DIRT.defaultBlockState():Blocks.AIR.defaultBlockState();
                sections[s].setBlockState(x,y,z,state);
            }
        }
        var base=new NativeFeaturesPrototype.Base(Map.of(root.pack(),sections),minY,96,fixture.registries(),false);
        var scratch=new NativeFeaturesPrototype.Scratch(base,0,root.x(),root.z());
        var copy=scratch.view.getChunk(root.x(),root.z());
        var expected=new HashMap<BlockPos,BlockState>();
        // A reverted write retains a stale palette entry; there must be no diff.
        var reverted=at(root,minY,0,5,5,5);
        scratch.view.setBlock(reverted,Blocks.IRON_ORE.defaultBlockState(),19);
        scratch.view.setBlock(reverted,Blocks.STONE.defaultBlockState(),19);
        for(int s=1;s<=4;s++){
            var p=at(root,minY,s,3,7,11);
            var value=s==1?Blocks.STONE.defaultBlockState():s==2?Blocks.CAVE_AIR.defaultBlockState()
                :s==3?Blocks.VOID_AIR.defaultBlockState():Blocks.GOLD_BLOCK.defaultBlockState();
            copy.getSection(s).setBlockState(3,7,11,value);expected.put(p,value);
        }
        // Native ore writes through sections. Also exercise direct palette writes,
        // for which a setBlock-only dirty log would miss changes entirely.
        for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            copy.getSection(5).getStates().set(x,y,z,Blocks.CAVE_AIR.defaultBlockState());
            expected.put(at(root,minY,5,x,y,z),Blocks.CAVE_AIR.defaultBlockState());
        }
        var actual=scratch.diff();
        if(actual.size()!=expected.size())throw new AssertionError("diff lost/added edits: "+actual.size()+" expected "+expected.size());
        for(var e:expected.entrySet()){
            var w=actual.get(e.getKey());
            if(w==null||w.state()!=e.getValue()||w.sourceX()!=root.x()||w.sourceZ()!=root.z())throw new AssertionError("manual edit missing "+e.getKey());
        }
        int checked=0;
        for(var p:BlockPos.betweenClosed(root.getMinBlockX(),minY,root.getMinBlockZ(),root.getMaxBlockX(),minY+95,root.getMaxBlockZ())){
            var predicted=expected.getOrDefault(p,base.get(p));
            // ChunkAccess.getBlockState collapses wholly-air sections to AIR;
            // compare the serialized section states, which retain air variants.
            if(copy.getSection((p.getY()-minY)>>4).getBlockState(p.getX()&15,p.getY()&15,p.getZ()&15)!=predicted)throw new AssertionError("manual oracle fixture incorrect "+p);
            var w=actual.get(p);if((w==null?base.get(p):w.state())!=predicted)throw new AssertionError("diff reconstruction "+p);
            checked++;
        }
        if(base.get(reverted)!=Blocks.STONE.defaultBlockState()||base.get(at(root,minY,5,0,0,0))!=Blocks.AIR.defaultBlockState())throw new AssertionError("base mutated");
        System.out.println("ABTO_NATIVE_FEATURE_DIFF_PASS fields="+checked+" edits="+expected.size()+" negative_coordinates=true air_variants=true reverted_palette=true raw_palette_writes=true");
    }
    private static BlockPos at(ChunkPos root,int minY,int section,int x,int y,int z){return new BlockPos(root.getMinBlockX()+x,minY+section*16+y,root.getMinBlockZ()+z);}
}

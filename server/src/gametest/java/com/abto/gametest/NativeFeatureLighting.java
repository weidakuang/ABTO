package com.abto.gametest;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/** Test-only bounded native lighting with no ServerLevel or authoritative queues. */
final class NativeFeatureLighting {
    static LevelLightEngine light(Map<Long,ProtoChunk> chunks,List<ChunkPos> order,boolean skylight,boolean incremental){
        if(chunks.isEmpty()||order.size()!=chunks.size()||new HashSet<>(order).size()!=chunks.size())throw new IllegalArgumentException("lighting order must cover region once");
        var first=chunks.values().iterator().next();
        var view=new BlockGetter(){
            public BlockState getBlockState(BlockPos p){var c=chunks.get(ChunkPos.pack(p.getX()>>4,p.getZ()>>4));return c==null?Blocks.BEDROCK.defaultBlockState():c.getBlockState(p);}
            public FluidState getFluidState(BlockPos p){return getBlockState(p).getFluidState();}
            public BlockEntity getBlockEntity(BlockPos p){return null;}
            public int getMinY(){return first.getMinY();}
            public int getHeight(){return first.getHeight();}
        };
        var engine=new LevelLightEngine(new LightChunkGetter(){
            public LightChunk getChunkForLighting(int x,int z){return chunks.get(ChunkPos.pack(x,z));}
            public BlockGetter getLevel(){return view;}
        },true,skylight);
        // Match the native initialize/propagate lifecycle. All neighbor source
        // heights exist before any propagation; their work order may differ.
        for(var pos:order){
            var chunk=Objects.requireNonNull(chunks.get(pos.pack()));chunk.setLightCorrect(false);chunk.initializeLightSources();
            for(int s=0;s<chunk.getSectionsCount();s++)if(!chunk.getSection(s).hasOnlyAir())engine.updateSectionStatus(SectionPos.of(pos,chunk.getSectionYFromSectionIndex(s)),false);
        }
        drain(engine);
        for(var pos:order){engine.propagateLightSources(pos);if(incremental)drain(engine);}
        drain(engine);for(var chunk:chunks.values())chunk.setLightCorrect(true);
        return engine;
    }
    private static void drain(LevelLightEngine engine){
        int calls=0;while(engine.hasLightWork()){if(++calls>4096)throw new IllegalStateException("private light engine did not settle");engine.runLightUpdates();}
    }
}

package com.abto.minecraft;

import com.abto.core.Snapshot;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Identical canonical bytes, built once from an exclusively owned detached section. */
public final class CanonicalSectionEncoding {
    private final int[] ids=new int[4096];
    private final byte[][] names=new byte[64][];
    private final BlockState[] states=new BlockState[128];
    private final int[] registryIds=new int[128];

    private BlockState uniformState;
    private Holder<Biome> uniformBiome;
    private Snapshot.Part uniformPart;

    CanonicalSectionEncoding() {}

    public static byte[] encode(LevelChunkSection section) {
        return new CanonicalSectionEncoding().part(section).copy();
    }

    private int id(BlockState state) {
        int slot=System.identityHashCode(state)&127;
        if(states[slot]!=state) {
            registryIds[slot]=Block.BLOCK_STATE_REGISTRY.getId(state);
            states[slot]=state;
        }
        return registryIds[slot];
    }

    Snapshot.Part part(LevelChunkSection section) {
        boolean singleState=section.getStates().bitsPerEntry()==0;
        boolean uniform=singleState&&section.getBiomes().bitsPerEntry()==0;
        if(uniform&&uniformPart!=null&&section.getBlockState(0,0,0)==uniformState
                &&section.getNoiseBiome(0,0,0)==uniformBiome)return uniformPart;
        Holder<Biome> lastBiome=null;
        byte[] lastName=null;
        int index=0;
        for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++){
            var biome=section.getNoiseBiome(x,y,z);
            if(biome!=lastBiome){
                lastBiome=biome;
                lastName=biome.unwrapKey().orElseThrow().identifier().toString().getBytes(StandardCharsets.UTF_8);
            }
            names[index++]=lastName;
        }
        if(singleState){
            Arrays.fill(ids,id(section.getBlockState(0,0,0)));
        }else{
            BlockState lastState=null;
            int lastId=0;
            index=0;
            for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                var state=section.getBlockState(x,y,z);
                if(state!=lastState){lastState=state;lastId=id(state);}
                ids[index++]=lastId;
            }
        }
        var part=Snapshot.Part.encode(ids,names);
        if(uniform){
            uniformState=section.getBlockState(0,0,0);
            uniformBiome=section.getNoiseBiome(0,0,0);
            uniformPart=part;
        }
        return part;
    }
}

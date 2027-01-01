package com.abto.minecraft;

import com.abto.core.Snapshot;
import java.util.Arrays;
import java.lang.reflect.Field;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.util.SimpleBitStorage;
import java.nio.charset.StandardCharsets;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Identical canonical bytes, built once from an exclusively owned detached section. */
public final class CanonicalSectionEncoding {
    private static final StorageReader READER=StorageReader.find();
    private final int[] localIds=new int[256];
    private final int[] ids=new int[4096];
    private final byte[][] names=new byte[64][];
    private final BlockState[] states=new BlockState[128];
    private final int[] registryIds=new int[128];

    private final java.util.IdentityHashMap<Holder<Biome>,byte[]> labels=new java.util.IdentityHashMap<>();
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

    private record StorageReader(Field data,Field palette,Field bits){
        static StorageReader find(){
            if(Boolean.getBoolean("abto.scalarPalette"))return null;
            try{
                Field data=PalettedContainer.class.getDeclaredField("data");
                Field palette=data.getType().getDeclaredField("palette");
                Field storage=data.getType().getDeclaredField("storage");
                if(!data.trySetAccessible()||!palette.trySetAccessible()||!storage.trySetAccessible())
                    throw new IllegalAccessException("palette is not open");
                return new StorageReader(data,palette,storage);
            }catch(ReflectiveOperationException|SecurityException unsupported){
                if(Boolean.getBoolean("abto.requireBulkPalette"))throw new IllegalStateException(unsupported);
                return null;
            }
        }
    }

    static long[] rockStorage(PalettedContainer<BlockState> states,BlockState rock){
        if(READER==null)return null;
        try{
            var data=READER.data.get(states);
            if(!(READER.bits.get(data) instanceof SimpleBitStorage storage)
                ||storage.getBits()!=4||storage.getSize()!=4096
                ||!(READER.palette.get(data) instanceof net.minecraft.world.level.chunk.LinearPalette<?> palette)
                ||palette.getSize()<2||palette.valueFor(1)!=rock)return null;
            return storage.getRaw();
        }catch(IllegalAccessException unsupported){return null;}
    }

    @SuppressWarnings("unchecked")
    private boolean bulk(PalettedContainer<BlockState> states){
        if(READER==null)return false;
        try {
            Object data=READER.data.get(states);
            if(!(READER.bits.get(data) instanceof SimpleBitStorage bits)||bits.getSize()!=ids.length||bits.getBits()>8)return false;
            if(!(READER.palette.get(data) instanceof Palette<?> source))return false;
            var palette=(Palette<BlockState>)source;
            int size=palette.getSize();
            if(size<1||size>localIds.length)return false;
            for(int i=0;i<size;i++)localIds[i]=id(palette.valueFor(i));
            bits.unpack(ids);
            for(int i=0;i<ids.length;i++){
                int slot=ids[i];
                if(slot<0||slot>=size)return false;
                ids[i]=localIds[slot];
            }
            return true;
        }catch(IllegalAccessException e){
            if(Boolean.getBoolean("abto.requireBulkPalette"))throw new IllegalStateException(e);
            return false;
        }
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
                lastName=labels.computeIfAbsent(biome,b->b.unwrapKey().orElseThrow().identifier().toString().getBytes(StandardCharsets.UTF_8));
            }
            names[index++]=lastName;
        }
        if(singleState){
            Arrays.fill(ids,id(section.getBlockState(0,0,0)));
        }else if(!bulk(section.getStates())){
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

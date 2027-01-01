package com.abto.minecraft;

import com.abto.core.*;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import java.io.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.*;

/** Atomic initial catch-up: native sparse block/light/biome updates and public metadata.
 * Carries real differences, not hashes alone. Never contains a full terrain packet or section replacement.
 * Immutable snapshots are changed off-world; only a validated final snapshot may be installed.
 */
public final class InitialChanges {
    private InitialChanges(){}
    private record Layout(int x,int z,int min,int count){}
    private static Layout layout(Snapshot snapshot)throws IOException {
        var in=Binary.input(snapshot.part(0));return new Layout(in.readInt(),in.readInt(),in.readInt(),Binary.count(in,128));
    }
    private static byte[] section(LevelChunkSection value) {
        return Binary.write(out->{
            for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)out.writeInt(Block.getId(value.getBlockState(x,y,z)));
            for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)Binary.string(out,value.getNoiseBiome(x,y,z).unwrapKey().orElseThrow().identifier().toString());
        });
    }
    public static Snapshot apply(Snapshot baseline,byte[] encoded,RegistryAccess registry)throws IOException {
        return prepare(baseline,encoded,registry).snapshot();
    }
    public record Prepared(Snapshot snapshot,ClientboundLevelChunkWithLightPacket packet){}
    public static Prepared prepare(Snapshot baseline,byte[] encoded,RegistryAccess registry,int x,int z,int min,int count)throws IOException {
        return prepare(baseline,encoded,registry,x,z,min,count,null);
    }
    public static Prepared prepare(Snapshot baseline,byte[] encoded,RegistryAccess registry,int x,int z,int min,int count,ChunkSnapshots.Installable generated)throws IOException {
        if(!layout(baseline).equals(new Layout(x,z,min,count)))throw new IOException("initial update client layout mismatch");
        return prepare(baseline,encoded,registry,generated);
    }
    /** Validate and retain the one locally constructed packet instead of discarding/rebuilding it. */
    public static Prepared prepare(Snapshot baseline,byte[] encoded,RegistryAccess registry)throws IOException {
        return prepare(baseline,encoded,registry,null);
    }
    private static Prepared prepare(Snapshot baseline,byte[] encoded,RegistryAccess registry,ChunkSnapshots.Installable generated)throws IOException {
        if(encoded.length>Snapshot.MAX_BYTES)throw new IOException("initial update size limit");
        var in=Binary.input(encoded);byte[] base=new byte[32],target=new byte[32];in.readFully(base);in.readFully(target);
        if(!baseline.hasDigest(base))throw new IOException("initial update wrong baseline");
        var l=layout(baseline);var parts=new TreeMap<Integer,byte[]>();
        var metadata=Correction.readMetadata(in,baseline);if(metadata!=null)parts.put(0,metadata);
        var chunks=new LevelChunkSection[l.count];var touched=new BitSet(l.count);var changedSections=new BitSet(l.count);boolean light=false,biomes=false;
        int count=Binary.count(in,l.count+2);
        for(int i=0;i<count;i++) {
            int type=in.readUnsignedByte();byte[] value=Binary.bytes(in,2*1024*1024);
            if(type==5){
                if(biomes)throw new IOException("section delta after biome update");
                SectionPatch.apply(value,l.count,Block.BLOCK_STATE_REGISTRY.size(),baseline,changedSections,parts);
                continue;
            }
            var buf=new FriendlyByteBuf(Unpooled.wrappedBuffer(value));
            try {
                if(type==1) {
                    // Preflight native allocation sizes and state IDs before invoking its decoder.
                    int start=buf.readerIndex();long position=buf.readLong();int n=buf.readVarInt();var positions=new BitSet(4096);
                    if(n<1||n>4096)throw new IOException("invalid/duplicate block update section");
                    var sectionPos=SectionPos.of(position);int sectionIndex=sectionPos.y()-l.min;
                    if(sectionPos.x()!=l.x||sectionPos.z()!=l.z||sectionIndex<0||sectionIndex>=l.count)throw new IOException("block update outside offered chunk");
                    if(changedSections.get(sectionIndex))throw new IOException("duplicate section update");
                    changedSections.set(sectionIndex);
                    if(chunks[sectionIndex]==null)chunks[sectionIndex]=ChunkSnapshots.section(baseline.part(sectionIndex+1),registry);
                    for(int j=0;j<n;j++){long packed=buf.readVarLong();int rel=(int)(packed&4095);long state=packed>>>12;
                        if(state>=Block.BLOCK_STATE_REGISTRY.size()||positions.get(rel))throw new IOException("invalid/duplicate block update");positions.set(rel);}
                    if(buf.isReadable())throw new IOException("trailing block update");buf.readerIndex(start);
                    var packet=ClientboundSectionBlocksUpdatePacket.STREAM_CODEC.decode(buf);
                    packet.runUpdates((pos,state)->{
                        int s=(pos.getY()>>4)-l.min;
                        if((pos.getX()>>4)!=l.x||(pos.getZ()>>4)!=l.z||s<0||s>=l.count)throw new IllegalArgumentException("block update outside offered chunk");
                        chunks[s].setBlockState(pos.getX()&15,pos.getY()&15,pos.getZ()&15,state);touched.set(s);
                    });
                } else if(type==2||type==4) {
                    if(light)throw new IOException("duplicate light update");light=true;
                    int x=buf.readVarInt(),z=buf.readVarInt();if(x!=l.x||z!=l.z)throw new IOException("light update outside offered chunk");
                    byte[] data=new byte[buf.readableBytes()];buf.readBytes(data);
                    if(type==4)data=LightPacking.unpack(data,l.count+2);
                    validateLight(data,l.count+2);
                    parts.put(255,data);
                } else if(type==3) {
                    if(biomes||buf.readVarInt()!=1)throw new IOException("invalid biome update count");biomes=true;
                    var pos=buf.readChunkPos();if(pos.x()!=l.x||pos.z()!=l.z)throw new IOException("biome update outside offered chunk");
                    byte[] data=buf.readByteArray(2*1024*1024);var biomeBuf=new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
                    try{var factory=PalettedContainerFactory.create(registry);
                        for(int s=0;s<l.count;s++){
                            if(chunks[s]==null)chunks[s]=ChunkSnapshots.section(parts.containsKey(s+1)?parts.get(s+1):baseline.part(s+1),registry);
                            var values=factory.createForBiomes();values.read(biomeBuf);chunks[s]=new LevelChunkSection(chunks[s].getStates(),values);touched.set(s);
                        }
                        if(biomeBuf.isReadable())throw new IOException("trailing biome data");
                    }finally{biomeBuf.release();}
                }else throw new IOException("forbidden initial update type");
                if(buf.isReadable())throw new IOException("trailing native update bytes");
            }catch(RuntimeException e){throw new IOException("invalid native initial update",e);}finally{buf.release();}
        }
        Binary.end(in);for(int s=touched.nextSetBit(0);s>=0;s=touched.nextSetBit(s+1))parts.put(s+1,section(chunks[s]));
        Snapshot result;try{result=baseline.withChanges(parts,Set.of());}catch(RuntimeException e){throw new IOException("invalid updated snapshot",e);}
        if(!l.equals(layout(result))||!result.hasDigest(target))throw new IOException("initial update target mismatch");
        // Validate public metadata, block entities and layout before it can reach a live world.
        return new Prepared(result,ChunkSnapshots.packet(result,registry,l.x,l.z,l.min,l.count,generated));
    }
    private static void validateLight(byte[] data,int sections)throws IOException {
        var buf=new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
        try{
            var masks=new BitSet[4];for(int m=0;m<4;m++){int n=buf.readVarInt();if(n<0||n>(sections+63)/64)throw new IOException("light mask bound");
                long[] values=new long[n];for(int j=0;j<n;j++)values[j]=buf.readLong();masks[m]=BitSet.valueOf(values);if(masks[m].length()>sections)throw new IOException("light mask bounds");}
            for(int m=0;m<2;m++){var overlap=(BitSet)masks[m].clone();overlap.and(masks[m+2]);if(!overlap.isEmpty())throw new IOException("overlapping light masks");
                int n=buf.readVarInt();if(n!=masks[m].cardinality())throw new IOException("light array count");
                for(int j=0;j<n;j++){if(buf.readVarInt()!=2048)throw new IOException("light array length");buf.skipBytes(2048);}}
            if(buf.isReadable())throw new IOException("trailing light data");
        }catch(RuntimeException e){throw new IOException("invalid light packet",e);}finally{buf.release();}
    }
}

package com.abto.minecraft;

import com.abto.core.*;
import io.netty.buffer.Unpooled;
import java.nio.ByteBuffer;
import java.io.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.*;

public final class AuthorityChanges {
    private AuthorityChanges(){}
    private record Layout(int x,int z,int min,int count){}
    private static Layout layout(Snapshot snapshot)throws IOException {
        var in=Binary.input(snapshot.part(0));return new Layout(in.readInt(),in.readInt(),in.readInt(),Binary.count(in,128));
    }
    private static byte[] bytes(java.util.function.Consumer<FriendlyByteBuf> write) {
        var buf=new FriendlyByteBuf(Unpooled.buffer());try{write.accept(buf);var result=new byte[buf.readableBytes()];buf.readBytes(result);return result;}finally{buf.release();}
    }
    public static byte[] between(Snapshot baseline,Snapshot target,RegistryAccess registry)throws IOException {
        var l=layout(baseline);if(!l.equals(layout(target)))throw new IOException("initial update layout mismatch");
        long[] scratch=null;
        var updates=new ArrayList<byte[]>();var types=new ArrayList<Integer>();boolean biomes=false;
        for(int s=0;s<l.count;s++) {
            if(baseline.samePart(target,s+1)){
                if(!baseline.keys().contains(s+1))throw new IOException("missing initial section");
                continue;
            }
            var beforeBytes=baseline.part(s+1);var afterBytes=target.part(s+1);
            if(beforeBytes==null||afterBytes==null)throw new IOException("missing initial section");
            int end=4096*Integer.BYTES;
            if(beforeBytes.length<end||afterBytes.length<end)throw new IOException("short canonical section");
            biomes|=!Arrays.equals(beforeBytes,end,beforeBytes.length,afterBytes,end,afterBytes.length);
            var current=ByteBuffer.wrap(afterBytes);
            if(scratch==null)scratch=new long[4096];
            var changed=scratch;
            int count=0;
            for(int i=0;i<end;){
                int diff=Arrays.mismatch(beforeBytes,i,end,afterBytes,i,end);
                if(diff<0)break;
                int index=(i+diff)>>>2;
                int state=current.getInt(index*4);
                if(state<0||state>=Block.BLOCK_STATE_REGISTRY.size())throw new IOException("invalid state id");
                int packed=(index&15)<<8 | (index&240) | (index>>>8);
                changed[count++]=((long)state<<12)|packed;
                i=(index+1)*4;
            }
            if(count>0){
                byte[] small=SectionPatch.encode(s,changed,count);
                if(small!=null){types.add(5);updates.add(small);continue;}
                long position=SectionPos.asLong(l.x,l.min+s,l.z);
                int entries=count;
                types.add(1);
                updates.add(bytes(buf->{
                    buf.writeLong(position);buf.writeVarInt(entries);
                    for(int i=0;i<entries;i++)buf.writeVarLong(changed[i]);
                }));
            }
        }
        if(!baseline.samePart(target,255)) {
            var light=target.part(255);
            var packed=LightPacking.pack(light,l.count+2);
            boolean small=packed.length<light.length;
            types.add(small?4:2);
            updates.add(bytes(buf->{buf.writeVarInt(l.x);buf.writeVarInt(l.z);buf.writeBytes(small?packed:light);}));
        }
        if(biomes) {
            var after=new LevelChunkSection[l.count];
            for(int s=0;s<l.count;s++)after[s]=ChunkSnapshots.section(target.part(s+1),registry);
            byte[] data=bytes(buf->{for(var s:after)s.getBiomes().write(buf);});
            var packet=new ClientboundChunksBiomesPacket(List.of(new ClientboundChunksBiomesPacket.ChunkBiomeData(new ChunkPos(l.x,l.z),data)));
            types.add(3);updates.add(bytes(buf->ClientboundChunksBiomesPacket.STREAM_CODEC.encode(buf,packet)));
        }
        return Binary.write(out->{out.write(baseline.digest());out.write(target.digest());
            Correction.writeMetadata(out,baseline,target);
            out.writeInt(updates.size());for(int i=0;i<updates.size();i++){out.writeByte(types.get(i));Binary.bytes(out,updates.get(i));}
        });
    }
}

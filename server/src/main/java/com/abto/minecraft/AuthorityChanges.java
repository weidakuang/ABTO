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
        var after=new LevelChunkSection[l.count];
        var updates=new ArrayList<byte[]>();var types=new ArrayList<Integer>();boolean biomes=false;
        for(int s=0;s<l.count;s++) {
            if(baseline.samePart(target,s+1)){
                if(!baseline.keys().contains(s+1))throw new IOException("missing initial section");
                continue;
            }
            var beforeBytes=baseline.part(s+1);var afterBytes=target.part(s+1);
            if(beforeBytes==null||afterBytes==null)throw new IOException("missing initial section");
            var before=ChunkSnapshots.section(beforeBytes,registry);after[s]=ChunkSnapshots.section(afterBytes,registry);
            var changes=new ShortOpenHashSet();
            for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)if(before.getBlockState(x,y,z)!=after[s].getBlockState(x,y,z))changes.add((short)(x<<8|z<<4|y));
            if(!changes.isEmpty()) {
                var packet=new ClientboundSectionBlocksUpdatePacket(SectionPos.of(l.x,l.min+s,l.z),changes,after[s]);
                types.add(1);updates.add(bytes(buf->ClientboundSectionBlocksUpdatePacket.STREAM_CODEC.encode(buf,packet)));
            }
            for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)
                if(!before.getNoiseBiome(x,y,z).unwrapKey().equals(after[s].getNoiseBiome(x,y,z).unwrapKey()))biomes=true;
        }
        if(!baseline.samePart(target,255)) {
            types.add(2);updates.add(bytes(buf->{buf.writeVarInt(l.x);buf.writeVarInt(l.z);buf.writeBytes(target.part(255));}));
        }
        if(biomes) {
            for(int s=0;s<l.count;s++)if(after[s]==null)after[s]=ChunkSnapshots.section(target.part(s+1),registry);
            byte[] data=bytes(buf->{for(var s:after)s.getBiomes().write(buf);});
            var packet=new ClientboundChunksBiomesPacket(List.of(new ClientboundChunksBiomesPacket.ChunkBiomeData(new ChunkPos(l.x,l.z),data)));
            types.add(3);updates.add(bytes(buf->ClientboundChunksBiomesPacket.STREAM_CODEC.encode(buf,packet)));
        }
        return Binary.write(out->{out.write(baseline.digest());out.write(target.digest());
            boolean metadata=!baseline.samePart(target,0);out.writeBoolean(metadata);if(metadata)Binary.bytes(out,target.part(0));
            out.writeInt(updates.size());for(int i=0;i<updates.size();i++){out.writeByte(types.get(i));Binary.bytes(out,updates.get(i));}
        });
    }
}
